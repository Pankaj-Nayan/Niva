"use client";

import { useMutation, useQuery } from "@tanstack/react-query";
import { useCallback, useEffect, useRef, useState, type FormEvent, type ReactNode } from "react";

import { LanguageChoice, LANGUAGES } from "@/components/languages";
import { Button } from "@/components/ui";
import { Bubble, Composer, type Line } from "@/features/chat";
import { MyCare } from "@/features/my-care";
import { MY_CARE_TEXTS } from "@/features/my-care-texts";
import { NOTICE_VERSION, TEXTS } from "@/features/patient-chat-texts";
import { explain, Problem } from "@/features/patient-problem";
import { useVoice, VoiceControls } from "@/features/voice";
import { CallPanel, useVoiceCall, type Caption } from "@/features/voice-call";
import { call, deviceApi, patientApi, publicApi } from "@/lib/api/client";
import { ApiError } from "@/lib/api/errors";
import { rememberLanguage, useDeviceLanguage } from "@/lib/device-language";
import type { ChatSession, Language, PatientChatReply, PatientConversation, PublicHospital } from "@/lib/api/types";

type Texts = (typeof TEXTS)[Language];
type Api = ReturnType<typeof patientApi>;

export const usePublicHospital = (slug: string) =>
  useQuery({
    queryKey: ["public-hospital", slug],
    queryFn: () => call<PublicHospital>(publicApi.GET("/api/v1/public/hospitals/{slug}", { params: { path: { slug } } })),
    staleTime: Infinity,
  });

/** The chat on a hospital's own website. Only the language is stored in the browser: closing or reloading the page ends access to the conversation. */
export function PatientChat({ slug, voice }: { slug: string; voice: boolean }) {
  const [token, setToken] = useState<string>();
  const [expired, setExpired] = useState(false);
  const hospital = usePublicHospital(slug);
  const language = useDeviceLanguage() ?? hospital.data?.language ?? "ENGLISH";
  const texts = TEXTS[language];

  const restart = useCallback((because?: "expired") => {
    setToken(undefined);
    setExpired(because === "expired");
  }, []);

  return (
    <main lang={LANGUAGES[language].tag} className="mx-auto flex h-dvh max-w-2xl flex-col bg-sheet">
      <header className="bg-accent px-4 py-3 text-white">
        <h1 className="text-xl">{hospital.data?.name ?? "Niva"}</h1>
        <p className="text-sm">{texts.emergency}</p>
      </header>
      {hospital.isPending && (
        <p role="status" className="p-4 text-ink-soft">
          {texts.loading}
        </p>
      )}
      {hospital.error && (
        <div className="p-4">
          <Problem>{hospital.error instanceof ApiError && hospital.error.status === 404 ? texts.unavailable : texts.failed}</Problem>
        </div>
      )}
      {hospital.data &&
        (token ? (
          <PatientArea key={token} token={token} language={language} texts={texts} voice={voice} onRestart={restart} />
        ) : (
          <div className="grid gap-5 overflow-y-auto p-4">
            {expired && <Problem>{texts.expired}</Problem>}
            <Verification slug={slug} language={language} texts={texts} countryCodes={hospital.data.countryCodes} start={texts.startChat} onVerified={setToken} />
          </div>
        ))}
    </main>
  );
}

type VerificationProps = {
  slug: string;
  language: Language;
  texts: Texts;
  /** Where codes can be sent, such as +91. The first one is preselected. */
  countryCodes: string[];
  /** What the button after the code says. */
  start: string;
  /** Whether the patient may stay signed in. Not in a frame on another website, which gets no cookies. */
  offerRemember?: boolean;
  onVerified: (token: string) => void;
};

type Requested = { id: string; phone: string; resendAt: number };

