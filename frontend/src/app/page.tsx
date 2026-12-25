"use client";

import Link from "next/link";
import type { ReactNode } from "react";

import { LanguageChoice, LANGUAGES } from "@/components/languages";
import { EmergencyLine, Lobby } from "@/components/lobby";
import { Receptionist } from "@/features/receptionist";
import { START_TEXTS } from "@/features/start-texts";
import type { Language } from "@/lib/api/types";
import { rememberLanguage, useDeviceLanguage } from "@/lib/device-language";

const ORDER: readonly Language[] = ["ENGLISH", "KANNADA", "HINDI"];

/** The entrance: who is visiting, patient or staff, and what Niva promises. Leads to both logins. */
export default function Entrance() {
  const language = useDeviceLanguage() ?? "ENGLISH";
  const texts = START_TEXTS[language];
  return (
    <Lobby lang={LANGUAGES[language].tag} languages={<LanguageChoice label={texts.language} value={language} onChange={rememberLanguage} order={ORDER} compact />}>
      <div className="entrance-doors" aria-hidden="true">
        <div className="entrance-door" />
        <div className="entrance-door" />
      </div>

      <section aria-labelledby="welcome" className="grid gap-x-12 gap-y-6 [grid-template-areas:'welcome'_'niva'_'doors'] md:grid-cols-[minmax(0,1fr)_minmax(16rem,24rem)] md:[grid-template-areas:'welcome_niva'_'doors_niva']">
        <div className="[grid-area:welcome]">
          <h1 id="welcome" className="text-5xl leading-none font-semibold text-gentian-deep [font-stretch:78%] md:text-7xl">
            {texts.welcome}
          </h1>
          <p className="mt-4 max-w-[34rem] text-lg text-ink-soft md:text-xl">{texts.intro}</p>
        </div>

        <Receptionist alt={texts.receptionist} className="mx-auto h-56 w-full max-w-72 [grid-area:niva] md:h-[26rem] md:max-w-none md:self-end" />

        <div className="[grid-area:doors]">
          <h2 className="mb-4 text-3xl font-semibold [font-stretch:85%] md:text-4xl">{texts.whoIsVisiting}</h2>
          <ul className="grid gap-4 sm:grid-cols-2">
            <li>
              <Door href="/care" title={texts.patient} hint={texts.patientHint} icon={<PatientIcon />} primary />
            </li>
            <li>
              <Door href="/login" title={texts.staff} hint={texts.staffHint} icon={<StaffIcon />} />
            </li>
          </ul>
        </div>
      </section>

      <section aria-labelledby="promises" className="mt-12 md:mt-16">
        <h2 id="promises" className="sr-only">
          {texts.promises}
        </h2>
        <ul className="grid gap-3 md:grid-cols-3">
          <Sign icon={<LanguageIcon />} title={texts.ownLanguage} text={texts.ownLanguageHint} />
          <Sign icon={<HandoverIcon />} title={texts.handover} text={texts.handoverHint} />
          <Sign icon={<ApprovedIcon />} title={texts.approved} text={texts.approvedHint} />
        </ul>
      </section>

      <div className="mt-6 max-w-xl">
        <EmergencyLine text={texts.emergency} />
      </div>
    </Lobby>
  );
}

/** A card shaped like a glass door, with its push bar on the right. */
function Door({ href, title, hint, icon, primary = false }: { href: string; title: string; hint: string; icon: ReactNode; primary?: boolean }) {
  const look = primary ? "border-gentian-deep bg-gentian text-white hover:bg-gentian-deep" : "glass text-ink hover:border-gentian";
  return (
    <Link href={href} className={`relative flex h-full min-h-36 flex-col gap-2 rounded-t-2xl rounded-b-md border-2 p-5 pr-12 transition-colors ${look}`}>
      <span className={primary ? "text-white" : "text-gentian"}>{icon}</span>
      <span className="text-2xl font-semibold [font-stretch:88%]">{title}</span>
      <span className={primary ? "text-white/90" : "text-ink-soft"}>{hint}</span>
      <span aria-hidden="true" className={`absolute top-1/2 right-4 h-16 w-1.5 -translate-y-1/2 rounded-full ${primary ? "bg-white/60" : "bg-gentian/40"}`} />
    </Link>
  );
}

/** Like the direction signs in a hospital corridor. */
function Sign({ icon, title, text }: { icon: ReactNode; title: string; text: string }) {
  return (
    <li className="flex gap-4 rounded-md bg-gentian-deep p-4 text-white">
      <span className="grid size-12 shrink-0 place-items-center rounded-sm bg-white text-gentian-deep">{icon}</span>
      <div>
        <h3 className="text-lg leading-snug font-semibold">{title}</h3>
        <p className="text-white/85">{text}</p>
      </div>
    </li>
  );
}

const ICON = { viewBox: "0 0 24 24", "aria-hidden": true, className: "size-7", fill: "none", stroke: "currentColor", strokeWidth: 1.8, strokeLinecap: "round", strokeLinejoin: "round" } as const;

function PatientIcon() {
  return (
    <svg {...ICON}>
      <circle cx="12" cy="7" r="3.5" />
      <path d="M5 21v-2a7 7 0 0 1 14 0v2M12 14v4M10 16h4" />
    </svg>
  );
}

function StaffIcon() {
  return (
    <svg {...ICON}>
      <circle cx="12" cy="7" r="3.5" />
      <path d="M5 21v-2a7 7 0 0 1 14 0v2M7.5 7a4.5 4.5 0 0 1 9 0M7 6.5v2M17 6.5v2M17 8.5c0 2-1.5 3-3.5 3" />
    </svg>
  );
}

function LanguageIcon() {
  return (
    <svg {...ICON}>
      <path d="M4 5h11v8H9l-3 3v-3H4zM15 9h5v8h-2v3l-3-3h-3v-2" />
    </svg>
  );
}

function HandoverIcon() {
  return (
    <svg {...ICON}>
      <path d="M12 3 2.5 19.5h19zM12 9.5v4.5M12 16.8v.2" />
    </svg>
  );
}

function ApprovedIcon() {
  return (
    <svg {...ICON}>
      <path d="M6 3h9l4 4v14H6zM15 3v4h4M9 13.5l2.2 2.2L16 11" />
    </svg>
  );
}
