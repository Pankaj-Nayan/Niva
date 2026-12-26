"use client";

import { useEffect, useId, useState } from "react";

import { CARE_TEXTS } from "@/features/care-texts";
import type { CallChoice } from "@/features/patient-chat";
import { Receptionist } from "@/features/receptionist";
import { SERVICE_TEXTS, type StageService } from "@/features/service-texts";
import type { Language } from "@/lib/api/types";

/**
 * The top of the patient's phone, drawn around the real page on a wide screen: the time, the camera and the
 * signal. Decoration only, so screen readers skip it. The time is filled in after the page has loaded, so the
 * page drawn by the server and the one in the browser agree.
 */
export function PhoneStatus() {
  const [now, setNow] = useState<string>();
  useEffect(() => {
    const tick = () => {
      const time = new Date();
      setNow(`${time.getHours()}:${String(time.getMinutes()).padStart(2, "0")}`);
    };
    tick();
    const every = window.setInterval(tick, 15_000);
    return () => window.clearInterval(every);
  }, []);
  return (
    <div aria-hidden="true" className="hidden shrink-0 items-center justify-between px-7 pt-3 pb-2 text-sm font-semibold text-navy tabular-nums lg:flex">
      <span className="w-12">{now}</span>
      <span className="h-6 w-24 rounded-full bg-navy" />
      <span className="flex w-12 items-center justify-end gap-1">
        <svg viewBox="0 0 16 12" className="h-3 w-4 fill-navy">
          <rect x="0" y="8" width="3" height="4" rx="0.5" />
          <rect x="4.3" y="5.5" width="3" height="6.5" rx="0.5" />
          <rect x="8.6" y="3" width="3" height="9" rx="0.5" />
          <rect x="12.9" y="0" width="3" height="12" rx="0.5" />
        </svg>
        <svg viewBox="0 0 24 12" className="h-3 w-6 fill-none stroke-navy stroke-[1.5]">
          <rect x="1" y="1" width="19" height="10" rx="2.5" />
          <rect x="3" y="3" width="13" height="6" rx="1" className="fill-navy stroke-0" />
          <path d="M22 4.5v3" />
        </svg>
      </span>
    </div>
  );
}

/** What the page is for. Beside the phone on a wide screen, under it on a phone, where it gets a heading. */
export function ServiceAbout({ service, language, className = "" }: { service: StageService; language: Language; className?: string }) {
  const texts = SERVICE_TEXTS[language];
  const id = useId();
  return (
    <section aria-labelledby={id} className={`grid content-start gap-3 text-ink-soft md:text-lg ${className}`}>
      <h2 id={id} className="text-lg font-semibold text-navy lg:sr-only">
        {texts.about}
      </h2>
      {texts.explain[service].map((line) => (
        <p key={line}>{line}</p>
      ))}
    </section>
  );
}

/**
 * Numbered examples that open one at a time with a tap, in the language of the page. Spoken lines are in quotes,
 * with their meaning in English when the page isn't. Details and summary: keyboards and screen readers know them.
 */
export function ThingsToTry({ service, language, className = "" }: { service: StageService; language: Language; className?: string }) {
  const texts = SERVICE_TEXTS[language];
  const id = useId();
  return (
    <section aria-labelledby={id} className={`glass self-start overflow-hidden rounded-card ${className}`}>
      <div className="border-b border-rule px-5 py-4">
        <h2 id={id} className="text-lg font-semibold text-navy">
          {texts.tryTitle}
        </h2>
        <p className="mt-1 text-sm text-ink-soft">{texts.tryHint}</p>
      </div>
      <ul className="divide-y divide-rule">
        {texts.scripts[service].map((script, index) => (
          <li key={script.title}>
            <details open={index === 0} className="group">
              <summary className="flex min-h-12 cursor-pointer list-none items-center justify-between gap-3 px-5 py-2 font-medium text-navy outline-offset-[-3px] hover:bg-white/70 [&::-webkit-details-marker]:hidden">
                {script.title}
                <svg aria-hidden="true" viewBox="0 0 24 24" className="size-5 shrink-0 fill-none stroke-ink-soft stroke-2 transition-transform group-open:rotate-180 motion-reduce:transition-none">
                  <path d="m6 9 6 6 6-6" />
                </svg>
              </summary>
              <ol className="grid gap-4 px-5 pt-1 pb-5">
                {script.steps.map((step, number) => (
                  <li key={step.say} className="grid grid-cols-[1.75rem_1fr] gap-x-2">
                    <span aria-hidden="true" className="grid size-6 place-items-center rounded-full bg-white text-xs font-semibold text-navy shadow-sm">
                      {number + 1}
                    </span>
                    <div className="grid gap-1">
                      <p className="font-medium text-navy">{step.spoken ? `“${step.say}”` : step.say}</p>
                      {step.meaning && (
                        <p lang="en" className="text-sm text-ink-soft italic">
                          {step.meaning}
                        </p>
                      )}
                      <p className="text-sm text-ink-soft">{step.then}</p>
                    </div>
                  </li>
                ))}
              </ol>
            </details>
          </li>
        ))}
      </ul>
      {service === "talk" && <p className="border-t border-rule px-5 py-4 text-sm text-ink-soft">{texts.keysNote}</p>}
    </section>
  );
}

