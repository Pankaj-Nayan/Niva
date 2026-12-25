"use client";

import type { ReactNode } from "react";

import { LanguageChoice, LANGUAGES } from "@/components/languages";
import { EmergencyLine, Lobby } from "@/components/lobby";
import { START_TEXTS } from "@/features/start-texts";
import { rememberLanguage, useDeviceLanguage } from "@/lib/device-language";

/** The frame of the pages before a hospital is chosen, in the language of this device: the lobby, with a glass card. */
export function StartPage({ children }: { children: (texts: (typeof START_TEXTS)["ENGLISH"]) => ReactNode }) {
  const language = useDeviceLanguage() ?? "ENGLISH";
  const texts = START_TEXTS[language];
  return (
    <Lobby lang={LANGUAGES[language].tag} languages={<LanguageChoice label={texts.language} value={language} onChange={rememberLanguage} order={["ENGLISH", "KANNADA", "HINDI"]} compact />}>
      <div className="mx-auto grid max-w-lg gap-6">
        <div className="glass rounded-t-2xl rounded-b-md p-6 md:p-10">{children(texts)}</div>
        <EmergencyLine text={texts.emergency} />
      </div>
    </Lobby>
  );
}
