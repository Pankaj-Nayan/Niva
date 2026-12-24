"use client";

import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { useState } from "react";

import {
  Button,
  Cell,
  Empty,
  ErrorNote,
  Form,
  Loading,
  Row,
  SelectField,
  Table,
  Tag,
  TextField,
} from "@/components/ui";
import { api, call } from "@/lib/api/client";
import { ApiError } from "@/lib/api/errors";
import type {
  OutboxEntry,
  SimulatedReply,
  TelegramSettings,
  WhatsAppSettings,
} from "@/lib/api/types";
import { formatMoment } from "@/lib/time";
import { useHospital } from "@/lib/queries";

type Status = OutboxEntry["status"];
type Channel = OutboxEntry["channel"];

const CHANNELS: Record<Channel, string> = {
  EMAIL: "E-mail",
  SMS: "SMS",
  WHATSAPP: "WhatsApp",
};
const STATUSES: Record<Status, string> = {
  PENDING: "Waiting",
  SENT: "Sent",
  FAILED: "Failed",
  SKIPPED: "Not sent",
};
const TONE: Record<Status, "neutral" | "good" | "attention" | "active"> = {
  PENDING: "active",
  SENT: "good",
  FAILED: "attention",
  SKIPPED: "neutral",
};
const ABOUT: Record<OutboxEntry["template"], string> = {
  APPOINTMENT_BOOKED: "Booking confirmed",
  APPOINTMENT_RESCHEDULED: "Time changed",
  APPOINTMENT_CANCELLED: "Appointment cancelled",
  APPOINTMENT_REMINDER: "Reminder",
  STAFF_INVITE: "Invitation",
  PASSWORD_RESET: "Password reset",
};

const CHECKS: Record<NonNullable<WhatsAppSettings["checkResult"]>, string> = {
  READY: "Ready: Twilio lists the number and it can send.",
  NOT_READY:
    "Not ready yet: Twilio lists the number, but it can't send. WhatsApp may still be reviewing it.",
  NOT_FOUND:
    "Not found: the platform's Twilio account has no such WhatsApp number.",
  KEY_REJECTED:
    "Twilio refused the platform's key. Ask the platform's operator.",
  UNREACHABLE: "Twilio could not be reached. Try again later.",
  NOT_LIVE:
    "Key not set: messages are only written to the log, nothing reaches patients.",
  NO_WEBHOOK:
    "The number can send, but Niva has no public address, so patients' messages can't reach it.",
};

/** The hospital's WhatsApp number, for hospital admins, with a live check at Twilio. */
export function WhatsAppSettingsPanel() {
  const client = useQueryClient();
  const settings = useQuery({
    queryKey: ["whatsapp"],
    queryFn: () =>
      call<WhatsAppSettings>(api.GET("/api/v1/messaging/whatsapp")),
  });
  const save = useMutation({
    mutationFn: (values: FormData) =>
      call<WhatsAppSettings>(
        api.PUT("/api/v1/messaging/whatsapp", {
          body: {
            number: String(values.get("number") ?? ""),
            enabled: values.get("enabled") === "on",
          },
        }),
      ),
    onSuccess: (data) => client.setQueryData(["whatsapp"], data),
  });
  const check = useMutation({
    mutationFn: () =>
      call<WhatsAppSettings>(api.POST("/api/v1/messaging/whatsapp/check")),
    onSuccess: (data) => client.setQueryData(["whatsapp"], data),
  });
  const hospital = useHospital();
  const found = settings.data;
  return (
    <section aria-labelledby="whatsapp" className="grid max-w-md gap-4">
      <h2 id="whatsapp">WhatsApp</h2>
      <ErrorNote error={settings.error} retry={() => void settings.refetch()} />
      {settings.isPending && <Loading what="the WhatsApp settings" />}
      {found && found.provider !== "LIVE" && (
        <p
          role="note"
          className="border-l-4 border-iodine bg-iodine-tint px-4 py-2"
        >
          {found.provider === "NONE"
            ? "WhatsApp is not set up for the platform: messages go by SMS. The platform's operator sets the Twilio key."
            : "Key not set: WhatsApp messages are only written to the log, nothing reaches patients."}
        </p>
      )}
      {found && (
        <>
          <p className="text-ink-soft">
            Patients who opt in under Messages get their confirmations and
            reminders on WhatsApp. When WhatsApp can&apos;t deliver one, the
            same message goes by SMS. Patients who write to this number get
            answers from the assistant once they agree to its notice.
          </p>
          <Form
            key={`${found.number}-${found.enabled}`}
            submit="Save WhatsApp"
            busy={save.isPending}
            error={save.error}
            onSubmit={save.mutate}
          >
            <TextField
              label="Hospital's WhatsApp number"
              name="number"
              type="tel"
              required
              maxLength={30}
              defaultValue={found.number ?? ""}
              hint="With country code, as registered with WhatsApp through Twilio, such as +919876543210"
              error={save.error}
            />
            <label className="flex min-h-10 items-center gap-3">
              <input
                type="checkbox"
                name="enabled"
                defaultChecked={found.enabled}
                className="size-5 shrink-0 accent-gentian"
              />
              Send on WhatsApp to patients who opted in
            </label>
          </Form>
          {found.number && (
            <div className="grid gap-2">
              <Button
                busy={check.isPending}
                className="justify-self-start"
                onClick={() => check.mutate()}
              >
                Check the number now
              </Button>
              <ErrorNote error={check.error} />
              {found.checkResult && found.checkedAt && (
                <p role="status">
                  {CHECKS[found.checkResult]}{" "}
                  <span className="text-sm text-ink-soft">
                    Checked{" "}
                    {hospital.data
                      ? formatMoment(found.checkedAt, hospital.data.timeZone)
                      : ""}
                    .
                  </span>
                </p>
              )}
              {!found.checkResult && (
                <p className="text-ink-soft">
                  Not checked since the number was set.
                </p>
              )}
            </div>
          )}
        </>
      )}
    </section>
  );
}

