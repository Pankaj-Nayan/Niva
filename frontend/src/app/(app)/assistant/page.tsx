"use client";

import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { type FormEvent, useState } from "react";

import { LANGUAGE_OPTIONS, LANGUAGES } from "@/components/languages";
import { MaskedPhone } from "@/components/reveal";
import { Button, Dialog, Empty, ErrorNote, Form, Loading, PageHeader, SelectField, TextField } from "@/components/ui";
import { Chat, MEDIUM, SessionTag } from "@/features/chat";
import { UrgencyTag } from "@/features/urgent";
import { api, call } from "@/lib/api/client";
import type { Callback, ChatSession, Language, ReceptionistSettings } from "@/lib/api/types";
import { useSession } from "@/lib/auth/use-session";
import { useHospital } from "@/lib/queries";
import { formatMoment } from "@/lib/time";

export default function AssistantPage() {
  const [selected, setSelected] = useState<string>();
  const [changing, setChanging] = useState(false);
  const isAdmin = useSession().user?.role === "HOSPITAL_ADMIN";
  const settings = useQuery({ queryKey: ["chat-settings"], queryFn: () => call<ReceptionistSettings>(api.GET("/api/v1/receptionist/settings")) });
  return (
    <>
      <title>Callbacks & handovers | Niva</title>
      <PageHeader title="Callbacks & handovers" lead="What Niva could not finish on her own: patients she promised a call back, and conversations she handed to the front desk. Start a conversation with her here for a caller on the phone.">
        {settings.data?.enabled && <Start defaultLanguage={settings.data.language} onStarted={setSelected} />}
        {isAdmin && settings.data && <Button onClick={() => setChanging(true)}>Settings</Button>}
      </PageHeader>
      <ErrorNote error={settings.error} retry={() => void settings.refetch()} />
      {settings.data && !settings.data.enabled && (
        <p className="mb-5 border-l-4 border-iodine bg-iodine-tint px-4 py-2">The AI receptionist is switched off. {isAdmin ? "Switch it on in the settings." : "A hospital admin can switch it on."}</p>
      )}
      <Callbacks onOpen={setSelected} />
      <div className="grid items-start gap-6 lg:grid-cols-[18rem_minmax(0,1fr)]">
        <div className="max-lg:order-2">
          <Conversations selected={selected} onSelect={setSelected} />
        </div>
        {selected ? <Chat key={selected} sessionId={selected} /> : <Empty>Start a conversation, or open an earlier one from the list.</Empty>}
      </div>
      {changing && settings.data && <SettingsDialog settings={settings.data} onClose={() => setChanging(false)} />}
    </>
  );
}

function Start({ defaultLanguage, onStarted }: { defaultLanguage: Language; onStarted: (id: string) => void }) {
  const [language, setLanguage] = useState(defaultLanguage);
  const [agreed, setAgreed] = useState(false);
  const client = useQueryClient();
  const start = useMutation({
    mutationFn: () => call<ChatSession>(api.POST("/api/v1/receptionist/sessions", { body: { language, callerAgreed: true } })),
    onSuccess: async ({ id }) => {
      setAgreed(false); // the next caller has to be asked, too
      onStarted(id);
      await client.invalidateQueries({ queryKey: ["chats"] });
    },
  });
  function handle(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    start.mutate();
  }
  return (
    <form onSubmit={handle} className="flex flex-wrap items-center gap-3">
      <label className="flex min-h-10 items-center gap-2">
        <input type="checkbox" required checked={agreed} onChange={(e) => setAgreed(e.target.checked)} className="size-5 accent-accent" />
        The caller knows that an AI helps, and agrees
      </label>
      <select aria-label="Language of the conversation" value={language} onChange={(e) => setLanguage(e.target.value as Language)} className="min-h-10 rounded-lg border border-ink-soft/50 bg-sheet px-2">
        {LANGUAGE_OPTIONS}
      </select>
      <Button type="submit" look="primary" busy={start.isPending}>
        Start conversation
      </Button>
      <ErrorNote error={start.error} />
    </form>
  );
}

/** Questions no approved document answered. Patients were promised a call. */
function Callbacks({ onOpen }: { onOpen: (sessionId: string) => void }) {
  const client = useQueryClient();
  const zone = useHospital().data?.timeZone;
  const open = useQuery({
    queryKey: ["callbacks"],
    queryFn: () => call<{ items: Callback[]; totalItems: number }>(api.GET("/api/v1/receptionist/callbacks", { params: { query: { status: "OPEN", size: 20 } } })),
    refetchInterval: 30_000,
  });
  const close = useMutation({
    mutationFn: (id: string) => call(api.POST("/api/v1/receptionist/callbacks/{id}/close", { params: { path: { id } } })),
    onSuccess: () => Promise.all([client.invalidateQueries({ queryKey: ["callbacks"] }), client.invalidateQueries({ queryKey: ["workload"] })]),
  });
  if (!open.data?.items.length || !zone) {
    return <ErrorNote error={open.error} retry={() => void open.refetch()} />;
  }
  return (
    <section aria-labelledby="callbacks" className="mb-6">
      <h2 id="callbacks" className="mb-2">
        Call back ({open.data.totalItems})
      </h2>
      <ErrorNote error={close.error} />
      <ul className="panel divide-y divide-rule overflow-hidden">
        {open.data.items.map((item) => (
          <li key={item.id} className="flex flex-wrap items-center justify-between gap-x-6 gap-y-2 px-3 py-3">
            <div className="min-w-0 grow basis-64">
              <p lang={LANGUAGES[item.language].tag} className="font-medium break-words">
                {item.question}
              </p>
              <p className="text-sm text-ink-soft">
                {item.phone ? (
                  <MaskedPhone
                    masked={item.phone}
                    label={`Show the number for: ${item.question}`}
                    reveal={async (reason) =>
                      (await call<{ phone: string }>(api.POST("/api/v1/receptionist/callbacks/{id}/reveal", { params: { path: { id: item.id } }, body: { reason } }))).phone
                    }
                  />
                ) : (
                  "Asked in a staff conversation"
                )}
                , {LANGUAGES[item.language].label}, {formatMoment(item.createdAt, zone)}
              </p>
            </div>
            <div className="flex gap-3">
              <Button look="quiet" aria-label={`Open conversation: ${item.question}`} onClick={() => onOpen(item.sessionId)}>
                Open conversation
              </Button>
              <Button aria-label={`Mark as called: ${item.question}`} busy={close.isPending && close.variables === item.id} onClick={() => close.mutate(item.id)}>
                Mark as called
              </Button>
            </div>
          </li>
        ))}
      </ul>
    </section>
  );
}

