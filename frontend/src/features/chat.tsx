"use client";

import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { useEffect, useRef, useState, type RefObject } from "react";

import { LANGUAGES } from "@/components/languages";
import { Button, ErrorNote, Loading, Tag } from "@/components/ui";
import { api, call } from "@/lib/api/client";
import type { ChatMessage, ChatReply, ChatSession, Language } from "@/lib/api/types";
import { useRefreshAppointments } from "@/lib/queries";

type Details = { session: ChatSession; messages: ChatMessage[] };

/** One conversation. Mount it with the session id as key. */
export function Chat({ sessionId }: { sessionId: string }) {
  const client = useQueryClient();
  const refreshAppointments = useRefreshAppointments();
  const [draft, setDraft] = useState("");
  // Messages of this visit. They are shown even if the hospital stores no transcripts.
  const [sent, setSent] = useState<Line[]>([]);
  const [confirming, setConfirming] = useState(false);
  const end = useRef<HTMLDivElement>(null);
  const input = useRef<HTMLInputElement>(null);

  const details = useQuery({
    queryKey: ["chat", sessionId],
    queryFn: () => call<Details>(api.GET("/api/v1/receptionist/sessions/{id}", { params: { path: { id: sessionId } } })),
    staleTime: Infinity, // this component adds new messages itself
    gcTime: 0,
  });
  const updateSession = (change: Partial<ChatSession>) => {
    client.setQueryData<Details>(["chat", sessionId], (old) => old && { ...old, session: { ...old.session, ...change } });
    return client.invalidateQueries({ queryKey: ["chats"] });
  };

  const send = useMutation({
    mutationFn: (message: string) =>
      call<ChatReply>(api.POST("/api/v1/receptionist/sessions/{id}/messages", { params: { path: { id: sessionId } }, body: { message } })),
    onSuccess: async (reply, message) => {
      setSent((old) => [...old, { author: "CALLER", content: message }, { author: "ASSISTANT", content: reply.reply, source: reply.source }]);
      setConfirming(reply.awaitingConfirmation);
      await updateSession({ status: reply.status });
      if (reply.changedAppointmentId) {
        await refreshAppointments();
      }
    },
    // Not answered: put it back, so it can be sent again.
    onError: (_, message) => setDraft((current) => current || message),
    onSettled: () => input.current?.focus(),
  });
  const finish = useMutation({
    mutationFn: () => call<ChatSession>(api.POST("/api/v1/receptionist/sessions/{id}/end", { params: { path: { id: sessionId } } })),
    onSuccess: ({ status }) => updateSession({ status }),
  });

  useEffect(() => {
    // Not returned: newer browsers give back a promise, which React would take for a cleanup function.
    end.current?.scrollIntoView({ block: "nearest" });
  }, [sent, send.isPending, details.data]);

  if (details.error) {
    return <ErrorNote error={details.error} retry={() => void details.refetch()} />;
  }
  if (!details.data) {
    return <Loading what="the conversation" />;
  }
  const { session, messages } = details.data;
  const language = LANGUAGES[session.language];
  const active = session.status === "ACTIVE";
  const writable = active && session.channel === "STAFF";

  function submit(message: string) {
    if (message.trim() && !send.isPending) {
      setDraft("");
      send.mutate(message.trim());
    }
  }

  return (
    <section aria-label="Conversation" className="flex h-[min(42rem,calc(100dvh-10rem))] min-h-96 flex-col border border-rule bg-sheet">
      <header className="flex flex-wrap items-center justify-between gap-3 border-b border-rule px-4 py-2">
        <p>
          {language.label} <SessionTag status={session.status} />
          {session.channel === "PATIENT" && <span className="ml-3">Patient on {session.medium === "WEB" ? "the website" : MEDIUM[session.medium]}{session.callerPhone ? `, ${session.callerPhone}` : session.medium === "TELEGRAM" ? ", number not shared yet" : ""}</span>}
        </p>
        {session.status !== "ENDED" && (
          <Button look="quiet" busy={finish.isPending} onClick={() => finish.mutate()}>
            {active ? "End conversation" : "Mark as dealt with"}
          </Button>
        )}
      </header>
      <div role="log" aria-label="Messages" tabIndex={0} lang={language.tag} className="grow overflow-y-auto px-4 py-4 outline-offset-[-3px]">
        {messages.length + sent.length === 0 && !send.isPending && (
          <p lang="en" className="max-w-[46ch] text-ink-soft">
            Type what the caller says. The assistant can find doctors and free times, and book, move or cancel appointments. It asks before it changes anything.
          </p>
        )}
        {[...messages, ...sent].map((message, index) => (
          <Bubble key={index} {...message} />
        ))}
        {send.isPending && (
          <>
            <Bubble author="CALLER" content={send.variables} />
            <p role="status" lang="en" className="text-ink-soft">
              The assistant is working on it
            </p>
          </>
        )}
        <div ref={end} />
      </div>
      <div className="grid gap-3 border-t border-rule p-4">
        <ErrorNote error={send.error ?? finish.error} />
        {session.status === "HANDOFF" && (
          <p className="border-l-4 border-iodine bg-iodine-tint px-4 py-2">A person has to take over{session.handoffReason ? `: ${session.handoffReason}` : ""}. Mark it as dealt with when you are done.</p>
        )}
        {active && !writable && <p className="text-ink-soft">The patient is writing with the assistant. You can read along when you open this again.</p>}
        {session.status === "ENDED" && <p className="text-ink-soft">This conversation has ended.</p>}
        {writable && (
          <Composer language={session.language} confirming={confirming} busy={send.isPending} draft={draft} onDraft={setDraft} onSend={submit} input={input} label="Message" send="Send" />
        )}
      </div>
    </section>
  );
}

