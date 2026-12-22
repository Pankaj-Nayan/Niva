"use client";

import { useQuery } from "@tanstack/react-query";
import { useEffect } from "react";

import { CARE_TEXTS } from "@/features/care-texts";
import { formatMoment } from "@/features/my-care";
import { MY_CARE_TEXTS } from "@/features/my-care-texts";
import { TEXTS } from "@/features/patient-chat-texts";
import { explain, Problem } from "@/features/patient-problem";
import { call, type patientApi } from "@/lib/api/client";
import { ApiError } from "@/lib/api/errors";
import type { Language, MyMessages as Messages } from "@/lib/api/types";

type Props = { api: ReturnType<typeof patientApi>; language: Language; onExpired: () => void };

/** What the hospital sent by SMS or e-mail. A message that never arrived is told apart from one that did. */
export function MyMessages({ api, language, onExpired }: Props) {
  const texts = CARE_TEXTS[language].messages;
  const found = useQuery({ queryKey: ["my-messages"], queryFn: () => call<Messages>(api.GET("/api/v1/my-care/messages")), refetchInterval: 20_000, staleTime: 0, gcTime: 0 });
  const ended = found.error instanceof ApiError && (found.error.status === 401 || found.error.status === 409);
  useEffect(() => {
    if (ended) {
      onExpired();
    }
  }, [ended, onExpired]);

  if (!found.data) {
    return found.error ? <Problem>{explain(found.error, TEXTS[language], TEXTS[language].failed)}</Problem> : <p role="status">{TEXTS[language].loading}</p>;
  }
  const { timeZone, appointments } = found.data;
  if (appointments.length === 0) {
    return <p>{texts.none}</p>;
  }
  return (
    <ul className="grid gap-6">
      {appointments.map((about) => (
        <li key={about.id} className="grid gap-2">
          <h2>{about.doctorName}</h2>
          <p>
            {texts.now} {formatMoment(about.startAt, timeZone, language)}, {MY_CARE_TEXTS[language].status[about.status]}
          </p>
          <ul className="divide-y divide-rule border-y border-rule">
            {about.messages.map((message, index) => (
              <li key={index} className="flex flex-wrap justify-between gap-x-4 py-2">
                <span className="font-medium">{texts.kind[message.kind]}</span>
                <span className={message.outcome === "NOT_SENT" ? "text-iodine" : "text-ink-soft"}>
                  {texts.outcome[message.outcome]} {texts.channel[message.channel]}, {formatMoment(message.at, timeZone, language)}
                </span>
              </li>
            ))}
          </ul>
        </li>
      ))}
    </ul>
  );
}