function Conversations({ selected, onSelect }: { selected?: string; onSelect: (id: string) => void }) {
  const zone = useHospital().data?.timeZone;
  const waiting = useConversations("HANDOFF");
  const recent = useConversations(undefined);
  const items = [...(waiting.data?.items ?? []), ...(recent.data?.items.filter((s) => s.status !== "HANDOFF") ?? [])];
  return (
    <nav aria-label="Conversations">
      <h2 className="mb-2">Conversations</h2>
      <ErrorNote error={waiting.error ?? recent.error} />
      {(waiting.isPending || recent.isPending) && <Loading what="conversations" />}
      {recent.data?.items.length === 0 && <p className="text-ink-soft">None yet.</p>}
      <ul className="panel divide-y divide-rule overflow-hidden empty:hidden">
        {zone &&
          items.map((session) => (
            <li key={session.id}>
              <button type="button" aria-current={session.id === selected || undefined} onClick={() => onSelect(session.id)} className="block w-full px-3 py-2 text-left outline-offset-[-3px] hover:bg-accent-tint aria-[current]:bg-accent-tint">
                <span className="flex items-center justify-between gap-2">
                  {formatMoment(session.lastActivityAt, zone)}
                  <span className="flex gap-1">
                    <UrgencyTag urgency={session.urgency} /> <SessionTag status={session.status} />
                  </span>
                </span>
                <span className="block truncate text-sm text-ink-soft">
                  {session.channel === "PATIENT" ? `${MEDIUM[session.medium]}: ` : ""}
                  {session.handoffReason ?? LANGUAGES[session.language].label}
                </span>
              </button>
            </li>
          ))}
      </ul>
    </nav>
  );
}

function useConversations(status: ChatSession["status"] | undefined) {
  return useQuery({
    queryKey: ["chats", status],
    queryFn: () => call<{ items: ChatSession[] }>(api.GET("/api/v1/receptionist/sessions", { params: { query: { status, size: 20 } } })),
    refetchInterval: 30_000,
  });
}

function SettingsDialog({ settings, onClose }: { settings: ReceptionistSettings; onClose: () => void }) {
  const client = useQueryClient();
  const hospital = useHospital().data;
  const save = useMutation({
    mutationFn: (values: FormData) =>
      call<ReceptionistSettings>(
        api.PUT("/api/v1/receptionist/settings", {
          body: {
            enabled: values.get("enabled") === "true",
            widgetEnabled: values.get("widgetEnabled") === "true",
            language: values.get("language") as Language,
            transcriptRetentionDays: Number(values.get("transcriptRetentionDays")),
          },
        }),
      ),
    onSuccess: (saved) => {
      client.setQueryData(["chat-settings"], saved);
      onClose();
    },
  });
  return (
    <Dialog title="AI receptionist settings" onClose={onClose}>
      <Form submit="Save settings" busy={save.isPending} error={save.error} onSubmit={save.mutate}>
        <SelectField label="AI receptionist" name="enabled" defaultValue={String(settings.enabled)}>
          <option value="true">On</option>
          <option value="false">Off</option>
        </SelectField>
        <SelectField label="Online access for patients" name="widgetEnabled" defaultValue={String(settings.widgetEnabled)} hint="Patients verify their phone number with a code and can then book, move or cancel their own appointments.">
          <option value="true">On</option>
          <option value="false">Off</option>
        </SelectField>
        {settings.widgetEnabled && hospital && (
          <label className="grid gap-1">
            <span className="font-medium">Give patients this link</span>
            <input readOnly onFocus={(event) => event.currentTarget.select()} value={`${window.location.origin}/care/${hospital.slug}`} className="min-h-10 rounded-lg border border-ink-soft/50 bg-paper px-2 text-sm" />
          </label>
        )}
        {settings.widgetEnabled && hospital && (
          <label className="grid gap-1">
            <span className="font-medium">Or add this line to your website</span>
            <textarea readOnly rows={3} onFocus={(event) => event.currentTarget.select()} value={`<script src="${window.location.origin}/widget.js" data-hospital="${hospital.slug}" async></script>`} className="rounded-lg border border-ink-soft/50 bg-paper p-2 text-sm break-all" />
          </label>
        )}
        <SelectField label="Usual language" name="language" defaultValue={settings.language}>
          {LANGUAGE_OPTIONS}
        </SelectField>
        <TextField label="Keep transcripts for days" name="transcriptRetentionDays" type="number" min={0} max={365} required defaultValue={settings.transcriptRetentionDays} error={save.error} hint="0 stores none. After a shorter period is set, older transcripts are deleted the next night." />
      </Form>
    </Dialog>
  );
}
