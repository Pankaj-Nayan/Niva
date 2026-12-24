"use client";

import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import Link from "next/link";
import { useEffect, useState } from "react";

import { LANGUAGES } from "@/components/languages";
import { MaskedPhone } from "@/components/reveal";
import { Button, Dialog, Empty, ErrorNote, Form, Loading, SelectField, Tag, TextField, text } from "@/components/ui";
import { api, call } from "@/lib/api/client";
import { API_URL } from "@/lib/api/config";
import type { CareCase, CareCaseDetails, CareEvent, CareOutcome, Carer, ChatMessage, ChatSession, Urgency } from "@/lib/api/types";
import { accessToken } from "@/lib/auth/session";
import { useSession } from "@/lib/auth/use-session";
import { useHospital } from "@/lib/queries";
import { readEvents } from "@/lib/server-events";
import { formatMoment } from "@/lib/time";

type Conversation = { session: ChatSession; messages: ChatMessage[]; urgencySummary: string | null };

const URGENCY: Record<Exclude<Urgency, "NONE">, { label: string; tone: "attention" | "active" }> = {
  HIGH: { label: "Possible emergency", tone: "attention" },
  MEDIUM: { label: "Soon", tone: "active" },
};

const STATES: Record<CareCase["state"], { label: string; tone: "attention" | "active" | "neutral" | "good" }> = {
  ESCALATED: { label: "Escalated", tone: "attention" },
  OPEN: { label: "Waiting", tone: "active" },
  TAKEN: { label: "Taken", tone: "neutral" },
  RESOLVED: { label: "Resolved", tone: "good" },
};

export const OUTCOMES: Record<CareOutcome, string> = {
  CALLED_BACK: "Called back",
  SENT_TO_EMERGENCY: "Sent to emergency care",
  ARRIVED: "Came to the hospital",
  NO_ANSWER: "No answer",
  FALSE_ALARM: "Not urgent after all",
  OTHER: "Other",
};

const EVENTS: Record<CareEvent["type"], string> = {
  OPENED: "Opened",
  RAISED: "More urgent",
  ESCALATED: "Escalated: nobody took it in time",
  TAKEN: "Taken",
  HANDED_OVER: "Handed over",
  RESOLVED: "Resolved",
};

export function UrgencyTag({ urgency }: { urgency: Urgency }) {
  return urgency === "NONE" ? null : <Tag tone={URGENCY[urgency].tone}>{URGENCY[urgency].label}</Tag>;
}

