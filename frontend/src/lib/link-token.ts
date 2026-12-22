import { useSyncExternalStore } from "react";

const never = () => () => undefined;

const readToken = () => new URLSearchParams(window.location.hash.slice(1)).get("token");

/**
 * The one-time token of an e-mailed link: undefined while the page loads, null if it is missing.
 * It is in the part of the link after "#", which browsers don't send to any server.
 */
export function useLinkToken(): string | null | undefined {
  return useSyncExternalStore(never, readToken, () => undefined);
}
