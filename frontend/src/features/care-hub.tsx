"use client";

import { useQuery, useQueryClient } from "@tanstack/react-query";
import Link from "next/link";
import { useRouter, useSelectedLayoutSegment } from "next/navigation";
import { type ReactNode, useCallback, useEffect, useRef, useState } from "react";

import { NivaMark, NivaSign } from "@/components/brand";

import { LanguageChoice, LANGUAGES } from "@/components/languages";
import { BloodHelp } from "@/features/blood-help";
import { CARE_TEXTS, type Service } from "@/features/care-texts";
import { DemoPatients, storeDemoPatient, storedDemoPatient } from "@/features/demo-patients";
import { MyCare } from "@/features/my-care";
import { MyDevices } from "@/features/my-devices";
import { TodaysMedicines } from "@/features/my-medicines";
import { MyMessages } from "@/features/my-messages";
import { InstallHint, NextVisit, useNewMessages, usePatientAppWorker } from "@/features/patient-app";
import { Assistant, type CallChoice, usePublicHospital, Verification } from "@/features/patient-chat";
import { TEXTS } from "@/features/patient-chat-texts";
import { Problem } from "@/features/patient-problem";
import { CallHero, PhoneStatus, ServiceAbout, ThingsToTry } from "@/features/service-stage";
import { SERVICE_TEXTS, type StageService } from "@/features/service-texts";
import { call, deviceApi, patientApi } from "@/lib/api/client";
import { ApiError } from "@/lib/api/errors";
import type { Language, PatientToken, WhatsAppChoice } from "@/lib/api/types";
import { rememberLanguage, useDeviceLanguage } from "@/lib/device-language";

const SERVICES: Service[] = ["talk", "messages", "my-care", "blood"];

type Place = Service | "home";

/**
 * The pages the patient went through in this tab, as the browser's history has them: going forward adds one, going
 * back (the Back link or the phone's own button, both a popstate) returns to an earlier one. So Back always names
 * the page it goes to.
 */
type Trail = { places: Place[]; popped: boolean };