/** Greetings around the call button, in the three languages: decoration, as the button has its own name. */
const GREETINGS = [
  { text: "ನಮಸ್ಕಾರ", lang: "kn", place: "-top-1 right-full -mr-4 bg-[#ffe08a]" },
  { text: "नमस्ते", lang: "hi", place: "top-1/2 left-full -ml-1 -translate-y-1/2 bg-[#ffd3c8]" },
  { text: "Hello", lang: "en", place: "-bottom-1 right-full -mr-4 bg-[#e4defc]" },
];

/**
 * The top of Talk to Niva: the hospital, Niva, and a round button that does the next step towards a call. It calls
 * when the patient may; before that it takes them to what is still needed (the phone number, or agreeing to the
 * chat). Where calls aren't offered there is no button, only the way to write. Niva stands large above the button;
 * once there is a conversation (`compact`) she moves beside it, so the messages have the room.
 */
export function CallHero({ hospital, language, choice, compact = false }: { hospital: string; language: Language; choice: CallChoice; compact?: boolean }) {
  const texts = SERVICE_TEXTS[language];
  const id = useId();
  const busy = choice.kind === "busy";
  const hint =
    choice.kind === "call" ? texts.callHint : choice.kind === "first" ? (choice.before === "phone" ? texts.callFirst : texts.callAgree) : choice.kind === "write" ? texts.writeInstead : undefined;
  const press = () => {
    if (choice.kind === "call") {
      choice.start();
    } else if (choice.kind === "first") {
      const target = document.getElementById(choice.target);
      target?.scrollIntoView({ block: "center" });
      target?.focus();
    }
  };
  return (
    <section aria-labelledby={`${id}-name`} className="grid shrink-0 justify-items-center gap-1 border-b border-rule px-4 pt-3 pb-4 text-center">
      <p id={`${id}-name`} className="text-xl font-bold text-navy">
        {hospital}
      </p>
      <p className="text-sm text-ink-soft">{texts.receptionist}</p>
      <div className={`mt-3 flex items-center justify-center ${compact ? "gap-16" : "flex-col gap-6"}`}>
        <Receptionist alt={CARE_TEXTS[language].receptionist} size="small" bubble={false} className={compact ? "w-24" : "w-44"} />
        {choice.kind !== "write" && choice.kind !== "none" && (
          <div className="relative">
            <button
              type="button"
              onClick={press}
              disabled={busy}
              aria-labelledby={`${id}-call`}
              aria-describedby={hint ? `${id}-hint` : undefined}
              className="grid size-24 place-items-center rounded-full bg-accent bg-linear-to-b from-white/12 to-transparent text-white shadow-featured ring-8 ring-white/70 transition duration-200 hover:scale-105 hover:bg-accent-deep disabled:opacity-70 disabled:hover:scale-100 motion-reduce:hover:scale-100"
            >
              <svg aria-hidden="true" viewBox="0 0 24 24" className={`size-10 fill-none stroke-current stroke-2 [stroke-linecap:round] [stroke-linejoin:round] ${busy ? "motion-safe:animate-pulse" : ""}`}>
                <path d="M22 16.9v3a2 2 0 0 1-2.2 2 19.8 19.8 0 0 1-8.6-3.1 19.5 19.5 0 0 1-6-6A19.8 19.8 0 0 1 2.1 4.2 2 2 0 0 1 4.1 2h3a2 2 0 0 1 2 1.7c.1.9.4 1.8.7 2.7a2 2 0 0 1-.5 2.1L8 9.8a16 16 0 0 0 6 6l1.3-1.3a2 2 0 0 1 2.1-.4c.9.3 1.8.6 2.7.7a2 2 0 0 1 1.7 2Z" />
              </svg>
            </button>
            {GREETINGS.map((greeting) => (
              <span key={greeting.lang} lang={greeting.lang} aria-hidden="true" className={`absolute rounded-full px-2.5 py-0.5 text-[0.8125rem] font-semibold whitespace-nowrap text-navy shadow-sm ${greeting.place}`}>
                {greeting.text}
              </span>
            ))}
          </div>
        )}
      </div>
      {choice.kind !== "none" && choice.kind !== "write" && (
        <p id={`${id}-call`} className="mt-4 text-lg font-semibold text-navy">
          {busy ? texts.callBusy : texts.call}
        </p>
      )}
      {hint && (
        <p id={`${id}-hint`} className="max-w-72 text-sm text-ink-soft">
          {hint}
        </p>
      )}
    </section>
  );
}