/** The phone number, then the code sent to it by SMS. */
export function Verification({ slug, language, texts, countryCodes, start, offerRemember = false, onVerified }: VerificationProps) {
  const path = { slug };
  const [code, setCode] = useState("");
  const [remember, setRemember] = useState(false);
  // Kept apart from the request: a new code that fails leaves the last one valid.
  const [requested, setRequested] = useState<Requested>();
  const request = useMutation({
    mutationFn: async (phone: string): Promise<Requested> => {
      const sent = await call<{ id: string; resendAfter: number }>(publicApi.POST("/api/v1/public/hospitals/{slug}/verifications", { params: { path }, body: { phone, language } }));
      return { id: sent.id, phone, resendAt: Date.now() + sent.resendAfter * 1000 };
    },
    onSuccess: (sent) => {
      setRequested(sent);
      setCode("");
    },
  });
  const confirm = useMutation({
    mutationFn: ({ entered, remember }: { entered: string; remember: boolean }) =>
      call<{ token: string }>(deviceApi.POST("/api/v1/public/hospitals/{slug}/verifications/{id}/confirm", { params: { path: { slug, id: requested?.id ?? "" } }, body: { code: entered, remember } })),
    onSuccess: ({ token }) => onVerified(token),
  });
  const submitCode = (entered: string) => confirm.mutate({ entered, remember });
  useWebOtp(requested?.id, (received) => {
    setCode(received);
    submitCode(received);
  });

  if (!requested) {
    return (
      <Step submit={texts.sendCode} busy={request.isPending} problem={request.error && explain(request.error, texts, texts.wrongPhone)} onSubmit={(values) => request.mutate(fullNumber(values, countryCodes))}>
        {/* Only here: the conversation keeps the language the code was requested in. */}
        <LanguageChoice label={texts.language} value={language} onChange={rememberLanguage} />
        <p>{texts.intro}</p>
        <PhoneField texts={texts} countryCodes={countryCodes} />
        {offerRemember && (
          <div>
            <label className="flex min-h-12 items-center gap-3 font-medium">
              <input type="checkbox" name="remember" checked={remember} onChange={(event) => setRemember(event.target.checked)} aria-describedby="remember-hint" className="size-6 accent-accent" />
              {texts.remember}
            </label>
            <p id="remember-hint" className="text-sm text-ink-soft">
              {texts.rememberHint}
            </p>
          </div>
        )}
      </Step>
    );
  }
  return (
    <Step submit={start} busy={confirm.isPending} problem={(confirm.error && explain(confirm.error, texts, texts.wrongCode)) || (request.error && explain(request.error, texts, texts.failed))} onSubmit={() => submitCode(code)}>
      <p role="status">
        {texts.codeSent} <span dir="ltr">{requested.phone}</span>
      </p>
      <div>
        <label htmlFor="code" className="mb-1 block font-medium">
          {texts.code}
        </label>
        <input id="code" name="code" value={code} onChange={(event) => setCode(event.target.value.replace(/\D/g, ""))} inputMode="numeric" autoComplete="one-time-code" pattern="[0-9]{6}" maxLength={6} required autoFocus className="min-h-12 w-40 rounded-lg border border-ink-soft/50 bg-sheet px-3 text-2xl tracking-[0.3em]" />
      </div>
      <div className="flex flex-wrap gap-x-6">
        <Resend at={requested.resendAt} texts={texts} busy={request.isPending} onResend={() => request.mutate(requested.phone)} />
        <Button
          look="quiet"
          className="min-h-12"
          onClick={() => {
            setRequested(undefined);
            request.reset();
            confirm.reset();
          }}
        >
          {texts.changeNumber}
        </Button>
      </div>
    </Step>
  );
}

