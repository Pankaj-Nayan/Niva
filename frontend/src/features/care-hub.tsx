"use client";

import Link from "next/link";
import { useSelectedLayoutSegment } from "next/navigation";
import { useCallback, useEffect, useRef, useState } from "react";

import { LanguageChoice, LANGUAGES } from "@/components/languages";
import { BloodHelp } from "@/features/blood-help";
import { CARE_TEXTS, type Service } from "@/features/care-texts";
import { Button } from "@/components/ui";
import { MyCare } from "@/features/my-care";
import { MyDevices } from "@/features/my-devices";
import { TodaysMedicines } from "@/features/my-medicines";
import { MyMessages } from "@/features/my-messages";
import { InstallHint, NextVisit, useNewMessages, usePatientAppWorker } from "@/features/patient-app";
import { Assistant, usePublicHospital, Verification } from "@/features/patient-chat";
import { TEXTS } from "@/features/patient-chat-texts";
import { Problem } from "@/features/patient-problem";
import { deviceApi, patientApi } from "@/lib/api/client";
import { ApiError } from "@/lib/api/errors";
import type { Language, PatientToken } from "@/lib/api/types";
import { rememberLanguage, useDeviceLanguage } from "@/lib/device-language";

const SERVICES: Service[] = ["talk", "messages", "my-care", "blood"];

type Access = { kind: "checking" } | { kind: "offline" } | { kind: "out"; expired: boolean } | { kind: "in"; token: string };

/**
 * Everything a hospital offers its patients online. It is the layout of the pages below it, so the
 * proof of the phone number and the conversation live on while the patient goes from one service to
 * another. The token is kept in memory only. A phone where the patient chose to stay signed in also
 * has a cookie that scripts can't read, and gets a new token with it after reloading or a long pause.
 */
export function CareHub({ slug, voice }: { slug: string; voice: boolean }) {
  usePatientAppWorker();
  const segment = useSelectedLayoutSegment();
  const service = SERVICES.find((one) => one === segment);
  const [access, setAccess] = useState<Access>({ kind: "checking" });
  const hospital = usePublicHospital(slug);
  const language = useDeviceLanguage() ?? hospital.data?.language ?? "ENGLISH";
  const texts = TEXTS[language];
  const labels = CARE_TEXTS[language];
  const heading = useRef<HTMLHeadingElement>(null);
  const shownBefore = useRef(service);
  const spoken = useRef(language);
  useEffect(() => {
    spoken.current = language;
  }, [language]);

  /** Asks for a token with this phone's cookie, if it has one. */
  const resume = useCallback(
    async (because: "start" | "expired" | "new") => {
      setAccess({ kind: "checking" });
      try {
        const { data, response } = await deviceApi.POST("/api/v1/public/hospitals/{slug}/session/resume", { params: { path: { slug } }, body: { language: spoken.current, newConversation: because === "new" } });
        setAccess(response.status === 200 && data ? { kind: "in", token: (data as PatientToken).token } : { kind: "out", expired: because === "expired" });
      } catch {
        setAccess({ kind: "offline" });
      }
    },
    [slug],
  );
  const restart = useCallback((because?: "expired") => void resume(because ?? "new"), [resume]);
  const signedOut = useCallback(() => setAccess({ kind: "out", expired: false }), []);

  const started = useRef(false);
  useEffect(() => {
    if (hospital.data && !started.current) {
      started.current = true;
      void resume("start");
    }
  }, [hospital.data, resume]);

  // The page changes under the same frame. Without this, a screen reader would stay on the link.
  useEffect(() => {
    if (shownBefore.current !== service) {
      shownBefore.current = service;
      heading.current?.focus();
    }
  }, [service]);

  const name = hospital.data?.name ?? "Niva";
  return (
    <main lang={LANGUAGES[language].tag} className="mx-auto flex h-dvh max-w-2xl flex-col bg-sheet">
      <header className="flex items-end justify-between gap-4 bg-gentian px-4 py-3 text-white">
        <div>
          {service && <p className="text-sm">{name}</p>}
          <h1 ref={heading} tabIndex={-1} className="text-xl">
            {service ? labels.services[service].name : name}
          </h1>
          <p className="text-sm">{texts.emergency}</p>
        </div>
        {service && (
          <Link href={`/care/${slug}`} className="flex min-h-12 shrink-0 items-center px-1 font-medium underline underline-offset-4 outline-offset-[-3px] focus-visible:outline-white">
            {labels.all}
          </Link>
        )}
      </header>
      {hospital.isPending && (
        <p role="status" className="p-4 text-ink-soft">
          {texts.loading}
        </p>
      )}
      {hospital.error && (
        <div className="p-4">
          <Problem>{hospital.error instanceof ApiError && hospital.error.status === 404 ? texts.unavailable : texts.failed}</Problem>
        </div>
      )}
      {hospital.data && (
        <>
          {!service && <Services slug={slug} language={language} token={access.kind === "in" ? access.token : undefined} />}
          {service === "blood" && (
            <div className="grow overflow-y-auto p-4">
              <BloodHelp slug={slug} language={language} token={access.kind === "in" ? access.token : undefined} />
            </div>
          )}
          {access.kind === "in" ? (
            <Verified key={access.token} slug={slug} token={access.token} language={language} voice={voice} service={service} onRestart={restart} onSignedOut={signedOut} />
          ) : (
            service &&
            service !== "blood" && (
              <div className="grid gap-5 overflow-y-auto p-4">
                {access.kind === "checking" && (
                  <p role="status" className="text-ink-soft">
                    {texts.resuming}
                  </p>
                )}
                {access.kind === "offline" && (
                  <>
                    <Problem>{texts.failed}</Problem>
                    <Button look="primary" className="min-h-12 justify-self-start" onClick={() => void resume("start")}>
                      {labels.retry}
                    </Button>
                  </>
                )}
                {access.kind === "out" && (
                  <>
                    {access.expired && <Problem>{texts.expired}</Problem>}
                    <Verification slug={slug} language={language} texts={texts} countryCodes={hospital.data.countryCodes} start={labels.start} offerRemember onVerified={(token) => setAccess({ kind: "in", token })} />
                  </>
                )}
              </div>
            )
          )}
        </>
      )}
    </main>
  );
}