function followed(trail: Trail, place: Place): Place[] {
  if (!trail.popped) {
    return [...trail.places, place];
  }
  const earlier = trail.places.slice(0, -1).lastIndexOf(place);
  return earlier >= 0 ? trail.places.slice(0, earlier + 1) : [place]; // back past what this tab has seen
}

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
  const place: Place = service ?? "home";
  const [trail, setTrail] = useState<Trail>({ places: [place], popped: false });
  if (trail.places.at(-1) !== place) {
    setTrail({ places: followed(trail, place), popped: false });
  }
  useEffect(() => {
    const popped = () => setTrail((current) => ({ ...current, popped: true }));
    window.addEventListener("popstate", popped);
    return () => window.removeEventListener("popstate", popped);
  }, []);
  const [access, setAccess] = useState<Access>({ kind: "checking" });
  const hospital = usePublicHospital(slug);
  const language = useDeviceLanguage() ?? hospital.data?.language ?? "ENGLISH";
  const texts = TEXTS[language];
  const labels = CARE_TEXTS[language];
  const client = useQueryClient();
  const [demoPatient, setDemoPatient] = useState<string>();
  const [switching, setSwitching] = useState<string>();
  const [demoFailed, setDemoFailed] = useState(false);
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
        const signedIn = response.status === 200 && data;
        setDemoPatient(signedIn ? storedDemoPatient(slug) : undefined);
        setAccess(signedIn ? { kind: "in", token: (data as PatientToken).token } : { kind: "out", expired: because === "expired" });
      } catch {
        setAccess({ kind: "offline" });
      }
    },
    [slug],
  );
  const restart = useCallback((because?: "expired") => void resume(because ?? "new"), [resume]);
  /** Signed out, or in with a number of their own: no demo patient. */
  const forgetDemoPatient = useCallback(() => {
    storeDemoPatient(slug, undefined);
    setDemoPatient(undefined);
    setDemoFailed(false);
  }, [slug]);
  const signedOut = useCallback(() => {
    forgetDemoPatient();
    setAccess({ kind: "out", expired: false });
  }, [forgetDemoPatient]);

  /** Only in a demo: signs in as a made-up patient, and whoever was signed in out. */
  async function become(id: string) {
    const before = access;
    setSwitching(id);
    setDemoFailed(false);
    setAccess({ kind: "checking" }); // nothing of the last patient stays on the page
    try {
      const { token } = await call<PatientToken>(deviceApi.POST("/api/v1/public/hospitals/{slug}/session/demo", { params: { path: { slug } }, body: { patient: id, language } }));
      client.removeQueries({ predicate: (query) => query.queryKey[0] !== "public-hospital" }); // nor in memory
      storeDemoPatient(slug, id);
      setDemoPatient(id);
      setAccess({ kind: "in", token });
    } catch {
      setDemoFailed(true);
      setAccess(before);
    } finally {
      setSwitching(undefined);
    }
  }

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
  const token = access.kind === "in" ? access.token : undefined;
  const nav = !hospital.error;
  const stageTexts = SERVICE_TEXTS[language];
  // Talk to Niva, My Care and Messages show the patient's phone between an explanation and examples to try
  const stage = isStage(service) && hospital.data ? service : undefined;
  const demoPatients = stage ? (hospital.data?.demoPatients ?? []) : [];
  const demo = demoPatients.length > 0;
  const hero = (choice: CallChoice) => service === "talk" && hospital.data && <CallHero hospital={hospital.data.name} language={language} choice={choice} />;
  const unreachable = hospital.error && !(hospital.error instanceof ApiError && hospital.error.status === 404);
  return (
    <div lang={LANGUAGES[language].tag} className={`aqua-wall ${nav ? "md:grid md:grid-cols-[16rem_minmax(0,1fr)]" : ""}`}>
      {nav && <Sidebar slug={slug} language={language} service={service} hospital={hospital.data?.name} token={token} />}
      <main className="flex h-dvh min-w-0 flex-col">
        <PhoneTop slug={slug} language={language} hospital={hospital.data?.name} languages={!service} />
        <div className="flex min-h-0 grow flex-col overflow-y-auto">
          {/* One element for every page, so the conversation in it lives on from one service to the next */}
          <div className={stage ? `${STAGE} ${demo ? DEMO_AREAS : AREAS}` : `mx-auto flex w-full grow flex-col md:mx-0 md:px-10 md:pb-8 ${service === "blood" ? OPEN : service ? "max-w-3xl" : "max-w-[74rem]"}`}>
            <header className={`flex w-full items-end justify-between gap-4 px-4 pt-4 pb-3 md:px-0 md:pt-10 md:pb-6 ${stage ? "[grid-area:head] lg:pt-0 lg:pb-0" : ""}`}>
              <div className="min-w-0">
                {service && <BackLink slug={slug} language={language} to={trail.places.at(-2)} />}
                <p className="eyebrow">{service ? name : labels.eyebrow}</p>
                <h1 ref={heading} tabIndex={-1} className="mt-1 text-3xl font-bold tracking-tight text-navy md:text-[2.75rem]">
                  {service ? labels.services[service].name : labels.homeTitle}
                </h1>
                {!service && hospital.data && <p className="mt-3 max-w-2xl text-ink-soft md:text-lg">{labels.homeLine(name)}</p>}
                {/* Blood Finder has its own notice, with the ambulance: one number to call, not two */}
                {service !== "blood" && <p className="mt-2 text-sm font-medium text-iodine">{texts.emergency}</p>}
              </div>
            </header>
            {demo && (
              <DemoPatients
                patients={demoPatients}
                language={language}
                calling={stage === "talk"}
                current={access.kind === "in" ? demoPatient : undefined}
                switching={switching}
                failed={demoFailed}
                onChoose={(id) => void become(id)}
                className="mx-4 [grid-area:demo] md:mx-0"
              />
            )}
            <div className={stage ? `${PHONE} ${stage === "talk" ? "h-[calc(100dvh-8.5rem)] min-h-[34rem]" : ""}` : service ? "flex min-h-0 grow flex-col overflow-hidden bg-white/75 md:glass md:rounded-card" : "flex min-h-0 grow flex-col"}>
              {stage && <PhoneStatus />}
              {hospital.isPending && (
                <p role="status" className="p-4 text-ink-soft">
                  {texts.loading}
                </p>
              )}
              {hospital.error && (
                <div className="p-4">
                  {unreachable ? (
                    <Problem action={{ label: labels.retry, onClick: () => void hospital.refetch(), busy: hospital.isFetching }}>{stageTexts.unreachable}</Problem>
                  ) : (
                    <Problem>{texts.unavailable}</Problem>
                  )}
                </div>
              )}
              {hospital.data && (
                <>
                  {!service && <Services slug={slug} language={language} token={token} />}
                  {service === "blood" && (
                    <div className="grow px-4 pt-1 pb-8 md:px-0">
                      <BloodHelp slug={slug} language={language} token={token} />
                    </div>
                  )}
                  {access.kind === "in" ? (
                    <Verified key={access.token} slug={slug} token={access.token} language={language} voice={voice} service={service} hero={hero} onRestart={restart} onSignedOut={signedOut} />
                  ) : (
                    service &&
                    service !== "blood" && (
                      <>
                        {hero(access.kind === "out" ? { kind: "first", before: "phone", target: "phone" } : { kind: "none" })}
                        <div className="grid min-h-0 gap-5 overflow-y-auto p-4 md:p-6">
                          {access.kind === "checking" && (
                            <p role="status" className="text-ink-soft">
                              {texts.resuming}
                            </p>
                          )}
                          {access.kind === "offline" && <Problem action={{ label: labels.retry, onClick: () => void resume("start") }}>{stageTexts.chatOffline}</Problem>}
                          {access.kind === "out" && (
                            <>
                              {access.expired && <Problem>{texts.expired}</Problem>}
                              <Verification
                                slug={slug}
                                language={language}
                                texts={texts}
                                countryCodes={hospital.data.countryCodes}
                                start={labels.start}
                                offerRemember
                                onVerified={(token) => {
                                  forgetDemoPatient();
                                  setAccess({ kind: "in", token });
                                }}
                              />
                            </>
                          )}
                        </div>
                      </>
                    )
                  )}
                </>
              )}
            </div>
            {stage && <ServiceAbout service={stage} language={language} className="px-4 [grid-area:about] md:px-0" />}
            {stage && <ThingsToTry service={stage} language={language} className="mx-4 [grid-area:try] md:mx-0" />}
          </div>
        </div>
        {nav && <BottomNav slug={slug} language={language} service={service} />}
      </main>
    </div>
  );
}

