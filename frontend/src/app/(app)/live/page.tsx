"use client";

import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { useState } from "react";

import { MaskedPhone } from "@/components/reveal";
import { Button, Empty, ErrorNote, Loading, PageHeader } from "@/components/ui";
import { Bubble, MEDIUM, SessionTag } from "@/features/chat";
import { UrgencyTag } from "@/features/urgent";
import { api, call } from "@/lib/api/client";
import type { ChatMessage, ChatSession } from "@/lib/api/types";
import { useSession } from "@/lib/auth/use-session";
import { useHospital } from "@/lib/queries";
import { formatTime } from "@/lib/time";
import { useEventStream } from "@/lib/use-event-stream";

type Details = { session: ChatSession; messages: ChatMessage[] };

const where = (session: ChatSession) => (session.channel === "STAFF" ? "Staff chat" : `Patient, ${MEDIUM[session.medium]}`);

/** Conversations with the assistant as they go on, on every channel. Staff follow one and take it over. */
export default function LivePage() {
  const client = useQueryClient();
  const zone = useHospital().data?.timeZone;
  const [open, setOpen] = useState<string>();
  const ongoing = useQuery({
    queryKey: ["live"],
    queryFn: () => call<ChatSession[]>(api.GET("/api/v1/receptionist/live")),
    refetchInterval: 60_000, // in case the stream is cut off by something between here and the backend
  });
  // An event only names a conversation: the list, and the open conversation, are loaded again.
  useEventStream("/api/v1/receptionist/live/stream", () => {
    void client.invalidateQueries({ queryKey: ["live"] });
    void client.invalidateQueries({ queryKey: ["workload"] });
  });
  const sessions = ongoing.data ?? [];
  return (
    <>
      <title>Live conversations | Niva</title>
      <PageHeader
        title="Live conversations"
        lead="Conversations with the AI receptionist going on now, on the website, WhatsApp, Telegram and calls. They update as they happen. Take one over to stop the assistant and answer the patient yourself."
      />
      <ErrorNote error={ongoing.error} retry={() => void ongoing.refetch()} />
      {ongoing.isPending && <Loading what="conversations" />}
      {ongoing.data && sessions.length === 0 && <Empty>Nobody is talking with the assistant right now.</Empty>}
      {zone && sessions.length > 0 && (
        <div className="grid gap-6 md:grid-cols-[minmax(0,20rem)_1fr]">
          <nav aria-label="Ongoing conversations">
            <ul className="panel divide-y divide-rule overflow-hidden">
              {sessions.map((session) => (
                <li key={session.id}>
                  <button
                    type="button"
                    aria-current={open === session.id ? "true" : undefined}
                    onClick={() => setOpen(session.id)}
                    className={`grid w-full gap-1 px-3 py-3 text-left hover:bg-accent-tint ${open === session.id ? "bg-accent-tint" : ""}`}
                  >
                    <span className="flex flex-wrap items-center gap-2">
                      <span className="font-medium">{where(session)}</span> <SessionTag status={session.status} /> <UrgencyTag urgency={session.urgency} />
                    </span>
                    <span className="text-sm text-ink-soft">
                      {session.messageCount} messages, last at {formatTime(session.lastActivityAt, zone)}
                    </span>
                  </button>
                </li>
              ))}
            </ul>
          </nav>
          {open ? <Transcript key={open} id={open} /> : <p className="text-ink-soft">Choose a conversation to follow it.</p>}
        </div>
      )}
    </>
  );
}

function Transcript({ id }: { id: string }) {
  const client = useQueryClient();
  const me = useSession().user?.id;
  const details = useQuery({
    queryKey: ["live", id],
    queryFn: () => call<Details>(api.GET("/api/v1/receptionist/sessions/{id}", { params: { path: { id } } })),
  });
  const takeOver = useMutation({
    mutationFn: () => call<ChatSession>(api.POST("/api/v1/receptionist/urgent/{id}/take-over", { params: { path: { id } } })),
    onSettled: () => client.invalidateQueries({ queryKey: ["live"] }),
  });
  if (details.isPending) return <Loading what="the conversation" />;
  if (!details.data) return <ErrorNote error={details.error} retry={() => void details.refetch()} />;
  const { session, messages } = details.data;
  return (
    <section aria-labelledby="live-title" aria-live="polite" className="grid content-start gap-4">
      <h2 id="live-title" className="flex flex-wrap items-center gap-2">
        {where(session)} <SessionTag status={session.status} />
      </h2>
      {session.callerPhone && (
        <p>
          <MaskedPhone
            masked={session.callerPhone}
            callText="Call "
            label="Show the caller's number"
            reveal={async (reason) => (await call<{ phone: string }>(api.POST("/api/v1/receptionist/sessions/{id}/reveal", { params: { path: { id } }, body: { reason } }))).phone}
          />
        </p>
      )}
      <ErrorNote error={takeOver.error} />
      {session.status === "ENDED" ? (
        <p className="font-medium">This conversation has ended.</p>
      ) : session.takenOverBy ? (
        <p className="font-medium">{session.takenOverBy === me ? "You took this conversation over. The assistant no longer answers." : "Somebody else took this conversation over."}</p>
      ) : (
        <div>
          <Button look="primary" busy={takeOver.isPending} onClick={() => takeOver.mutate()}>
            Take over
          </Button>
        </div>
      )}
      <div role="log" aria-label="Transcript" className="rounded-lg border border-rule bg-sheet p-3">
        {messages.length === 0 ? <p className="text-ink-soft">The hospital keeps no transcripts, or nothing was written yet.</p> : messages.map((message, i) => <Bubble key={i} {...message} />)}
      </div>
    </section>
  );
}