/** Messages to patients and their outcome, with masked numbers, for the front desk. */
export function OutboxList() {
  const [status, setStatus] = useState<Status | "">("");
  const [channel, setChannel] = useState<Channel | "">("");
  const [page, setPage] = useState(0);
  const hospital = useHospital();
  const outbox = useQuery({
    queryKey: ["outbox", status, channel, page],
    queryFn: () =>
      call<{ items: OutboxEntry[]; totalPages: number }>(
        api.GET("/api/v1/messaging/outbox", {
          params: {
            query: {
              status: status || undefined,
              channel: channel || undefined,
              page,
            },
          },
        }),
      ),
    refetchInterval: 30_000,
  });
  const zone = hospital.data?.timeZone ?? "UTC";
  return (
    <section className="grid gap-4">
      <div className="flex flex-wrap gap-4">
        <div className="w-44">
          <SelectField
            label="Status"
            name="status"
            value={status}
            onChange={(event) => (
              setStatus(event.target.value as Status | ""),
              setPage(0)
            )}
          >
            <option value="">All</option>
            {Object.entries(STATUSES).map(([value, shown]) => (
              <option key={value} value={value}>
                {shown}
              </option>
            ))}
          </SelectField>
        </div>
        <div className="w-44">
          <SelectField
            label="Channel"
            name="channel"
            value={channel}
            onChange={(event) => (
              setChannel(event.target.value as Channel | ""),
              setPage(0)
            )}
          >
            <option value="">All</option>
            {Object.entries(CHANNELS).map(([value, shown]) => (
              <option key={value} value={value}>
                {shown}
              </option>
            ))}
          </SelectField>
        </div>
      </div>
      <ErrorNote error={outbox.error} retry={() => void outbox.refetch()} />
      {outbox.isPending && <Loading what="the messages" />}
      {outbox.data?.items.length === 0 && (
        <Empty>No messages{status || channel ? " like these" : " yet"}.</Empty>
      )}
      {outbox.data && outbox.data.items.length > 0 && (
        <Table
          label="Messages to patients"
          columns={["About", "To", "Channel", "Status", "Created"]}
        >
          {outbox.data.items.map((entry) => (
            <Row key={entry.id}>
              <Cell label="About">{ABOUT[entry.template]}</Cell>
              <Cell label="To">{entry.recipient}</Cell>
              <Cell label="Channel">
                {CHANNELS[entry.channel]}
                {entry.fallbackOf && (
                  <span className="block text-sm text-ink-soft">
                    Instead of WhatsApp
                  </span>
                )}
              </Cell>
              <Cell label="Status">
                <Tag tone={TONE[entry.status]}>{STATUSES[entry.status]}</Tag>
                {entry.lastError && (
                  <span className="block text-sm text-ink-soft">
                    {entry.lastError}
                  </span>
                )}
                {entry.attempts > 1 && (
                  <span className="block text-sm text-ink-soft">
                    {entry.attempts} attempts
                  </span>
                )}
              </Cell>
              <Cell label="Created">{formatMoment(entry.createdAt, zone)}</Cell>
            </Row>
          ))}
        </Table>
      )}
      {outbox.data && outbox.data.totalPages > 1 && (
        <div className="flex items-center gap-3">
          <Button
            look="quiet"
            disabled={page === 0}
            onClick={() => setPage(page - 1)}
          >
            Newer
          </Button>
          <span>
            Page {page + 1} of {outbox.data.totalPages}
          </span>
          <Button
            look="quiet"
            disabled={page + 1 >= outbox.data.totalPages}
            onClick={() => setPage(page + 1)}
          >
            Older
          </Button>
        </div>
      )}
    </section>
  );
}