const isStage = (service?: Service): service is StageService => service === "talk" || service === "my-care" || service === "messages";

/**
 * Talk to Niva, My Care and Messages: on a phone the page itself comes first, then what it is for and examples to
 * try. On a wide screen the page stands in a drawn phone in the middle, with the explanation on its left and the
 * examples on its right.
 */
const STAGE =
  "grid w-full max-w-3xl content-start gap-6 pb-8 md:px-10 md:pt-0 lg:max-w-none lg:grid-cols-[minmax(0,1fr)_23rem_minmax(0,20rem)] lg:gap-x-8 lg:gap-y-4 lg:pt-10 xl:grid-cols-[minmax(0,1fr)_24rem_minmax(0,22rem)]";
/** Blood Finder: its cards stand on the wall, without the box around the page (the `div` below) that a service has. */
const OPEN = "max-w-5xl [&>div]:overflow-visible [&>div]:border-0 [&>div]:bg-none [&>div]:bg-transparent [&>div]:shadow-none";
const AREAS = "[grid-template-areas:'head'_'ui'_'about'_'try'] lg:grid-rows-[auto_1fr] lg:[grid-template-areas:'head_ui_try'_'about_ui_try']";
/** With the demo patients: above the page on a phone, under the explanation on a wide screen. */
const DEMO_AREAS =
  "[grid-template-areas:'head'_'demo'_'ui'_'about'_'try'] lg:grid-rows-[auto_auto_1fr] lg:[grid-template-areas:'head_ui_try'_'about_ui_try'_'demo_ui_try']";
/**
 * The page itself: plain on a phone, which is a phone already; in a drawn phone on a wide screen. Where the call card,
 * the chat and the call don't fit, all of it scrolls, so the chat keeps its room.
 */
const PHONE =
  "flex min-h-0 flex-col overflow-y-auto overscroll-contain bg-white/75 [grid-area:ui] [&_[role=log]]:min-h-40 md:glass md:rounded-card lg:sticky lg:top-6 lg:h-[min(52rem,calc(100dvh-4rem))] lg:rounded-[2.75rem] lg:border-[10px] lg:border-[#dff8ff] lg:[background:var(--color-aqua)] lg:shadow-featured";

/**
 * Back to the page before in this tab, through the browser's history so that it doesn't go round in circles.
 * Opened directly, from a link or the home screen, it goes to the start page.
 */