function PhoneField({ texts, countryCodes }: { texts: Texts; countryCodes: string[] }) {
  const codes = countryCodes.length > 0 ? countryCodes : ["+91"];
  return (
    <div>
      <label htmlFor="phone" className="mb-1 block font-medium">
        {texts.phone}
      </label>
      <div className="flex gap-2" dir="ltr">
        {codes.length > 1 ? (
          <select name="country" aria-label={texts.country} className="min-h-12 rounded-lg border border-ink-soft/50 bg-sheet px-2">
            {codes.map((code) => (
              <option key={code}>{code}</option>
            ))}
          </select>
        ) : (
          <span className="flex min-h-12 items-center rounded-lg border border-ink-soft/50 bg-paper px-3" aria-label={texts.country}>
            {codes[0]}
          </span>
        )}
        <input id="phone" name="phone" type="tel" inputMode="tel" autoComplete="tel-national" required maxLength={30} aria-describedby="phone-hint" className="min-h-12 w-full min-w-0 rounded-lg border border-ink-soft/50 bg-sheet px-3 text-lg" />
      </div>
      <p id="phone-hint" className="mt-1 text-sm text-ink-soft">
        {texts.phoneHint}
      </p>
    </div>
  );
}

/** With the country code, unless the patient typed or pasted one; a leading 0 is a trunk prefix. */
export function fullNumber(values: FormData, countryCodes: string[]): string {
  const typed = String(values.get("phone") ?? "").trim();
  if (typed.startsWith("+")) {
    return typed;
  }
  const country = String(values.get("country") ?? countryCodes[0] ?? "+91");
  return country + typed.replace(/\D/g, "").replace(/^0+/, "");
}

function Resend({ at, texts, busy, onResend }: { at: number; texts: Texts; busy: boolean; onResend: () => void }) {
  const [now, setNow] = useState(() => Date.now());
  const seconds = Math.max(0, Math.ceil((at - now) / 1000));
  useEffect(() => {
    if (seconds > 0) {
      const timer = setTimeout(() => setNow(Date.now()), 1000);
      return () => clearTimeout(timer);
    }
  }, [seconds, now]);
  return seconds > 0 ? (
    <p className="flex min-h-12 items-center text-ink-soft">
      {texts.resendIn} {Math.floor(seconds / 60)}:{String(seconds % 60).padStart(2, "0")}
    </p>
  ) : (
    <Button look="quiet" className="min-h-12" busy={busy} onClick={onResend}>
      {texts.resend}
    </Button>
  );
}

/** Android offers the code from the SMS, which ends with "@host #code" for this site only. */
function useWebOtp(requestId: string | undefined, onCode: (code: string) => void) {
  const latest = useRef(onCode);
  useEffect(() => {
    latest.current = onCode;
  });
  useEffect(() => {
    if (!requestId || typeof window === "undefined" || !("OTPCredential" in window)) {
      return;
    }
    const abort = new AbortController();
    navigator.credentials
      .get({ otp: { transport: ["sms"] }, signal: abort.signal } as CredentialRequestOptions)
      .then((credential) => {
        const code = (credential as { code?: string } | null)?.code;
        if (code && /^\d{6}$/.test(code)) {
          latest.current(code);
        }
      })
      .catch(() => undefined); // dismissed, or typed by hand
    return () => abort.abort();
  }, [requestId]);
}

type StepProps = { submit: string; busy: boolean; problem?: ReactNode; onSubmit: (values: FormData) => void; children: ReactNode };

function Step({ submit, busy, problem, onSubmit, children }: StepProps) {
  function handle(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    onSubmit(new FormData(event.currentTarget));
  }
  return (
    <form onSubmit={handle} className="grid gap-4">
      {children}
      {problem && <Problem>{problem}</Problem>}
      <Button type="submit" look="primary" busy={busy} className="min-h-12 justify-self-start">
        {submit}
      </Button>
    </form>
  );
}

type AreaProps = { token: string; language: Language; texts: Texts; voice: boolean; onRestart: (because?: "expired") => void };