/** Open cases: escalated first, then waiting, then taken. */
export function useOpenCases() {
  return useQuery({
    queryKey: ["care", "open"],
    queryFn: () => call<CareCase[]>(api.GET("/api/v1/care/cases")),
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
 * Listens while a page of the workspace is open. An event only names a case or conversation, so the lists are
 * loaded again. The backend ends the stream when the access token expires; it is opened again with a fresh one.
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
              void client.invalidateQueries({ queryKey: ["care"] });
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

/** On every page of staff who take cases: cases nobody has taken yet. */
export function UrgentAlerts({ onUrgentPage }: { onUrgentPage: boolean }) {
  useUrgentStream();
  const waiting = (useOpenCases().data ?? []).filter((careCase) => careCase.state !== "TAKEN");
  const alarming = waiting.filter((careCase) => careCase.urgency === "HIGH" || careCase.state === "ESCALATED").length;
  if (waiting.length === 0 || onUrgentPage) {
    return <div role="status" className="sr-only" />;
  }
  return (
    <div role={alarming > 0 ? "alert" : "status"} className={`mb-4 flex flex-wrap items-center justify-between gap-3 rounded-sm px-4 py-3 ${alarming > 0 ? "bg-iodine text-white" : "bg-gentian-tint text-gentian"}`}>
      <p className="font-medium">
        {alarming > 0
          ? `${alarming === 1 ? "A case" : `${alarming} cases`} may be an emergency. Nobody has taken ${alarming === 1 ? "it" : "them"} yet.`
          : `${waiting.length === 1 ? "A case needs" : `${waiting.length} cases need`} a look soon.`}
      </p>
      <Link href="/urgent" className="min-h-10 content-center font-semibold underline underline-offset-4 outline-current">
        Open the care queue
      </Link>
    </div>
  );
}

export function CareQueue() {
  const [tab, setTab] = useState<"open" | "resolved">("open");
  const [selected, setSelected] = useState<string>();
  const open = useOpenCases();
  const resolved = useQuery({ queryKey: ["care", "resolved"], queryFn: () => call<{ items: CareCase[] }>(api.GET("/api/v1/care/cases/resolved", { params: { query: { size: 50 } } })), enabled: tab === "resolved" });
  const list = tab === "open" ? open : resolved;
  const items = (tab === "open" ? open.data : resolved.data?.items) ?? [];
  const shown = items.some((c) => c.id === selected) ? selected : items[0]?.id;
  return (
    <>
      <Duty />
      <div role="tablist" aria-label="Cases" className="mb-3 flex gap-2">
        {(["open", "resolved"] as const).map((name) => (
          <button key={name} type="button" role="tab" aria-selected={tab === name} onClick={() => setTab(name)} className="min-h-10 border-b-2 border-transparent px-3 aria-selected:border-gentian aria-selected:font-semibold">
            {name === "open" ? `Open${open.data ? ` (${open.data.length})` : ""}` : "History"}
          </button>
        ))}
      </div>
      <div className="grid gap-6 lg:grid-cols-[22rem_minmax(0,1fr)]">
        <CaseList label={tab === "open" ? "Open cases" : "Resolved cases"} query={list} items={items} shown={shown} onSelect={setSelected} />
        {shown && <CaseDetails key={shown} id={shown} />}
      </div>
    </>
  );
}

function CaseList({ label, query, items, shown, onSelect }: { label: string; query: { error: unknown; isPending: boolean }; items: CareCase[]; shown?: string; onSelect: (id: string) => void }) {
  const zone = useHospital().data?.timeZone;
  return (
    <nav aria-label={label}>
      <ErrorNote error={query.error} />
      {query.isPending && <Loading what="cases" />}
      {!query.isPending && items.length === 0 && <Empty>{label === "Open cases" ? "No open cases. New ones appear here at once." : "No resolved cases yet."}</Empty>}
      <ul className="divide-y divide-rule border-y border-rule bg-sheet empty:hidden">
        {zone &&
          items.map((careCase) => (
            <li key={careCase.id}>
              <button type="button" aria-current={careCase.id === shown || undefined} onClick={() => onSelect(careCase.id)} className="block w-full px-3 py-2 text-left outline-offset-[-3px] hover:bg-gentian-tint aria-[current]:bg-gentian-tint">
                <span className="flex flex-wrap items-center justify-between gap-2">
                  <span className="flex gap-1">
                    <UrgencyTag urgency={careCase.urgency} /> <Tag tone={STATES[careCase.state].tone}>{STATES[careCase.state].label}</Tag>
                  </span>
                  <span className="text-sm text-ink-soft">{formatMoment(careCase.openedAt, zone)}</span>
                </span>
                <span className="block">{careCase.signs.join(", ") || "Raised by the assistant"}</span>
                <span className="block text-sm text-ink-soft">
                  {careCase.channel === "PATIENT" ? "Patient" : "Staff chat"} · {LANGUAGES[careCase.language].label}
                  {careCase.assignedToName && ` · ${careCase.assignedToName}`}
                  {careCase.outcome && ` · ${OUTCOMES[careCase.outcome]}`}
                </span>
              </button>
            </li>
          ))}
      </ul>
    </nav>
  );
}

function CaseDetails({ id }: { id: string }) {
  const zone = useHospital().data?.timeZone;
  const me = useSession().user?.id;
  const client = useQueryClient();
  const [dialog, setDialog] = useState<"hand-over" | "resolve">();
  const details = useQuery({ queryKey: ["care", "case", id], queryFn: () => call<CareCaseDetails>(api.GET("/api/v1/care/cases/{id}", { params: { path: { id } } })) });
  const sessionId = details.data?.careCase.sessionId;
  const conversation = useQuery({
    queryKey: ["urgent", sessionId],
    queryFn: () => call<Conversation>(api.GET("/api/v1/receptionist/urgent/{id}", { params: { path: { id: sessionId ?? "" } } })),
    enabled: sessionId !== undefined,
  });
  const done = async () => {
    setDialog(undefined);
    await client.invalidateQueries({ queryKey: ["care"] });
    await client.invalidateQueries({ queryKey: ["urgent"] });
  };
  const take = useMutation({ mutationFn: () => call<CareCase>(api.POST("/api/v1/care/cases/{id}/take", { params: { path: { id } } })), onSettled: done });
  if (details.isPending || !zone) return <Loading what="the case" />;
  if (!details.data) return <ErrorNote error={details.error} retry={() => void details.refetch()} />;
  const { careCase, history, outcomeNote } = details.data;
  const mine = careCase.assignedTo !== null && careCase.assignedTo === me;
  const session = conversation.data?.session;
  return (
    <section aria-labelledby="case-title" className="grid content-start gap-4">
      <h2 id="case-title" className="flex flex-wrap items-center gap-2">
        <UrgencyTag urgency={careCase.urgency} /> <Tag tone={STATES[careCase.state].tone}>{STATES[careCase.state].label}</Tag>
        <span>{careCase.signs.join(", ") || "Raised by the assistant"}</span>
      </h2>
      {conversation.data?.urgencySummary && <p className="whitespace-pre-wrap rounded-sm border border-rule bg-sheet p-3">{conversation.data.urgencySummary}</p>}
      {session && (
        <p>
          {session.callerPhone ? (
            <MaskedPhone
              masked={session.callerPhone}
              callText="Call "
              label="Show the caller's number"
              reveal={async (reason) =>
                (await call<{ phone: string }>(api.POST("/api/v1/receptionist/sessions/{id}/reveal", { params: { path: { id: session.id } }, body: { reason } }))).phone
              }
            />
          ) : (
            "The caller is on the phone with the receptionist who started this chat."
          )}
        </p>
      )}
      <ErrorNote error={take.error} />
      {careCase.state !== "RESOLVED" && (
        <div className="flex flex-wrap items-center gap-3">
          {careCase.assignedTo === null ? (
            <Button look="primary" busy={take.isPending} onClick={() => take.mutate()}>
              Take the case
            </Button>
          ) : (
            <p className="font-medium">{mine ? "You have this case." : `${careCase.assignedToName ?? "Somebody else"} has this case.`}</p>
          )}
          {careCase.assignedTo !== null && <Button onClick={() => setDialog("hand-over")}>Hand over</Button>}
          <Button look="quiet" onClick={() => setDialog("resolve")}>
            Resolve
          </Button>
        </div>
      )}
      {careCase.state === "RESOLVED" && careCase.outcome && (
        <p>
          <span className="font-medium">{OUTCOMES[careCase.outcome]}</span>
          {outcomeNote && `: ${outcomeNote}`}
        </p>
      )}
      <h3>History</h3>
      <ol className="grid gap-1 border-l-2 border-rule pl-3">
        {history.map((event, index) => (
          <li key={index}>
            <span className="text-sm text-ink-soft">{formatMoment(event.at, zone)}</span> {EVENTS[event.type]}
            {event.type === "RAISED" && event.urgency !== "NONE" && ` to ${URGENCY[event.urgency].label.toLowerCase()}`}
            {event.actorName && ` by ${event.actorName}`}
            {event.toUserName && ` to ${event.toUserName}`}
          </li>
        ))}
      </ol>
      <h3>Conversation</h3>
      {conversation.data && conversation.data.messages.length === 0 && <p className="text-ink-soft">No transcript is kept.</p>}
      <ol className="grid gap-2 empty:hidden">
        {conversation.data?.messages.map((message, index) => (
          <li key={index} className={`max-w-prose rounded-sm p-2 ${message.author === "CALLER" ? "bg-sheet" : "bg-gentian-tint"}`}>
            <span className="block text-sm text-ink-soft">
              {message.author === "CALLER" ? "Caller" : "Assistant"}, {formatMoment(message.createdAt, zone)}
            </span>
            {message.content}
          </li>
        ))}
      </ol>
      {dialog === "hand-over" && <HandOverDialog careCase={careCase} onClose={() => setDialog(undefined)} onDone={done} />}
      {dialog === "resolve" && <ResolveDialog id={id} onClose={() => setDialog(undefined)} onDone={done} />}
    </section>
  );
}

function useCarers() {
  return useQuery({ queryKey: ["care", "carers"], queryFn: () => call<Carer[]>(api.GET("/api/v1/care/carers")) });
}

function HandOverDialog({ careCase, onClose, onDone }: { careCase: CareCase; onClose: () => void; onDone: () => Promise<void> }) {
  const carers = useCarers();
  const handOver = useMutation({
    mutationFn: (values: FormData) => call<CareCase>(api.POST("/api/v1/care/cases/{id}/hand-over", { params: { path: { id: careCase.id } }, body: { userId: text(values, "userId") ?? "" } })),
    onSuccess: onDone,
  });
  const others = (carers.data ?? []).filter((carer) => carer.id !== careCase.assignedTo).sort((a, b) => Number(b.onDutySince !== null) - Number(a.onDutySince !== null));
  return (
    <Dialog title="Hand over the case" onClose={onClose}>
      <Form submit="Hand over" busy={handOver.isPending} error={handOver.error ?? carers.error} onSubmit={handOver.mutate}>
        <SelectField label="To" name="userId" required error={handOver.error}>
          {others.map((carer) => (
            <option key={carer.id} value={carer.id}>
              {carer.displayName}
              {carer.onDutySince ? " (on duty)" : ""}
            </option>
          ))}
        </SelectField>
      </Form>
    </Dialog>
  );
}

function ResolveDialog({ id, onClose, onDone }: { id: string; onClose: () => void; onDone: () => Promise<void> }) {
  const resolve = useMutation({
    mutationFn: (values: FormData) =>
      call<CareCase>(api.POST("/api/v1/care/cases/{id}/resolve", { params: { path: { id } }, body: { outcome: values.get("outcome") as CareOutcome, note: text(values, "note") } })),
    onSuccess: onDone,
  });
  return (
    <Dialog title="Resolve the case" onClose={onClose}>
      <Form submit="Resolve" busy={resolve.isPending} error={resolve.error} onSubmit={resolve.mutate}>
        <SelectField label="Outcome" name="outcome" required error={resolve.error}>
          {Object.entries(OUTCOMES).map(([value, label]) => (
            <option key={value} value={value}>
              {label}
            </option>
          ))}
        </SelectField>
        <TextField label="Note" name="note" maxLength={500} error={resolve.error} hint="Optional. What was done, without clinical findings." />
      </Form>
    </Dialog>
  );
}

function Duty() {
  const me = useSession().user?.id;
  const client = useQueryClient();
  const carers = useCarers();
  const set = useMutation({
    mutationFn: (onDuty: boolean) => call<Carer[]>(api.PUT("/api/v1/care/duty", { body: { onDuty } })),
    onSuccess: (saved) => client.setQueryData(["care", "carers"], saved),
  });
  const onDuty = (carers.data ?? []).filter((carer) => carer.onDutySince !== null);
  const meOnDuty = onDuty.some((carer) => carer.id === me);
  return (
    <div className="mb-4 flex flex-wrap items-center gap-3">
      <p>{onDuty.length === 0 ? "Nobody is on duty." : `On duty: ${onDuty.map((carer) => carer.displayName).join(", ")}.`}</p>
      <Button busy={set.isPending} onClick={() => set.mutate(!meOnDuty)}>
        {meOnDuty ? "Go off duty" : "Go on duty"}
      </Button>
      <ErrorNote error={set.error} />
    </div>
  );
}