function BackLink({ slug, language, to }: { slug: string; language: Language; to?: Place }) {
  const router = useRouter();
  const labels = CARE_TEXTS[language];
  return (
    <Link
      href={to && to !== "home" ? `/care/${slug}/${to}` : `/care/${slug}`}
      aria-label={labels.backTo(to && to !== "home" ? labels.services[to].name : labels.nav.home)}
      onClick={(event) => {
        if (to && !event.metaKey && !event.ctrlKey && !event.shiftKey) {
          event.preventDefault();
          router.back();
        }
      }}
      className="-ms-1 mb-1 inline-flex min-h-12 min-w-12 items-center gap-1 px-1 font-medium text-accent underline underline-offset-4"
    >
      <svg aria-hidden="true" viewBox="0 0 24 24" className="size-5 fill-none stroke-current stroke-2">
        <path d="M15 5l-7 7 7 7" />
      </svg>
      {labels.back}
    </Link>
  );
}

type Tab = { href: string; label: string; current: boolean; icon: string };

const ICONS = {
  home: "M4 11l8-7 8 7v9h-5v-6H9v6H4z",
  talk: "M4 5h16v11H9l-5 4z",
  messages: "M4 5h12v8H8l-4 3zM20 9v9l-3-2.5h-6",
  "my-care": "M12 12a4 4 0 100-8 4 4 0 000 8zm-8 9c0-4 4-6 8-6s8 2 8 6",
  blood: "M12 3c3 4.2 6 7.6 6 11a6 6 0 01-12 0c0-3.4 3-6.8 6-11z",
};

function Icon({ path, className = "size-6" }: { path: string; className?: string }) {
  return (
    <svg aria-hidden="true" viewBox="0 0 24 24" className={`shrink-0 fill-none stroke-current stroke-2 ${className}`}>
      <path d={path} strokeLinejoin="round" strokeLinecap="round" />
    </svg>
  );
}

/**
 * On a phone: the Niva sign with the hospital's name at the top, and on the start page the language switch. The
 * services choose their language in their own first step. The sidebar has both on a desktop.
 */
function PhoneTop({ slug, language, hospital, languages }: { slug: string; language: Language; hospital?: string; languages: boolean }) {
  return (
    <div className="flex shrink-0 items-center justify-between gap-3 border-b border-white/80 bg-[#e6faff] px-4 py-2 md:hidden">
      <Link href={`/care/${slug}`} className="flex min-h-11 min-w-0 items-center gap-2.5">
        <NivaMark />
        <span className="min-w-0 leading-tight">
          <span className="block font-display text-xl font-bold text-navy">niva</span>
          {hospital && <span className="block truncate text-xs text-ink-soft">{hospital}</span>}
        </span>
      </Link>
      {languages && <LanguageChoice label={TEXTS[language].language} value={language} onChange={rememberLanguage} order={SIDEBAR_LANGUAGES} short />}
    </div>
  );
}

const SIDEBAR_LANGUAGES: readonly Language[] = ["KANNADA", "HINDI", "ENGLISH"];

/**
 * On a desktop: every service in a column on the left, where you are marked, and the language at the bottom.
 * Messages opens to show the channels the hospital can write on, with their state.
 */
