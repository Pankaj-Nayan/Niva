"use client";

import { useEffect, useSyncExternalStore } from "react";

import { refresh, sessionStore, type Session } from "./session";

const LOADING: Session = { status: "loading" };

/** The current session. The first use after a page load restores it from the refresh cookie. */
export function useSession(): Session {
  const session = useSyncExternalStore(sessionStore.subscribe, sessionStore.get, () => LOADING);
  useEffect(() => {
    if (sessionStore.get().status === "loading") {
      refresh().catch(() => undefined); // stays "loading"; the caller offers a retry
    }
  }, []);
  return session;
}