/** What a verified patient can do: chat, or manage appointments directly. Both stay open side by side. */
function PatientArea({ token, language, texts, voice, onRestart }: AreaProps) {
  const [api] = useState(() => patientApi(token));
  const [shown, setShown] = useState<"chat" | "care">("chat");
  const labels = MY_CARE_TEXTS[language];
  const expired = useCallback(() => onRestart("expired"), [onRestart]);
  return (
    <>
      <nav className="flex border-b border-rule">
        {(["chat", "care"] as const).map((page) => (
          <button key={page} type="button" aria-current={shown === page ? "page" : undefined} onClick={() => setShown(page)} className="min-h-12 grow px-4 font-medium outline-offset-[-3px] aria-[current]:border-b-4 aria-[current]:border-accent aria-[current]:text-accent">
            {page === "chat" ? labels.chat : labels.myCare}
          </button>
        ))}
      </nav>
      <div className={shown === "chat" ? "contents" : "hidden"}>
        <Assistant api={api} language={language} texts={texts} voice={voice} visible={shown === "chat"} onRestart={onRestart} onDeclined={() => setShown("care")} />
      </div>
      <div className={shown === "care" ? "grow overflow-y-auto p-4" : "hidden"}>
        <MyCare api={api} language={language} visible={shown === "care"} onExpired={expired} />
      </div>
    </>
  );
}

type AssistantProps = ConversationProps & { onDeclined: () => void };

/** The conversation, once the patient has agreed to it. Keep it mounted: its messages exist only here. */
export function Assistant({ onDeclined, ...conversation }: AssistantProps) {
  const [agreed, setAgreed] = useState(false);
  const { api, texts, onRestart } = conversation;
  // A remembered phone goes on with its conversation after the page was closed.
  const [key] = useState(() => crypto.randomUUID());
  const earlier = useQuery({
    queryKey: ["patient-conversation", key],
    queryFn: () => call<PatientConversation>(api.GET("/api/v1/patient-chat/conversation")),
    staleTime: Infinity,
    gcTime: 0,
    retry: false,
  });
  if (earlier.isPending) {
    return (
      <>
        {conversation.hero?.({ kind: "none" })}
        <p role="status" className="p-4 text-ink-soft">
          {texts.loading}
        </p>
      </>
    );
  }
  return agreed || earlier.data?.agreed ? (
    <Conversation {...conversation} earlier={earlier.data} />
  ) : (
    <>
      {conversation.hero?.({ kind: "first", before: "consent", target: "chat-consent" })}
      <Consent api={api} texts={texts} onAgreed={() => setAgreed(true)} onDeclined={onDeclined} onExpired={() => onRestart("expired")} />
    </>
  );
}

type ConsentProps = { api: Api; texts: Texts; onAgreed: () => void; onDeclined: () => void; onExpired: () => void };

/** The backend passes nothing on to the assistant before this. */
function Consent({ api, texts, onAgreed, onDeclined, onExpired }: ConsentProps) {
  const agree = useMutation({
    mutationFn: () => call(api.POST("/api/v1/patient-chat/consent", { body: { noticeVersion: NOTICE_VERSION } })),
    onSuccess: onAgreed,
    onError: (error) => {
      if (error instanceof ApiError && (error.status === 401 || error.status === 409)) {
        onExpired();
      }
    },
  });
  return (
    <div id="chat-consent" tabIndex={-1} className="grow overflow-y-auto p-4 outline-offset-[-3px]">
      <div className="rounded-2xl border border-white bg-sheet p-5 shadow-card">
        <Step submit={texts.agree} busy={agree.isPending} problem={agree.error && explain(agree.error, texts, texts.failed)} onSubmit={() => agree.mutate()}>
          <p>{texts.consent}</p>
          <p className="font-semibold text-iodine">{texts.emergency}</p>
        </Step>
        <Button look="quiet" className="mt-3 text-left underline" onClick={onDeclined}>
          {texts.decline}
        </Button>
      </div>
    </div>
  );
}

