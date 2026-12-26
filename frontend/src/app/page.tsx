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

      <section aria-labelledby="welcome" className="grid gap-x-14 gap-y-8 lg:gap-x-19 [grid-template-areas:'niva'_'welcome'_'doors'] md:grid-cols-[minmax(0,1fr)_minmax(16rem,25.25rem)] md:[grid-template-areas:'welcome_niva'_'doors_niva']">
        <div className="[grid-area:welcome]">
          <p className="eyebrow md:text-sm">{texts.welcome}</p>
          <h1 id="welcome" className="mt-4 text-[2.5rem] leading-[1.05] font-bold tracking-tight text-navy md:max-w-[33rem] md:text-[4rem]">
            <Highlighted text={texts.whoIsVisiting} />
          </h1>
          <p className="mt-4 max-w-[34rem] text-ink-soft md:text-lg">{texts.intro}</p>
        </div>

        <Receptionist alt={texts.receptionist} className="mx-auto w-full max-w-[19.25rem] [grid-area:niva] md:w-full md:max-w-[25.25rem] md:self-center" />

        <div className="[grid-area:doors]">
          <h2 className="sr-only">{texts.chooseDoor}</h2>
          <ul className="grid gap-4 sm:grid-cols-2">
            <li>
              <Door href="/care" title={texts.patient} hint={texts.patientHint} go={texts.continuePatient} icon={<PatientIcon />} />
            </li>
            <li>
              <Door href="/login" title={texts.staff} hint={texts.staffHint} go={texts.continueStaff} icon={<StaffIcon />} />
            </li>
          </ul>
          <section aria-labelledby="promises" className="mt-8">
            <h2 id="promises" className="sr-only">
              {texts.promises}
            </h2>
            <ul className="grid gap-3 md:grid-cols-3">
              <Sign icon={<LanguageIcon />} title={texts.ownLanguage} text={texts.ownLanguageHint} />
              <Sign icon={<HandoverIcon />} title={texts.handover} text={texts.handoverHint} />
              <Sign icon={<ApprovedIcon />} title={texts.approved} text={texts.approvedHint} />
            </ul>
          </section>
        </div>
      </section>

      <div className="mt-6 max-w-xl">
        <EmergencyLine text={texts.emergency} />
      </div>
    </Lobby>
  );
}

/** The last word of the question in blue, as on a sign. The whole sentence stays one heading for screen readers. */
function Highlighted({ text }: { text: string }) {
  const split = text.lastIndexOf(" ");
  if (split < 0) {
    return text;
  }
  return (
    <>
      {text.slice(0, split)}{" "}
      <span className="bg-gradient-to-r from-accent-deep to-[#0c7cc4] bg-clip-text text-transparent">{text.slice(split + 1)}</span>
    </>
  );
}

/** A glass card: who you are, what you find behind it, and the way in. */
function Door({ href, title, hint, go, icon }: { href: string; title: string; hint: string; go: string; icon: ReactNode }) {
  return (
    <Link href={href} className="glass group flex h-full min-h-52 flex-col gap-1.5 rounded-card p-6 transition hover:-translate-y-0.5 hover:border-accent/40 motion-reduce:hover:translate-y-0">
      <span className="mb-2 grid size-12 place-items-center rounded-full border border-[#b3daf0] bg-[#c7e7f7] text-accent">{icon}</span>
      <span className="text-lg font-semibold text-navy">{title}</span>
      <span className="text-[0.9375rem] leading-6 text-ink-soft">{hint}</span>
      <span className="mt-auto inline-flex items-center gap-1.5 pt-2 font-semibold text-accent">
        {go}
        <svg {...ARROW}>
          <path d="M5 12h14M13 6l6 6-6 6" />
        </svg>
      </span>
    </Link>
  );
}

/** What Niva promises, each on its own small glass card. */
function Sign({ icon, title, text }: { icon: ReactNode; title: string; text: string }) {
  return (
    <li className="glass flex flex-col gap-1.5 rounded-[1.25rem] p-4">
      <span className="grid size-9 place-items-center rounded-full bg-[#c7e7f7] text-accent">{icon}</span>
      <h3 className="text-[0.9375rem] leading-snug font-semibold text-navy">{title}</h3>
      <p className="text-sm text-ink-soft">{text}</p>
    </li>
  );
}

const ARROW = { viewBox: "0 0 24 24", "aria-hidden": true, className: "size-4 transition-transform group-hover:translate-x-0.5 motion-reduce:transition-none", fill: "none", stroke: "currentColor", strokeWidth: 2, strokeLinecap: "round", strokeLinejoin: "round" } as const;

const ICON = { viewBox: "0 0 24 24", "aria-hidden": true, className: "size-6", fill: "none", stroke: "currentColor", strokeWidth: 1.8, strokeLinecap: "round", strokeLinejoin: "round" } as const;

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
