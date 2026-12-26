import type { ReactNode } from "react";

import { NivaSign } from "@/components/brand";

/**
 * The frame of every page before login: the light aqua wall, the Niva sign at the top left and, where the page
 * has one, the language switch at the top right. No hooks, so server pages can use it too.
 */
export function Lobby({ lang, languages, children }: { lang?: string; languages?: ReactNode; children: ReactNode }) {
  return (
    <div lang={lang} className="aqua-wall min-h-dvh">
      <header className="mx-auto flex max-w-[78rem] flex-wrap items-center justify-between gap-3 px-5 pt-4 md:px-9 md:pt-6">
        <NivaSign />
        {languages}
      </header>
      <main className="mx-auto max-w-[78rem] px-5 pt-6 pb-20 md:px-9 md:pt-6">{children}</main>
    </div>
  );
}

/** "In an emergency, call 112." as a link that dials it on a phone. */
export function EmergencyLine({ text }: { text: string }) {
  return (
    <p className="overflow-hidden rounded-xl border border-iodine/25 bg-iodine-tint/90 shadow-card">
      <a href="tel:112" className="flex min-h-12 items-center gap-3 px-4 py-2 font-semibold text-iodine underline-offset-4 hover:underline">
        <svg viewBox="0 0 24 24" aria-hidden="true" className="size-6 shrink-0 fill-current">
          <path d="M6.6 10.8a15.1 15.1 0 0 0 6.6 6.6l2.2-2.2a1 1 0 0 1 1-.25 11.4 11.4 0 0 0 3.6.57 1 1 0 0 1 1 1V20a1 1 0 0 1-1 1A17 17 0 0 1 3 4a1 1 0 0 1 1-1h3.5a1 1 0 0 1 1 1c0 1.25.2 2.45.57 3.57a1 1 0 0 1-.25 1z" />
        </svg>
        {text}
      </a>
    </p>
  );
}
