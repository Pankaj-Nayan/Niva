"use client";

import { useId } from "react";

import { LANGUAGES } from "@/components/languages";
import { DEMO_TEXTS } from "@/features/demo-texts";
import { Problem } from "@/features/patient-problem";
import type { DemoPatient, Language } from "@/lib/api/types";

const key = (slug: string) => `niva.demo-patient.${slug}`;

/**
 * Which demo patient this browser is signed in as, to mark them after a reload. Only a hint for the panel: the
 * cookie decides who is signed in. Nothing is stored outside a demo, where there is nobody to choose.
 */
export function storedDemoPatient(slug: string): string | undefined {
  try {
    return localStorage.getItem(key(slug)) ?? undefined;
  } catch {
    return undefined;
  }
}

export function storeDemoPatient(slug: string, id: string | undefined) {
  try {
    if (id) {
      localStorage.setItem(key(slug), id);
    } else {
      localStorage.removeItem(key(slug));
    }
  } catch {
    // the panel then marks nobody after a reload
  }
}

/** White letters on each meet WCAG AA. */
const COLORS = ["bg-[#8a4b08]", "bg-[#1f4fa3]", "bg-[#4a3a9e]", "bg-[#0b6b5d]"];

type Props = {
  patients: DemoPatient[];
  language: Language;
  /** On Talk to Niva: "Calling as" instead of "Signed in as". */
  calling: boolean;
  /** Who is signed in; undefined for nobody, or somebody with a number of their own. */
  current?: string;
  /** Who is being signed in right now. */
  switching?: string;
  failed: boolean;
  onChoose: (id: string) => void;
  className?: string;
};

/** Only in a demo: made-up patients to become with a tap, in place of the code by SMS. */
export function DemoPatients({ patients, language, calling, current, switching, failed, onChoose, className = "" }: Props) {
  const texts = DEMO_TEXTS[language];
  const id = useId();
  return (
    <section aria-labelledby={id} className={`glass self-start rounded-card p-4 ${className}`}>
      <div className="flex items-center justify-between gap-3 px-1">
        <h2 id={id} className="font-semibold text-navy">
          {calling ? texts.callingAs : texts.signedInAs}
        </h2>
        <span className="rounded-full bg-navy px-3 py-0.5 text-sm font-semibold text-white">{texts.badge}</span>
      </div>
      <ul className="mt-3 grid gap-1">
        {patients.map((patient, index) => {
          const spoken = LANGUAGES[patient.language];
          const chosen = patient.id === (switching ?? current);
          return (
            <li key={patient.id}>
              <button
                type="button"
                aria-pressed={patient.id === current && !switching}
                aria-disabled={switching !== undefined}
                onClick={() => {
                  if (!switching && patient.id !== current) {
                    onChoose(patient.id);
                  }
                }}
                className={`flex min-h-14 w-full items-center gap-3 rounded-xl border px-3 py-2 text-start transition-colors motion-reduce:transition-none ${chosen ? "border-accent bg-white shadow-card" : "border-transparent hover:bg-white/60"}`}
              >
                <span aria-hidden="true" className={`grid size-9 shrink-0 place-items-center rounded-full font-semibold text-white ${COLORS[index % COLORS.length]}`}>
                  {patient.name.charAt(0)}
                </span>
                <span className="min-w-0 grow leading-snug">
                  <span lang="en" className="block font-medium text-navy">
                    {patient.name}
                  </span>
                  <span className="block text-sm text-ink-soft">{texts.story[patient.story]}</span>
                </span>
                <span className="shrink-0 text-sm text-ink-soft">
                  <span className="sr-only">
                    {texts.writesIn} <span lang={spoken.tag}>{spoken.label}</span>
                  </span>
                  <span aria-hidden="true" lang={spoken.tag}>
                    {spoken.short}
                  </span>
                </span>
              </button>
            </li>
          );
        })}
      </ul>
      <p role="status" className="sr-only">
        {switching && texts.switching}
      </p>
      {failed && (
        <div className="mt-3">
          <Problem>{texts.failed}</Problem>
        </div>
      )}
      <p className="mt-3 border-t border-rule px-1 pt-3 text-sm text-ink-soft">{texts.note}</p>
    </section>
  );
}