/**
 * What the call button above the chat can do now: call, take the patient to what is still needed first (the
 * element with id `target`), show that a call is under way, or nothing but writing.
 */
export type CallChoice =
  | { kind: "call"; start: () => void }
  | { kind: "first"; before: "phone" | "consent"; target: string }
  | { kind: "busy" }
  | { kind: "write" }
  | { kind: "none" };

type ConversationProps = Omit<AreaProps, "token"> & {
  api: Api;
  visible: boolean;
  earlier?: PatientConversation;
  /** Shown above the chat, given what a call button can do; `compact` once there are messages, which need the room. */
  hero?: (choice: CallChoice, compact?: boolean) => ReactNode;
};

function Conversation({ api, language, texts, voice: voiceEnabled, visible, earlier, onRestart, hero }: ConversationProps) {
  const voice = useVoice(language, voiceEnabled);
  const { stop: stopVoice } = voice;
  const [lines, setLines] = useState<Line[]>(() => earlier?.messages ?? []);
  const [draft, setDraft] = useState("");
  const [status, setStatus] = useState<ChatSession["status"]>(earlier?.status ?? "ACTIVE");
  const [confirming, setConfirming] = useState(false);
  const [emergency, setEmergency] = useState(false);
  const end = useRef<HTMLDivElement>(null);
  const input = useRef<HTMLInputElement>(null);
  const names = { CALLER: texts.you, ASSISTANT: texts.helper };
  const hear = useCallback((caption: Caption) => {
    if (caption.role === "patient") {
      setLines((old) => [...old, { author: "CALLER", content: caption.text }]);
      return;
    }
    setLines((old) => [...old, { author: "ASSISTANT", content: caption.text }]);
    setConfirming(caption.awaitingConfirmation);
    setStatus(caption.status);
    setEmergency((old) => old || caption.emergency);
  }, []);
  const voiceCall = useVoiceCall({ api, onCaption: hear, onExpired: () => onRestart("expired") });

  const send = useMutation({
    mutationFn: (message: string) => call<PatientChatReply>(api.POST("/api/v1/patient-chat/messages", { body: { message } })),
    onSuccess: (reply, message) => {
      setLines((old) => [...old, { author: "CALLER", content: message }, { author: "ASSISTANT", content: reply.reply, source: reply.source }]);
      setConfirming(reply.awaitingConfirmation);
      setStatus(reply.status);
      setEmergency((old) => old || reply.emergency);
      if (visible) {
        voice.answer(reply.reply);
      }
    },
    onError: (error, message) => {
      if (error instanceof ApiError && error.status === 401) {
        onRestart("expired");
      } else if (error instanceof ApiError && error.status === 409) {
        setStatus("ENDED");
      } else {
        setDraft((current) => current || message); // so it can be sent again
      }
    },
    onSettled: () => input.current?.focus(),
  });
  // Whether or not the server hears of it, the patient is done.
  const finish = useMutation({ mutationFn: () => call(api.POST("/api/v1/patient-chat/end")), onSettled: () => setStatus("ENDED") });

  useEffect(() => {
    // Not returned: newer browsers give back a promise, which React would take for a cleanup function.
    if (lines.length > 0 || send.isPending) {
      end.current?.scrollIntoView({ block: "nearest" });
    }
  }, [lines, send.isPending]);

  // Not when the status changes: the last answer, perhaps about an emergency, must be heard to its end.
  useEffect(() => {
    if (!visible) {
      stopVoice();
    }
  }, [visible, stopVoice]);

  function write(text: string) {
    stopVoice(); // typing wins over what is still being heard
    setDraft(text);
  }
  function submit(message: string) {
    if (message.trim() && voiceCall.active) {
      setDraft(""); // the call answers, and its captions show both
      voiceCall.say(message.trim());
    } else if (message.trim() && !send.isPending) {
      stopVoice();
      setDraft("");
      send.mutate(message.trim());
    }
  }

  const calls = voiceEnabled && Boolean(earlier?.calls);
  const choice: CallChoice = status !== "ACTIVE" ? { kind: "none" } : !calls ? { kind: "write" } : voiceCall.active ? { kind: "busy" } : { kind: "call", start: () => void voiceCall.start() };
  const failedToSend = send.error && !(send.error instanceof ApiError && (send.error.status === 400 || send.error.status === 429));

  return (
    <>
      {/* In an emergency the number to call and the staff's answer need the room */}
      {!emergency && hero?.(choice, lines.length > 0 || send.isPending)}
      {emergency && <EmergencyNotice first={language} />}
      <div role="log" aria-label={texts.messages} tabIndex={0} className="grow overflow-y-auto p-4 outline-offset-[-3px]">
        <p className="mb-4 text-ink-soft">{texts.assistant}</p>
        {lines.map((line, index) => (
          <Bubble key={index} {...line} names={names} sourceLabel={texts.source} />
        ))}
        {send.isPending && (
          <>
            <Bubble author="CALLER" content={send.variables} names={names} />
            <p role="status" className="text-ink-soft">
              {texts.working}
            </p>
          </>
        )}
        <div ref={end} />
      </div>
      <div className="grid gap-3 border-t border-rule p-4">
        {status === "ACTIVE" ? (
          <>
            {send.error && <Problem action={failedToSend && draft.trim() ? { label: texts.retry, onClick: () => submit(draft) } : undefined}>{explain(send.error, texts, texts.failed)}</Problem>}
            {calls && <CallPanel call={voiceCall} language={language} />}
            <Composer language={language} confirming={confirming} busy={send.isPending} draft={draft} onDraft={write} onSend={submit} input={input} label={texts.message} send={texts.send} />
            {!voiceCall.active && (
              <VoiceControls voice={voice} language={language} busy={send.isPending} onText={(text) => setDraft([draft.trim(), text].filter(Boolean).join(" ").slice(0, 1000))} />
            )}
            <Button
              look="quiet"
              className="justify-self-start"
              busy={finish.isPending}
              disabled={send.isPending || voiceCall.active}
              onClick={() => {
                stopVoice();
                finish.mutate();
              }}
            >
              {texts.end}
            </Button>
          </>
        ) : (
          <>
            <p role="status">{status === "HANDOFF" ? texts.handoff : texts.ended}</p>
            <Button className="justify-self-start" onClick={() => onRestart()}>
              {texts.again}
            </Button>
          </>
        )}
      </div>
    </>
  );
}

