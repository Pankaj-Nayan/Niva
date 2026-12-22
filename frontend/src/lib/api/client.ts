import createClient from "openapi-fetch";

import { accessToken, refresh } from "@/lib/auth/session";

import { API_URL } from "./config";
import { connectionError, toApiError } from "./errors";
import type { paths } from "./schema";

/** Adds the access token. If it is rejected all the same, refreshes once and repeats the request. */
async function authorizedFetch(request: Request): Promise<Response> {
  const token = await accessToken();
  const response = await send(request.clone(), token);
  if (response.status !== 401 || token === undefined) {
    return response;
  }
  const renewed = await refresh(token);
  return renewed.status === "authenticated" ? send(request, renewed.accessToken) : response;
}

async function send(request: Request, token: string | undefined): Promise<Response> {
  if (token !== undefined) {
    request.headers.set("Authorization", `Bearer ${token}`);
  }
  try {
    return await fetch(request);
  } catch {
    throw connectionError();
  }
}

export const api = createClient<paths>({ baseUrl: API_URL, fetch: authorizedFetch });

/** For the few endpoints that work without a login. */
export const publicApi = createClient<paths>({ baseUrl: API_URL, fetch: (request) => send(request, undefined) });

/**
 * For confirming a code and the patient's own device. The backend keeps a remembered device in a cookie
 * that scripts can't read, so these requests must send and accept cookies.
 */
export const deviceApi = createClient<paths>({ baseUrl: API_URL, credentials: "include", fetch: (request) => send(request, undefined) });

/** For the chat on a hospital's website. The token belongs to one conversation and is never renewed. */
export const patientApi = (token: string) => createClient<paths>({ baseUrl: API_URL, fetch: (request) => send(request, token) });

type Result = { data?: unknown; error?: unknown; response: Response };

/** Returns the body, or throws an ApiError. T narrows it to the types in `types.ts`. */
export async function call<T = void>(request: Promise<Result>): Promise<T> {
  const { data, error, response } = await request;
  if (!response.ok) {
    throw toApiError(response.status, error);
  }
  return data as T;
}
