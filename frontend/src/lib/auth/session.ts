import { API_URL } from "@/lib/api/config";
import { connectionError, toApiError } from "@/lib/api/errors";
import type { User } from "@/lib/api/types";

/**
 * The login session. The access token exists only in the memory of open tabs; the refresh token is an
 * HttpOnly cookie that scripts can't read.
 *
 * The backend treats a second use of the same refresh token as theft and ends the session, so
 * refreshes must never overlap. Within a tab they share one promise, across tabs one Web Lock, and
 * the tab that refreshed hands the new access token to the others.
 */
export type Session =
  | { status: "loading"; user?: undefined }
  | { status: "anonymous"; user?: undefined }
  | { status: "authenticated"; user: User; accessToken: string; expiresAt: number };

type Message = { type: "session"; session: Session };

const LOCK = "niva-refresh";
const EARLY_MS = 30_000;

let session: Session = { status: "loading" };
let refreshing: Promise<Session> | undefined;
const listeners = new Set<() => void>();
const channel = typeof BroadcastChannel === "undefined" ? undefined : new BroadcastChannel("niva-session");

function change(next: Session, announce: boolean) {
  session = next;
  if (announce) {
    channel?.postMessage({ type: "session", session: next } satisfies Message);
  }
  listeners.forEach((listener) => listener());
}

channel?.addEventListener("message", ({ data }: MessageEvent<Message>) => {
  if (data.type === "session") {
    change(data.session, false);
  }
});

export const sessionStore = {
  get: () => session,
  subscribe(listener: () => void) {
    listeners.add(listener);
    return () => void listeners.delete(listener);
  },
};

const isFresh = (s: Session) => s.status === "authenticated" && s.expiresAt - EARLY_MS > Date.now();

async function post(path: string, body?: unknown, token?: string): Promise<Response> {
  try {
    return await fetch(`${API_URL}/api/v1/auth/${path}`, {
      method: "POST",
      credentials: "include",
      // If the page closes meanwhile, the browser still receives the rotated cookie.
      keepalive: true,
      headers: { ...(body !== undefined && { "Content-Type": "application/json" }), ...(token && { Authorization: `Bearer ${token}` }) },
      body: body === undefined ? undefined : JSON.stringify(body),
    });
  } catch {
    throw connectionError();
  }
}

async function toSession(response: Response): Promise<Session> {
  const body = (await response.json()) as { accessToken: string; expiresIn: number; user: User };
  return {
    status: "authenticated",
    user: body.user,
    accessToken: body.accessToken,
    expiresAt: Date.now() + body.expiresIn * 1000,
  };
}

/**
 * Gets a new access token. `stale` is the token that no longer works: if another tab replaced it while
 * this one waited for the lock, nothing is sent.
 */
export function refresh(stale?: string): Promise<Session> {
  refreshing ??= exclusively(async () => {
    if (isFresh(session) && (session as { accessToken?: string }).accessToken !== stale) {
      return session;
    }
    const response = await post("refresh");
    if (response.ok) {
      change(await toSession(response), true);
    } else if (response.status === 401 || response.status === 403) {
      change({ status: "anonymous" }, true);
    } else {
      throw toApiError(response.status, await response.json().catch(() => undefined));
    }
    return session;
  }).finally(() => {
    refreshing = undefined;
  });
  return refreshing;
}

async function exclusively<T>(action: () => Promise<T>): Promise<T> {
  // Browsers offer locks only on HTTPS and localhost.
  return navigator.locks ? await navigator.locks.request(LOCK, action) : await action();
}

export async function login(email: string, password: string): Promise<void> {
  // Under the same lock, so a refresh in another tab can't overwrite the new cookie.
  await exclusively(async () => {
    const response = await post("login", { email, password });
    if (!response.ok) {
      throw toApiError(response.status, await response.json().catch(() => undefined));
    }
    change(await toSession(response), true);
  });
}

/** Ends the sessions on all other devices. This one goes on with new tokens. */
export async function changePassword(currentPassword: string, newPassword: string): Promise<void> {
  const token = await accessToken();
  await exclusively(async () => {
    const response = await post("password", { currentPassword, newPassword }, token);
    if (!response.ok) {
      throw toApiError(response.status, await response.json().catch(() => undefined));
    }
    change(await toSession(response), true);
  });
}

export async function logout(): Promise<void> {
  try {
    await exclusively(() => post("logout"));
  } finally {
    change({ status: "anonymous" }, true);
  }
}

/** A token that is valid for at least a few more seconds, or undefined if nobody is logged in. */
export async function accessToken(): Promise<string | undefined> {
  const current = isFresh(session) || session.status === "anonymous" ? session : await refresh();
  return current.status === "authenticated" ? current.accessToken : undefined;
}
