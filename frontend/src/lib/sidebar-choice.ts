import { useSyncExternalStore } from "react";

const KEY = "niva-sidebar";
const listeners = new Set<() => void>();
/** Also holds the choice where the browser refuses storage. */
let chosen = false;

function read(): boolean {
  try {
    const stored = localStorage.getItem(KEY);
    return stored === null ? chosen : stored === "small";
  } catch {
    return chosen;
  }
}

function subscribe(listener: () => void) {
  listeners.add(listener);
  return () => void listeners.delete(listener);
}

export function rememberCollapsed(collapsed: boolean) {
  chosen = collapsed;
  try {
    localStorage.setItem(KEY, collapsed ? "small" : "wide");
  } catch {
    // kept for this page only
  }
  listeners.forEach((listener) => listener());
}

/** Whether the member of staff made the menu small on this computer. */
export const useCollapsed = () => useSyncExternalStore(subscribe, read, () => false);