function Sidebar({ slug, language, service, hospital, token }: { slug: string; language: Language; service?: Service; hospital?: string; token?: string }) {
  const labels = CARE_TEXTS[language];
  const [open, setOpen] = useState(service === "messages");
  if (service === "messages" && !open) {
    setOpen(true);
  }
  const item = (current: boolean) =>
    `flex min-h-12 grow items-center gap-3 rounded-xl px-3 font-medium transition-colors ${current ? "here" : "border border-transparent text-ink hover:bg-white/50"}`;
  const link = (place: Place, label: string) => (
    <Link href={place === "home" ? `/care/${slug}` : `/care/${slug}/${place}`} aria-current={(place === "home" ? !service : service === place) ? "page" : undefined} className={item(place === "home" ? !service : service === place)}>
      <Icon path={ICONS[place]} className="size-5 text-accent" />
      {label}
    </Link>
  );
  return (
    <aside className="sticky top-0 hidden h-dvh flex-col gap-6 px-4 py-5 side-wall md:flex">
      <div className="px-2">
        <NivaSign href={`/care/${slug}`} />
        {hospital && <p className="mt-1 text-sm text-ink-soft">{hospital}</p>}
      </div>
      <nav aria-label={labels.nav.label} className="grid gap-1">
        <p className="eyebrow px-3 pb-1">{labels.eyebrow}</p>
        <ul className="grid gap-1">
          <li>{link("home", labels.nav.home)}</li>
          <li>{link("talk", labels.services.talk.name)}</li>
          <li>
            <div className="flex items-center gap-1">
              {link("messages", labels.services.messages.name)}
              <button
                type="button"
                aria-expanded={open}
                aria-controls="sidebar-channels"
                aria-label={labels.channels.show}
                onClick={() => setOpen(!open)}
                className="grid size-12 shrink-0 place-items-center rounded-xl text-ink-soft hover:bg-white/50"
              >
                <svg aria-hidden="true" viewBox="0 0 24 24" className={`size-5 fill-none stroke-current stroke-2 transition-transform ${open ? "rotate-180" : ""}`}>
                  <path d="M6 9l6 6 6-6" />
                </svg>
              </button>
            </div>
            <ul id="sidebar-channels" hidden={!open} className="mt-1 ms-5 grid gap-1 border-s-2 border-white/80 ps-2">
              <li>
                <Channel href={`/care/${slug}/messages#whatsapp`} name={labels.channels.whatsApp} icon="M5 19l1.2-3.6A7.5 7.5 0 1112 19.5a7.4 7.4 0 01-3.4-.8z">
                  {token ? <WhatsAppState key={token} token={token} language={language} /> : labels.channels.signIn}
                </Channel>
              </li>
              <li>
                <Channel href={`/care/${slug}/messages#telegram`} name={labels.channels.telegram} icon="M21 4L3 11l6 2 2 6 3-4 5 4z">
                  {labels.channels.telegramStatus}
                </Channel>
              </li>
            </ul>
          </li>
          <li>{link("my-care", labels.services["my-care"].name)}</li>
          <li>{link("blood", labels.services.blood.name)}</li>
        </ul>
      </nav>
      <div className="mt-auto px-1">
        <LanguageChoice label={TEXTS[language].language} value={language} onChange={rememberLanguage} order={SIDEBAR_LANGUAGES} short />
      </div>
    </aside>
  );
}

function Channel({ href, name, icon, children }: { href: string; name: string; icon: string; children: ReactNode }) {
  return (
    <Link href={href} className="flex min-h-12 items-center gap-3 rounded-xl px-3 py-1.5 hover:bg-white/50">
      <Icon path={icon} className="size-5 text-accent" />
      <span className="leading-tight">
        <span className="block font-medium text-ink">{name}</span>
        <span className="block text-xs text-ink-soft">{children}</span>
      </span>
    </Link>
  );
}

/** Whether the patient gets the hospital's messages on WhatsApp: their own choice, read with the same question as the Messages page. */
function WhatsAppState({ token, language }: { token: string; language: Language }) {
  const labels = CARE_TEXTS[language].channels;
  const [api] = useState(() => patientApi(token));
  const choice = useQuery({ queryKey: ["my-whatsapp"], queryFn: () => call<WhatsAppChoice>(api.GET("/api/v1/my-care/whatsapp")), staleTime: 0, gcTime: 0 });
  if (!choice.data) {
    return "…";
  }
  return !choice.data.offered ? labels.notOffered : choice.data.optedIn ? labels.on : labels.off;
}

/** On a phone: always at the bottom, within reach of a thumb: the start page, the chat and My Care. */
function BottomNav({ slug, language, service }: { slug: string; language: Language; service?: Service }) {
  const labels = CARE_TEXTS[language].nav;
  const tabs: Tab[] = [
    { href: `/care/${slug}`, label: labels.home, current: !service, icon: ICONS.home },
    { href: `/care/${slug}/talk`, label: labels.chat, current: service === "talk", icon: ICONS.talk },
    { href: `/care/${slug}/my-care`, label: labels.myCare, current: service === "my-care", icon: ICONS["my-care"] },
  ];
  return (
    <nav aria-label={labels.label} className="mt-auto shrink-0 border-t border-white/80 bg-white/85 pb-[env(safe-area-inset-bottom)] backdrop-blur md:hidden">
      <ul className="grid grid-cols-3">
        {tabs.map((tab) => (
          <li key={tab.href}>
            <Link
              href={tab.href}
              aria-current={tab.current ? "page" : undefined}
              className={`flex min-h-16 flex-col items-center justify-center gap-1 px-1 text-sm font-medium outline-offset-[-3px] ${tab.current ? "text-accent" : "text-ink-soft hover:text-accent"}`}
            >
              <svg aria-hidden="true" viewBox="0 0 24 24" className={`size-6 stroke-current stroke-2 ${tab.current ? "fill-accent-tint" : "fill-none"}`}>
                <path d={tab.icon} strokeLinejoin="round" />
              </svg>
              <span className={tab.current ? "underline decoration-2 underline-offset-4" : undefined}>{tab.label}</span>
            </Link>
          </li>
        ))}
      </ul>
    </nav>
  );
}