const TELEGRAM_CHECKS: Record<
  NonNullable<TelegramSettings["checkResult"]>,
  string
> = {
  READY: "Ready: Telegram knows the bot and sends its messages to Niva.",
  NOT_READY: "Not ready yet. Check again in a moment.",
  NOT_FOUND: "Telegram doesn't know this bot.",
  KEY_REJECTED:
    "Telegram doesn't know this token any more. Enter it again from BotFather.",
  UNREACHABLE: "Telegram could not be reached. Try again later.",
  NOT_LIVE:
    "Simulated: nothing reaches Telegram. Try the bot in the simulator under Developer tools.",
  NO_WEBHOOK:
    "The bot works, but Niva has no public address, so messages to the bot can't reach it. The platform's operator sets NIVA_WEBHOOK_BASE_URL.",
};

/** The hospital's Telegram bot, for hospital admins. The token is sent, never shown. */
export function TelegramSettingsPanel() {
  const client = useQueryClient();
  const settings = useQuery({
    queryKey: ["telegram"],
    queryFn: () =>
      call<TelegramSettings>(api.GET("/api/v1/messaging/telegram")),
  });
  const save = useMutation({
    mutationFn: (values: FormData) =>
      call<TelegramSettings>(
        api.PUT("/api/v1/messaging/telegram", {
          body: {
            token: String(values.get("token") ?? ""),
            enabled: values.get("enabled") === "on",
          },
        }),
      ),
    onSuccess: (data) => client.setQueryData(["telegram"], data),
  });
  const check = useMutation({
    mutationFn: () =>
      call<TelegramSettings>(api.POST("/api/v1/messaging/telegram/check")),
    onSuccess: (data) => client.setQueryData(["telegram"], data),
  });
  const hospital = useHospital();
  const found = settings.data;
  return (
    <section aria-labelledby="telegram" className="grid max-w-md gap-4">
      <h2 id="telegram">Telegram</h2>
      <ErrorNote error={settings.error} retry={() => void settings.refetch()} />
      {settings.isPending && <Loading what="the Telegram settings" />}
      {found && !found.live && (
        <p
          role="note"
          className="border-l-4 border-iodine bg-iodine-tint px-4 py-2"
        >
          Simulated: nothing reaches Telegram. Replies show up in the simulator
          under Developer tools.
        </p>
      )}
      {found && (
        <>
          <p className="text-ink-soft">
            Patients write to the hospital&apos;s bot and the assistant answers,
            once they agree to its notice. Before it reaches their
            appointments, they share their own number with a button in the
            chat.
          </p>
          {found.username && (
            <p>
              Bot: <strong>@{found.username}</strong>{" "}
              <Tag tone={found.enabled ? "good" : "neutral"}>
                {found.enabled ? "On" : "Off"}
              </Tag>
            </p>
          )}
          <Form
            key={`${found.username}-${found.enabled}`}
            submit="Save Telegram"
            busy={save.isPending}
            error={save.error}
            onSubmit={save.mutate}
          >
            <TextField
              label="Bot token"
              name="token"
              type="password"
              autoComplete="off"
              required
              maxLength={200}
              hint="From BotFather. Niva keeps it encrypted and never shows it again: enter it again to change these settings."
              error={save.error}
            />
            <label className="flex min-h-10 items-center gap-3">
              <input
                type="checkbox"
                name="enabled"
                defaultChecked={found.enabled}
                className="size-5 shrink-0 accent-gentian"
              />
              Answer messages to the bot
            </label>
          </Form>
          {found.username && (
            <div className="grid gap-2">
              <Button
                busy={check.isPending}
                className="justify-self-start"
                onClick={() => check.mutate()}
              >
                Check the bot now
              </Button>
              <ErrorNote error={check.error} />
              {found.checkResult && found.checkedAt && (
                <p role="status">
                  {TELEGRAM_CHECKS[found.checkResult]}{" "}
                  <span className="text-sm text-ink-soft">
                    Checked{" "}
                    {hospital.data
                      ? formatMoment(found.checkedAt, hospital.data.timeZone)
                      : ""}
                    .
                  </span>
                </p>
              )}
            </div>
          )}
        </>
      )}
    </section>
  );
}

