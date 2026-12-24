"use client";

import { useEffect, useRef } from "react";

import { API_URL } from "@/lib/api/config";
import { accessToken } from "@/lib/auth/session";
import { readEvents, type ServerEvent } from "@/lib/server-events";

const wait = (ms: number, signal: AbortSignal) =>
  new Promise<void>((resolve) => {
    const timer = setTimeout(resolve, ms);
    signal.addEventListener("abort", () => {
      clearTimeout(timer);
      resolve();
    });
  });

/**
 * Listens to a stream of server-sent events while the component is shown. The backend ends a stream when the
 * access token expires; it is opened again with a fresh one, and after a failure with growing pauses. "ready"
 * arrives too: whatever happened while the stream was closed can be loaded then.
 */
export function useEventStream(path: string, onEvent: (event: ServerEvent) => void) {
  const handler = useRef(onEvent);
  useEffect(() => {
    handler.current = onEvent;
  });
  useEffect(() => {
    const stop = new AbortController();
    void (async () => {
      let failures = 0;
      while (!stop.signal.aborted) {
        try {
          const token = await accessToken();
          if (token === undefined) return;
          const response = await fetch(`${API_URL}${path}`, {
            headers: { Authorization: `Bearer ${token}`, Accept: "text/event-stream" },
            signal: stop.signal,
          });
          if (response.status === 403) return;
          if (response.ok) {
            failures = 0;
            await readEvents(response, (event) => handler.current(event));
          }
        } catch {
          // Offline, or the page was left. Tried again below unless it was left.
        }
        failures += 1;
        await wait(Math.min(30_000, 1_000 * 2 ** Math.min(failures, 5)), stop.signal);
      }
    })();
    return () => stop.abort();
  }, [path]);
}
