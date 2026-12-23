"use client";

import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import Link from "next/link";
import { useEffect, useState } from "react";

import { LANGUAGES } from "@/components/languages";
import { Button, Empty, ErrorNote, Loading, Tag } from "@/components/ui";
import { SessionTag } from "@/features/chat";
import { api, call } from "@/lib/api/client";
import { API_URL } from "@/lib/api/config";
import type { ChatMessage, ChatSession, Urgency } from "@/lib/api/types";
import { accessToken } from "@/lib/auth/session";
import { useSession } from "@/lib/auth/use-session";
import { useHospital } from "@/lib/queries";
import { readEvents } from "@/lib/server-events";
import { formatMoment } from "@/lib/time";

type Details = { session: ChatSession; messages: ChatMessage[]; urgencySummary: string | null };

const URGENCY: Record<Exclude<Urgency, "NONE">, { label: string; tone: "attention" | "active" }> = {
  HIGH: { label: "Possible emergency", tone: "attention" },
  MEDIUM: { label: "Soon", tone: "active" },
};

export function UrgencyTag({ urgency }: { urgency: Urgency }) {
  return urgency === "NONE" ? null : <Tag tone={URGENCY[urgency].tone}>{URGENCY[urgency].label}</Tag>;
}

/** Open urgent conversations, the most urgent first. */
export function useUrgent() {
  return useQuery({
    queryKey: ["urgent"],
    queryFn: () => call<ChatSession[]>(api.GET("/api/v1/receptionist/urgent")),
    refetchInterval: 60_000, // in case the stream is cut off by something between here and the backend
  });
}

const wait = (ms: number, signal: AbortSignal) =>
  new Promise<void>((resolve) => {
    const timer = setTimeout(resolve, ms);
    signal.addEventListener("abort", () => {
      clearTimeout(timer);
      resolve();
    });
  });

/**
 * Listens while a page of the workspace is open. An event only names a conversation, so the lists are loaded
 * again. The backend ends the stream when the access token expires; it is opened again with a fresh one.
 */
function useUrgentStream() {
  const client = useQueryClient();
  useEffect(() => {
    const stop = new AbortController();
    void (async () => {
      let failures = 0;
      while (!stop.signal.aborted) {
        try {
          const token = await accessToken();
          if (token === undefined) return;
          const response = await fetch(`${API_URL}/api/v1/receptionist/urgent/stream`, {
            headers: { Authorization: `Bearer ${token}`, Accept: "text/event-stream" },
            signal: stop.signal,
          });
          if (response.status === 403) return;
          if (response.ok) {
            failures = 0;
            // "ready" too: whatever happened while the stream was closed is loaded then.
            await readEvents(response, () => {
              void client.invalidateQueries({ queryKey: ["urgent"] });
              void client.invalidateQueries({ queryKey: ["chats"] });
            });
          }
        } catch {
          // Offline, or the page was left. Tried again below unless it was left.
        }
        failures += 1;
        await wait(Math.min(30_000, 1_000 * 2 ** Math.min(failures, 5)), stop.signal);
      }
    })();
    return () => stop.abort();
  }, [client]);
}

/** On every page of staff who take over urgent conversations. */
export function UrgentAlerts({ onUrgentPage }: { onUrgentPage: boolean }) {
  useUrgentStream();
  const waiting = (useUrgent().data ?? []).filter((session) => session.takenOverBy === null && session.status !== "ENDED");
  const high = waiting.filter((session) => session.urgency === "HIGH").length;
  if (waiting.length === 0 || onUrgentPage) {
    return <div role="status" className="sr-only" />;
  }
  return (
    <div role={high > 0 ? "alert" : "status"} className={`mb-4 flex flex-wrap items-center justify-between gap-3 rounded-sm px-4 py-3 ${high > 0 ? "bg-iodine text-white" : "bg-gentian-tint text-gentian"}`}>
      <p className="font-medium">
        {high > 0
          ? `${high === 1 ? "A conversation" : `${high} conversations`} may be an emergency. Nobody has taken ${high === 1 ? "it" : "them"} over yet.`
          : `${waiting.length === 1 ? "A conversation needs" : `${waiting.length} conversations need`} a look soon.`}
      </p>
      <Link href="/urgent" className="min-h-10 content-center font-semibold underline underline-offset-4 outline-current">
        Open urgent conversations
      </Link>
    </div>
  );
}

