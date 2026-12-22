import { useSyncExternalStore } from "react";

import { LANGUAGES } from "@/components/languages";
import type { Language } from "@/lib/api/types";

const KEY = "niva-language";
const listeners = new Set<() => void>();
/** Also holds the choice where the browser refuses storage, for example in a frame on another website. */
let chosen: Language | undefined;

function read(): Language | undefined {
  try {
    const stored = localStorage.getItem(KEY);
    return stored && Object.hasOwn(LANGUAGES, stored) ? (stored as Language) : chosen;
  } catch {
    return chosen;
  }
}

function subscribe(listener: () => void) {
  listeners.add(listener);
  window.addEventListener("storage", listener); // changed in another tab
  return () => {
    listeners.delete(listener);
    window.removeEventListener("storage", listener);
  };
}

export function rememberLanguage(language: Language) {
  chosen = language;
  try {
    localStorage.setItem(KEY, language);
  } catch {
    // kept for this page only
  }
  listeners.forEach((listener) => listener());
}

/** The language a patient chose on this device, the only thing the patient pages store. Undefined: none yet. */
export const useDeviceLanguage = () => useSyncExternalStore(subscribe, read, () => undefined);
