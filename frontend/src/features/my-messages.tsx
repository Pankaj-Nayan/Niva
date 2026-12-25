"use client";

import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { useEffect } from "react";

import { Button } from "@/components/ui";
import { CARE_TEXTS } from "@/features/care-texts";
import { formatMoment } from "@/features/my-care";
import { MY_CARE_TEXTS } from "@/features/my-care-texts";
import { TEXTS } from "@/features/patient-chat-texts";
import { explain, Problem } from "@/features/patient-problem";
import { call, type patientApi } from "@/lib/api/client";
import { ApiError } from "@/lib/api/errors";
import type {
  Language,
  MyMessages as Messages,
  WhatsAppChoice,
} from "@/lib/api/types";

type Props = {
  api: ReturnType<typeof patientApi>;
  language: Language;
  onExpired: () => void;
};

/** What the hospital sent by SMS, e-mail or WhatsApp. A message that never arrived is told apart from one that did. */
export function MyMessages({ api, language, onExpired }: Props) {
  const texts = CARE_TEXTS[language].messages;
  const found = useQuery({
    queryKey: ["my-messages"],
    queryFn: () => call<Messages>(api.GET("/api/v1/my-care/messages")),
    refetchInterval: 20_000,
    staleTime: 0,
    gcTime: 0,
  });
  const ended =
    found.error instanceof ApiError &&
    (found.error.status === 401 || found.error.status === 409);
  useEffect(() => {
    if (ended) {
      onExpired();
    }
  }, [ended, onExpired]);

  if (!found.data) {
    return found.error ? (
      <Problem>
        {explain(found.error, TEXTS[language], TEXTS[language].failed)}
      </Problem>
    ) : (
      <p role="status">{TEXTS[language].loading}</p>
    );
  }
  const { timeZone, appointments } = found.data;
  return (
    <div className="grid gap-6">
      <WhatsApp api={api} language={language} />
      <Telegram language={language} />
      {appointments.length === 0 && <p>{texts.none}</p>}
      <ul className="grid gap-6">
        {appointments.map((about) => (
          <li key={about.id} className="grid gap-2">
            <h2>{about.doctorName}</h2>
            <p>
              {texts.now} {formatMoment(about.startAt, timeZone, language)},{" "}
              {MY_CARE_TEXTS[language].status[about.status]}
            </p>
            <ul className="divide-y divide-rule border-y border-rule">
              {about.messages.map((message, index) => (
                <li
                  key={index}
                  className="flex flex-wrap justify-between gap-x-4 py-2"
                >
                  <span className="font-medium">
                    {texts.kind[message.kind]}
                  </span>
                  <span
                    className={
                      message.outcome === "NOT_SENT"
                        ? "text-iodine"
                        : "text-ink-soft"
                    }
                  >
                    {texts.outcome[message.outcome]}{" "}
                    {texts.channel[message.channel]},{" "}
                    {formatMoment(message.at, timeZone, language)}
                  </span>
                </li>
              ))}
            </ul>
          </li>
        ))}
      </ul>
    </div>
  );
}

/** The patient's own choice, shown only where the hospital sends on WhatsApp. */
function WhatsApp({ api, language }: Pick<Props, "api" | "language">) {
  const texts = CARE_TEXTS[language].whatsApp;
  const client = useQueryClient();
  const choice = useQuery({
    queryKey: ["my-whatsapp"],
    queryFn: () => call<WhatsAppChoice>(api.GET("/api/v1/my-care/whatsapp")),
    staleTime: 0,
    gcTime: 0,
  });
  const choose = useMutation({
    mutationFn: (optIn: boolean) =>
      call<WhatsAppChoice>(
        api.PUT("/api/v1/my-care/whatsapp", { body: { optIn } }),
      ),
    onSuccess: (data) => client.setQueryData(["my-whatsapp"], data),
  });
  if (!choice.data) {
    return null;
  }
  if (!choice.data.offered) {
    return (
      <p id="whatsapp" className="scroll-mt-4 text-ink-soft">
        {CARE_TEXTS[language].channels.whatsAppNotOffered}
      </p>
    );
  }
  return (
    <section
      id="whatsapp"
      aria-labelledby="my-whatsapp"
      className="grid scroll-mt-4 gap-2 rounded-xl border border-rule bg-sheet/80 p-4"
    >
      <h2 id="my-whatsapp" className="text-lg">
        {texts.title}
      </h2>
      {choice.data.optedIn ? (
        <p role="status">{texts.on}</p>
      ) : (
        <p>{texts.explain}</p>
      )}
      <Button
        look={choice.data.optedIn ? "quiet" : "primary"}
        busy={choose.isPending}
        className="min-h-12 justify-self-start"
        onClick={() => choose.mutate(!choice.data.optedIn)}
      >
        {choice.data.optedIn ? texts.stop : texts.start}
      </Button>
      {choose.isError && <p role="alert">{texts.failed}</p>}
    </section>
  );
}

/** Where the sidebar's Telegram item leads: what the patient can do about Telegram today. */
function Telegram({ language }: { language: Language }) {
  const texts = CARE_TEXTS[language].channels;
  return (
    <section
      id="telegram"
      aria-labelledby="my-telegram"
      className="grid scroll-mt-4 gap-1 rounded-xl border border-rule bg-sheet/80 p-4"
    >
      <h2 id="my-telegram" className="text-lg">
        {texts.telegram}
      </h2>
      <p className="text-ink-soft">{texts.telegramExplain}</p>
    </section>
  );
}