type Messenger = "WHATSAPP" | "TELEGRAM";

const SIMULATED_SENDER: Record<Messenger, string> = {
  WHATSAPP: "+919000000001",
  TELEGRAM: "1001",
};

type Line = { key: string; who: "patient" | "hospital"; text: string; at: string };

/**
 * Development only: the admin writes as a patient on WhatsApp or Telegram and reads the assistant's replies. The
 * backend answers 404 when the simulator is off, and then this shows nothing.
 */
export function MessengerSimulator() {
  const [messenger, setMessenger] = useState<Messenger>("WHATSAPP");
  const [sent, setSent] = useState<Line[]>([]);
  const from = SIMULATED_SENDER[messenger];
  const replies = useQuery({
    queryKey: ["simulator", messenger],
    queryFn: () =>
      call<SimulatedReply[]>(
        api.GET("/api/v1/messaging/simulator/replies", {
          params: { query: { messenger, from } },
        }),
      ),
    // Stops only when the simulator is off; a messenger may be switched on in Settings at any time.
    refetchInterval: (query) =>
      query.state.error instanceof ApiError && query.state.error.status === 404
        ? false
        : 2_000,
    retry: false,
  });
  const write = useMutation({
    mutationFn: async (message: { text?: string; sharedPhone?: string }) => {
      const at = new Date().toISOString(); // before the reply, which may come at once
      await call(
        api.POST("/api/v1/messaging/simulator/messages", {
          body: { messenger, from, ...message },
        }),
      );
      return at;
    },
    onSuccess: (at, message) =>
      setSent((lines) => [
        ...lines,
        {
          key: `${messenger}-${lines.length}`,
          who: "patient",
          text: message.text ?? `Shared the number ${message.sharedPhone}`,
          at,
        },
      ]),
  });
  if (replies.error instanceof ApiError && replies.error.status === 404) {
    return null; // off
  }
  const off =
    replies.error instanceof ApiError && replies.error.status === 409;
  const lines = [
    ...sent.filter((line) => line.key.startsWith(messenger)),
    ...(replies.data ?? []).map((reply, index) => ({
      key: `h${index}`,
      who: "hospital" as const,
      text: reply.text,
      at: reply.at,
    })),
  ].sort((a, b) => a.at.localeCompare(b.at));
  const asksForContact = replies.data?.at(-1)?.asksForContact ?? false;
  return (
    <section aria-labelledby="simulator" className="grid max-w-md gap-4">
      <h2 id="simulator">Messaging simulator</h2>
      <p
        role="note"
        className="border-l-4 border-iodine bg-iodine-tint px-4 py-2"
      >
        For trying things out on this computer only: you write as a patient
        with the number or chat {from}. Nothing leaves Niva.
      </p>
      <SelectField
        label="Messenger"
        name="messenger"
        value={messenger}
        onChange={(event) => setMessenger(event.target.value as Messenger)}
      >
        <option value="WHATSAPP">WhatsApp</option>
        <option value="TELEGRAM">Telegram</option>
      </SelectField>
      {off ? (
        <p className="text-ink-soft">
          Switch on {messenger === "WHATSAPP" ? "WhatsApp" : "Telegram"} under
          Settings first.
        </p>
      ) : (
        <>
          <ol aria-label="Simulated chat" className="grid gap-2 empty:hidden">
            {lines.map((line) => (
              <li
                key={line.key}
                className={
                  line.who === "patient"
                    ? "justify-self-end bg-gentian-tint px-3 py-2"
                    : "justify-self-start border border-rule bg-sheet px-3 py-2"
                }
              >
                <span className="sr-only">
                  {line.who === "patient" ? "Patient: " : "Hospital: "}
                </span>
                {line.text}
              </li>
            ))}
          </ol>
          <Form
            key={sent.length}
            submit="Send as the patient"
            busy={write.isPending}
            error={write.error}
            onSubmit={(values) =>
              write.mutate({ text: String(values.get("text") ?? "") })
            }
          >
            <TextField
              label="Message"
              name="text"
              required
              maxLength={2000}
              hint="Try YES to agree, a question, or STOP."
            />
          </Form>
          {messenger === "TELEGRAM" && asksForContact && (
            <Button
              className="justify-self-start"
              busy={write.isPending}
              onClick={() => write.mutate({ sharedPhone: "+919000000001" })}
            >
              Share my number
            </Button>
          )}
        </>
      )}
    </section>
  );
}
