"use client";

import { useQuery } from "@tanstack/react-query";
import Link from "next/link";
import { useEffect, useRef, useState, useSyncExternalStore } from "react";

import { LANGUAGES } from "@/components/languages";
import { Button } from "@/components/ui";
import { CARE_TEXTS } from "@/features/care-texts";
import { call, patientApi } from "@/lib/api/client";
import type { Language, MyAppointment, MyCareOverview, MyMessages } from "@/lib/api/types";
import { addDays, dayOf } from "@/lib/time";

type Api = ReturnType<typeof patientApi>;

/** Lets the patient pages open without a network once they have been opened. Only in a production build. */
export function usePatientAppWorker() {
  useEffect(() => {
    if (process.env.NODE_ENV === "production" && "serviceWorker" in navigator) {
      navigator.serviceWorker.register("/care-sw.js", { scope: "/care/" }).catch(() => undefined);
    }
  }, []);
}

type InstallEvent = Event & { prompt: () => Promise<void> };

const standaloneQuery = "(display-mode: standalone)";

function subscribeStandalone(changed: () => void) {
  const query = window.matchMedia(standaloneQuery);
  query.addEventListener("change", changed);
  return () => query.removeEventListener("change", changed);
}

/** Opened from the home screen, as an installed app. */
export function useInstalled() {
  return useSyncExternalStore(
    subscribeStandalone,
    () => window.matchMedia(standaloneQuery).matches || (navigator as Navigator & { standalone?: boolean }).standalone === true,
    () => false,
  );
}

const iphone = () => /iPhone|iPad|iPod/.test(navigator.userAgent);
const unchanging = () => () => undefined;

/** Android offers to install the app; on an iPhone, the patient is told how. Nothing once installed. */
export function InstallHint({ language }: { language: Language }) {
  const texts = CARE_TEXTS[language].app;
  const installed = useInstalled();
  const [offer, setOffer] = useState<InstallEvent>();
  const apple = useSyncExternalStore(unchanging, iphone, () => false);
  useEffect(() => {
    const offered = (event: Event) => {
      event.preventDefault(); // shown as a button of our own instead
      setOffer(event as InstallEvent);
    };
    window.addEventListener("beforeinstallprompt", offered);
    return () => window.removeEventListener("beforeinstallprompt", offered);
  }, []);
  if (installed || (!offer && !apple)) {
    return null;
  }
  return (
    <section aria-label={texts.install} className="grid gap-2 rounded-md border border-rule p-4">
      <p>{texts.installHint}</p>
      {offer ? (
        <Button
          look="primary"
          className="min-h-12 justify-self-start"
          onClick={() => {
            void offer.prompt();
            setOffer(undefined);
          }}
        >
          {texts.install}
        </Button>
      ) : (
        <>
          <p>{texts.iphoneHint}</p>
          <p className="text-sm text-ink-soft">{texts.iphoneSignIn}</p>
        </>
      )}
    </section>
  );
}