/**
 * In every language: whoever is holding the phone has to understand it. The number to call comes right after the
 * first sentence. The patient was typing further down, so the page goes to the notice when it appears, after the
 * chat has scrolled to its last message.
 */
function EmergencyNotice({ first }: { first: Language }) {
  const others = (Object.keys(LANGUAGES) as Language[]).filter((language) => language !== first);
  const notice = useRef<HTMLDivElement>(null);
  useEffect(() => {
    const frame = requestAnimationFrame(() => void notice.current?.scrollIntoView({ block: "start" }));
    return () => cancelAnimationFrame(frame);
  }, []);
  return (
    <div ref={notice} role="alert" className="grid shrink-0 gap-3 border-b-4 border-iodine bg-iodine-tint p-4">
      <p lang={LANGUAGES[first].tag} className="text-lg font-semibold">
        {TEXTS[first].emergencyNow}
      </p>
      <a href="tel:112" className="justify-self-start rounded-xl bg-iodine px-6 py-3 text-xl font-semibold text-white hover:bg-[#7a340a]">
        {TEXTS[first].call112}
      </a>
      {others.map((language) => (
        <p key={language} lang={LANGUAGES[language].tag} className="text-[0.9375rem]">
          {TEXTS[language].emergencyNow}
        </p>
      ))}
    </div>
  );
}