export type Line = Pick<ChatMessage, "author" | "content"> & Partial<Pick<ChatMessage, "source">>;

type BubbleProps = Line & { names?: Record<Line["author"], string>; sourceLabel?: string };

/** `names` tells screen readers who is speaking. */
export function Bubble({ author, content, source, names = STAFF_NAMES, sourceLabel = "Source" }: BubbleProps) {
  const caller = author === "CALLER";
  return (
    <div className={`mb-3 flex ${caller ? "justify-end" : ""}`}>
      <div className={`max-w-[85%] whitespace-pre-wrap break-words px-3 py-2 ${caller ? "rounded-md rounded-br-none bg-gentian text-white" : "rounded-md rounded-bl-none bg-gentian-tint"}`}>
        <span lang={names === STAFF_NAMES ? "en" : undefined} className="sr-only">
          {names[author]}:{" "}
        </span>
        {content}
        {source && (
          <figure className="mt-2 border-t border-gentian/30 pt-2 text-sm">
            <figcaption>
              {sourceLabel}: <span className="font-medium">{source.title}</span>
            </figcaption>
            <blockquote>&ldquo;{source.quote}&rdquo;</blockquote>
          </figure>
        )}
      </div>
    </div>
  );
}

const STAFF_NAMES = { CALLER: "Caller", ASSISTANT: "Assistant" };

/** Where a patient writes from. */
export const MEDIUM: Record<ChatSession["medium"], string> = { WEB: "Website", WHATSAPP: "WhatsApp", TELEGRAM: "Telegram" };

type ComposerProps = {
  language: Language;
  /** The assistant asked for a yes or no. */
  confirming: boolean;
  busy: boolean;
  draft: string;
  onDraft: (draft: string) => void;
  onSend: (message: string) => void;
  input: RefObject<HTMLInputElement | null>;
  label: string;
  send: string;
};

export function Composer({ language, confirming, busy, draft, onDraft, onSend, input, label, send }: ComposerProps) {
  const { tag, yes, no } = LANGUAGES[language];
  return (
    <>
      {confirming && !busy && (
        <div role="group" aria-label={`${yes} / ${no}`} lang={tag} className="flex gap-3">
          <Button look="primary" onClick={() => onSend(yes)}>
            {yes}
          </Button>
          <Button onClick={() => onSend(no)}>{no}</Button>
        </div>
      )}
      <form
        onSubmit={(event) => {
          event.preventDefault();
          onSend(draft);
        }}
        className="flex gap-3"
      >
        <input
          ref={input}
          aria-label={label}
          value={draft}
          onChange={(event) => onDraft(event.target.value)}
          maxLength={1000}
          autoComplete="off"
          autoFocus
          className="min-h-10 min-w-0 grow rounded-sm border border-ink-soft/50 px-3"
        />
        <Button type="submit" look="primary" busy={busy} disabled={!draft.trim()}>
          {send}
        </Button>
      </form>
    </>
  );
}

export function SessionTag({ status }: { status: ChatSession["status"] }) {
  switch (status) {
    case "ACTIVE":
      return <Tag tone="active">Open</Tag>;
    case "HANDOFF":
      return <Tag tone="attention">Needs a person</Tag>;
    case "ENDED":
      return <Tag tone="neutral">Ended</Tag>;
  }
}