export function UrgentConversations() {
  const urgent = useUrgent();
  const zone = useHospital().data?.timeZone;
  const [selected, setSelected] = useState<string>();
  const shown = selected ?? urgent.data?.[0]?.id;
  return (
    <div className="grid gap-6 lg:grid-cols-[22rem_minmax(0,1fr)]">
      <nav aria-label="Urgent conversations">
        <ErrorNote error={urgent.error} retry={() => void urgent.refetch()} />
        {urgent.isPending && <Loading what="urgent conversations" />}
        {urgent.data?.length === 0 && <Empty>No urgent conversations. New ones appear here at once.</Empty>}
        <ul className="divide-y divide-rule border-y border-rule bg-sheet empty:hidden">
          {zone &&
            urgent.data?.map((session) => (
              <li key={session.id}>
                <button type="button" aria-current={session.id === shown || undefined} onClick={() => setSelected(session.id)} className="block w-full px-3 py-2 text-left outline-offset-[-3px] hover:bg-gentian-tint aria-[current]:bg-gentian-tint">
                  <span className="flex flex-wrap items-center justify-between gap-2">
                    <UrgencyTag urgency={session.urgency} />
                    <span className="text-sm text-ink-soft">{session.urgencyRaisedAt && formatMoment(session.urgencyRaisedAt, zone)}</span>
                  </span>
                  <span className="block">{session.urgencySigns.join(", ") || "Raised by the assistant"}</span>
                  <span className="block text-sm text-ink-soft">
                    {session.channel === "PATIENT" ? "Website" : "Staff chat"} · {LANGUAGES[session.language].label} · {session.takenOverBy ? "Taken over" : "Waiting"}
                  </span>
                </button>
              </li>
            ))}
        </ul>
      </nav>
      {shown && zone && <UrgentConversation key={shown} id={shown} zone={zone} />}
    </div>
  );
}

function UrgentConversation({ id, zone }: { id: string; zone: string }) {
  const me = useSession().user?.id;
  const client = useQueryClient();
  const details = useQuery({ queryKey: ["urgent", id], queryFn: () => call<Details>(api.GET("/api/v1/receptionist/urgent/{id}", { params: { path: { id } } })) });
  const act = useMutation({
    mutationFn: (action: "take-over" | "end") =>
      call<ChatSession>(action === "take-over" ? api.POST("/api/v1/receptionist/urgent/{id}/take-over", { params: { path: { id } } }) : api.POST("/api/v1/receptionist/urgent/{id}/end", { params: { path: { id } } })),
    onSettled: async () => {
      await client.invalidateQueries({ queryKey: ["urgent"] });
      await client.invalidateQueries({ queryKey: ["chats"] });
    },
  });
  if (details.isPending) return <Loading what="the conversation" />;
  if (!details.data) return <ErrorNote error={details.error} retry={() => void details.refetch()} />;
  const { session, messages, urgencySummary } = details.data;
  const mine = session.takenOverBy !== null && session.takenOverBy === me;
  return (
    <section aria-labelledby="urgent-title" className="grid content-start gap-4">
      <h2 id="urgent-title" className="flex flex-wrap items-center gap-2">
        <UrgencyTag urgency={session.urgency} /> <SessionTag status={session.status} />
        <span>{session.urgencySigns.join(", ") || "Raised by the assistant"}</span>
      </h2>
      {urgencySummary && <p className="whitespace-pre-wrap rounded-sm border border-rule bg-sheet p-3">{urgencySummary}</p>}
      <p>
        {session.callerPhone ? (
          <a href={`tel:${session.callerPhone}`} className="font-semibold text-gentian underline underline-offset-4">
            Call {session.callerPhone}
          </a>
        ) : (
          "The caller is on the phone with the receptionist who started this chat."
        )}
      </p>
      <ErrorNote error={act.error} />
      {session.status !== "ENDED" && (
        <div className="flex flex-wrap gap-3">
          {session.takenOverBy === null ? (
            <Button look="primary" busy={act.isPending} onClick={() => act.mutate("take-over")}>
              Take over
            </Button>
          ) : (
            <p className="content-center font-medium">{mine ? "You have taken this over." : "Somebody else has taken this over."}</p>
          )}
          <Button look="quiet" busy={act.isPending} onClick={() => act.mutate("end")}>
            Mark as dealt with
          </Button>
        </div>
      )}
      <h3>Conversation</h3>
      {messages.length === 0 ? (
        <p className="text-ink-soft">No transcript is kept.</p>
      ) : (
        <ol className="grid gap-2">
          {messages.map((message, index) => (
            <li key={index} className={`max-w-prose rounded-sm p-2 ${message.author === "CALLER" ? "bg-sheet" : "bg-gentian-tint"}`}>
              <span className="block text-sm text-ink-soft">
                {message.author === "CALLER" ? "Caller" : "Assistant"}, {formatMoment(message.createdAt, zone)}
              </span>
              {message.content}
            </li>
          ))}
        </ol>
      )}
    </section>
  );
}