function Services({ slug, language, token }: { slug: string; language: Language; token?: string }) {
  const labels = CARE_TEXTS[language];
  return (
    <div className="grid gap-6 overflow-y-auto p-4">
      {token && <NextVisit key={token} token={token} slug={slug} language={language} />}
      {token && <TodaysMedicines key={token} token={token} language={language} />}
      <LanguageChoice label={TEXTS[language].language} value={language} onChange={rememberLanguage} />
      <nav aria-label={labels.title}>
        <ul className="grid gap-3">
          {SERVICES.map((service) => (
            <li key={service}>
              <Link
                href={`/care/${slug}/${service}`}
                className={`block rounded-md px-5 ${service === "talk" ? "bg-gentian pt-10 pb-5 text-white hover:bg-gentian-deep" : "border border-ink-soft/50 py-4 hover:border-gentian hover:text-gentian"}`}
              >
                <span className={`block font-semibold ${service === "talk" ? "text-3xl" : "text-xl"}`}>
                  {labels.services[service].name}
                  {service === "messages" && token && <NewMessages key={token} token={token} slug={slug} language={language} />}
                </span>
                {labels.services[service].hint}
              </Link>
            </li>
          ))}
        </ul>
      </nav>
      <InstallHint language={language} />
    </div>
  );
}

function NewMessages({ token, slug, language }: { token: string; slug: string; language: Language }) {
  const count = useNewMessages(token, slug, false);
  return count > 0 ? <span className="ms-2 rounded-full bg-iodine px-2 py-0.5 align-middle text-sm text-white">{CARE_TEXTS[language].app.newMessages(count)}</span> : null;
}

/** Opening the messages counts as reading them. */
function MessagesRead({ token, slug }: { token: string; slug: string }) {
  useNewMessages(token, slug, true);
  return null;
}

type VerifiedProps = { slug: string; token: string; language: Language; voice: boolean; service?: Service; onRestart: (because?: "expired") => void; onSignedOut: () => void };

/** The services that need a confirmed phone number. The conversation and a half-finished booking wait while hidden. */
function Verified({ slug, token, language, voice, service, onRestart, onSignedOut }: VerifiedProps) {
  const [api] = useState(() => patientApi(token));
  const [declined, setDeclined] = useState(false);
  const [spoken] = useState(language); // the assistant goes on in the language it started in
  const expired = useCallback(() => onRestart("expired"), [onRestart]);
  const labels = CARE_TEXTS[language];
  return (
    <>
      <div className={service === "talk" ? "contents" : "hidden"}>
        {declined ? (
          <div className="grid gap-4 p-4">
            <p>{labels.withoutAssistant}</p>
            <Link href={`/care/${slug}/my-care`} className="flex min-h-12 items-center justify-self-start rounded-sm bg-gentian px-4 font-medium text-white hover:bg-gentian-deep">
              {labels.services["my-care"].name}
            </Link>
            <button type="button" onClick={() => setDeclined(false)} className="min-h-12 justify-self-start font-medium text-gentian underline underline-offset-4">
              {labels.askAgain}
            </button>
          </div>
        ) : (
          <Assistant api={api} language={spoken} texts={TEXTS[spoken]} voice={voice} visible={service === "talk"} onRestart={onRestart} onDeclined={() => setDeclined(true)} />
        )}
      </div>
      <div className={service === "my-care" ? "grow overflow-y-auto p-4" : "hidden"}>
        <MyCare api={api} language={language} visible={service === "my-care"} onExpired={expired} />
        {service === "my-care" && <MyDevices slug={slug} api={api} language={language} onSignedOut={onSignedOut} />}
      </div>
      {service === "messages" && (
        <div className="grow overflow-y-auto p-4">
          <MyMessages api={api} language={language} onExpired={expired} />
          <MessagesRead token={token} slug={slug} />
        </div>
      )}
    </>
  );
}
