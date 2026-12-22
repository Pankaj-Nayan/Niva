"use client";

import type { ReactNode } from "react";

import { LanguageChoice, LANGUAGES } from "@/components/languages";
import { START_TEXTS } from "@/features/start-texts";
import { rememberLanguage, useDeviceLanguage } from "@/lib/device-language";

/** The frame of the pages before a hospital is chosen, in the language of this device. */
export function StartPage({ children }: { children: (texts: (typeof START_TEXTS)["ENGLISH"]) => ReactNode }) {
  const language = useDeviceLanguage() ?? "ENGLISH";
  const texts = START_TEXTS[language];
  return (
    <div lang={LANGUAGES[language].tag} className="grid min-h-dvh grid-rows-[auto_1fr] md:grid-cols-[minmax(16rem,2fr)_3fr] md:grid-rows-1">
      <header className="flex flex-col justify-end gap-3 bg-gentian p-6 text-white md:p-10">
        <p className="text-5xl font-semibold [font-stretch:80%] md:text-7xl">Niva</p>
        <p>{texts.emergency}</p>
      </header>
      <main className="flex items-start p-6 pt-8 md:items-center md:p-16">
        <div className="grid w-full max-w-md gap-8">
          <LanguageChoice label={texts.language} value={language} onChange={rememberLanguage} />
          {children(texts)}
        </div>
      </main>
    </div>
  );
}