function Services({ slug, language, token }: { slug: string; language: Language; token?: string }) {
  const labels = CARE_TEXTS[language];
  return (
    <div className="grid content-start gap-6 overflow-y-auto px-4 pt-2 pb-6 md:px-0">
      {token && <NextVisit key={token} token={token} slug={slug} language={language} />}
      {token && <TodaysMedicines key={token} token={token} language={language} />}
      <nav aria-label={labels.title}>
        <ul className="grid gap-4 md:grid-cols-2">
          {SERVICES.map((service) => {
            const featured = service === "talk";
            return (
              <li key={service}>
                <Link
                  href={`/care/${slug}/${service}`}
                  className={`group flex h-full min-h-44 flex-col gap-2 rounded-card p-6 transition hover:-translate-y-0.5 motion-reduce:hover:translate-y-0 ${featured ? "featured" : "glass hover:border-accent/40"}`}
                >
                  <span className={`mb-2 grid size-12 place-items-center rounded-full ${featured ? "bg-white/15 text-white" : "bg-accent-tint text-accent"}`}>
                    <Icon path={ICONS[service]} />
                  </span>
                  <span className={`block text-xl font-semibold ${featured ? "text-white" : "text-navy"}`}>
                    {labels.services[service].name}
                    {service === "messages" && token && <NewMessages key={token} token={token} slug={slug} language={language} />}
                  </span>
                  <span className={featured ? "text-white/90" : "text-ink-soft"}>{labels.services[service].hint}</span>
                  <span aria-hidden="true" className={`mt-auto inline-flex items-center gap-1.5 pt-2 font-semibold ${featured ? "text-white" : "text-accent"}`}>
                    {labels.open}
                    <svg viewBox="0 0 24 24" className="size-4 fill-none stroke-current stroke-2 transition-transform group-hover:translate-x-0.5 motion-reduce:transition-none">
                      <path d="M5 12h14M13 6l6 6-6 6" strokeLinecap="round" strokeLinejoin="round" />
                    </svg>
                  </span>
                </Link>
              </li>
            );
          })}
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

type VerifiedProps = { slug: string; token: string; language: Language; voice: boolean; service?: Service; hero: (choice: CallChoice) => ReactNode; onRestart: (because?: "expired") => void; onSignedOut: () => void };

/** The services that need a confirmed phone number. The conversation and a half-finished booking wait while hidden. */
function Verified({ slug, token, language, voice, service, hero, onRestart, onSignedOut }: VerifiedProps) {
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
            <Link href={`/care/${slug}/my-care`} className="flex min-h-12 items-center justify-self-start rounded-lg bg-accent px-4 font-medium text-white hover:bg-accent-deep">
              {labels.services["my-care"].name}
            </Link>
            <button type="button" onClick={() => setDeclined(false)} className="min-h-12 justify-self-start font-medium text-accent underline underline-offset-4">
              {labels.askAgain}
            </button>
          </div>
        ) : (
          <Assistant api={api} language={spoken} texts={TEXTS[spoken]} voice={voice} visible={service === "talk"} hero={hero} onRestart={onRestart} onDeclined={() => setDeclined(true)} />
        )}
      </div>
      <div className={service === "my-care" ? "grow overflow-y-auto p-4 md:p-6" : "hidden"}>
        <MyCare api={api} language={language} visible={service === "my-care"} onExpired={expired} profile={{ slug, onSignedOut }} />
        {service === "my-care" && <MyDevices slug={slug} api={api} language={language} onSignedOut={onSignedOut} />}
      </div>
      {service === "messages" && (
        <div className="grow overflow-y-auto p-4 md:p-6">
          <MyMessages api={api} language={language} onExpired={expired} />
          <MessagesRead token={token} slug={slug} />
        </div>
      )}
    </>
  );
}