/** The next visit today or tomorrow, with today's token as it moves. Tells the phone when it is the patient's turn. */
export function NextVisit({ token, slug, language }: { token: string; slug: string; language: Language }) {
  const texts = CARE_TEXTS[language].app;
  const [api] = useState<Api>(() => patientApi(token));
  const overview = useQuery({
    queryKey: ["next-visit", token], // apart from My Care, which stays hidden on this page
    queryFn: () => call<MyCareOverview>(api.GET("/api/v1/my-care/appointments")),
    refetchInterval: 20_000,
    refetchIntervalInBackground: true, // so that the phone can tell when it is the patient's turn
    staleTime: 0,
    gcTime: 0,
  });
  const zone = overview.data?.timeZone;
  const today = zone ? dayOf(overview.dataUpdatedAt, zone) : undefined; // when the visits were loaded
  const next = overview.data?.upcoming.find((appointment) => {
    const day = zone ? dayOf(appointment.startAt, zone) : undefined;
    return appointment.status === "BOOKED" && today !== undefined && (day === today || day === addDays(today, 1));
  });
  useTurnNotice(next, texts.yourTurn);
  if (!next || !zone || !today) {
    return null;
  }
  const isToday = dayOf(next.startAt, zone) === today;
  const time = new Intl.DateTimeFormat(LANGUAGES[language].tag, { timeZone: zone, hour: "2-digit", minute: "2-digit", hourCycle: "h23" }).format(new Date(next.startAt));
  const called = next.token?.status === "CALLED";
  return (
    <section aria-labelledby="next-visit" className={`grid gap-2 rounded-md p-4 ${called ? "bg-linen" : "border border-gentian"}`}>
      <h2 id="next-visit" className="text-lg">
        {isToday ? texts.today : texts.tomorrow}, {time}
      </h2>
      <p>
        {next.doctorName}
        {overview.data && overview.data.family.length > 0 && next.patientName && ` · ${next.patientName}`}
      </p>
      {next.token && (
        <p role="status" className={called ? "text-lg font-semibold text-linen-deep" : ""}>
          {texts.token} {next.token.number}. {called ? texts.yourTurn : next.token.ahead === 0 ? texts.next : `${texts.ahead} ${next.token.ahead}`}
        </p>
      )}
      <TurnNoticeChoice language={language} />
      <Link href={`/care/${slug}/my-care`} className="min-h-10 content-center justify-self-start font-medium text-gentian underline underline-offset-4">
        {texts.open}
      </Link>
    </section>
  );
}

/** Shows a notification when the token is called while the app isn't on screen. The text names no one. */
function useTurnNotice(next: MyAppointment | undefined, text: string) {
  const before = useRef<string | undefined>(undefined);
  const status = next?.token?.status;
  useEffect(() => {
    const was = before.current;
    before.current = status;
    if (status !== "CALLED" || was === undefined || was === "CALLED" || !document.hidden) {
      return;
    }
    if ("Notification" in window && Notification.permission === "granted" && "serviceWorker" in navigator) {
      void navigator.serviceWorker.ready.then((registration) => registration.showNotification(text, { tag: `turn-${next?.id}` }));
    }
  }, [status, text, next?.id]);
}

function TurnNoticeChoice({ language }: { language: Language }) {
  const texts = CARE_TEXTS[language].app;
  // Shown only in the browser, after the visits have loaded.
  const [permission, setPermission] = useState<NotificationPermission | "unsupported">(() =>
    "Notification" in window && "serviceWorker" in navigator ? Notification.permission : "unsupported",
  );
  if (permission === "granted") {
    return <p className="text-sm text-ink-soft">{texts.notifyOn}</p>;
  }
  if (permission !== "default") {
    return null;
  }
  return (
    <Button className="min-h-12 justify-self-start" onClick={() => void Notification.requestPermission().then(setPermission)}>
      {texts.notify}
    </Button>
  );
}

const seenKey = (slug: string) => `niva.messages-seen.${slug}`;

/** Messages from the hospital the patient hasn't opened on this phone. Only the time of the last look is stored. */
export function useNewMessages(token: string | undefined, slug: string, reading: boolean) {
  const [api] = useState<Api | undefined>(() => (token ? patientApi(token) : undefined));
  // Used only in the browser, once the phone is confirmed.
  const [seen] = useState(() => localStorage.getItem(seenKey(slug)) ?? "");
  const messages = useQuery({
    queryKey: ["my-messages-count", token],
    queryFn: () => call<MyMessages>(api!.GET("/api/v1/my-care/messages")),
    enabled: api !== undefined,
    refetchInterval: 60_000,
  });
  useEffect(() => {
    if (reading && messages.data) {
      localStorage.setItem(seenKey(slug), new Date().toISOString());
    }
  }, [reading, messages.data, slug]);
  if (!messages.data) {
    return 0;
  }
  return messages.data.appointments.flatMap((appointment) => appointment.messages).filter((message) => message.at > seen).length;
}
