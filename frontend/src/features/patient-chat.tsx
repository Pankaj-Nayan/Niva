"use client";

import { useMutation, useQuery } from "@tanstack/react-query";
import { useCallback, useEffect, useRef, useState, type FormEvent, type ReactNode } from "react";

import { LanguageChoice, LANGUAGES } from "@/components/languages";
import { Button, TextField } from "@/components/ui";
import { Bubble, Composer, type Line } from "@/features/chat";
import { MyCare } from "@/features/my-care";
import { MY_CARE_TEXTS } from "@/features/my-care-texts";
import { NOTICE_VERSION, TEXTS } from "@/features/patient-chat-texts";
import { explain, Problem } from "@/features/patient-problem";
import { useVoice, VoiceControls } from "@/features/voice";
import { call, patientApi, publicApi } from "@/lib/api/client";
import { ApiError } from "@/lib/api/errors";
import { rememberLanguage, useDeviceLanguage } from "@/lib/device-language";
import type { ChatSession, Language, PatientChatReply, PublicHospital } from "@/lib/api/types";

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
      <header className="bg-gentian px-4 py-3 text-white">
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
            <Verification slug={slug} language={language} texts={texts} start={texts.startChat} onVerified={setToken} />
          </div>
        ))}
    </main>
  );
}

type VerificationProps = {
  slug: string;
  language: Language;
  texts: Texts;
  /** What the button after the code says. */
  start: string;
  onVerified: (token: string) => void;
};

export function Verification({ slug, language, texts, start, onVerified }: VerificationProps) {
  const path = { slug };
  const request = useMutation({
    mutationFn: async (phone: string) => {
      const { id } = await call<{ id: string }>(publicApi.POST("/api/v1/public/hospitals/{slug}/verifications", { params: { path }, body: { phone, language } }));
      return { id, phone };
    },
  });
  const confirm = useMutation({
    mutationFn: (code: string) => call<{ token: string }>(publicApi.POST("/api/v1/public/hospitals/{slug}/verifications/{id}/confirm", { params: { path: { slug, id: request.data?.id ?? "" } }, body: { code } })),
    onSuccess: ({ token }) => onVerified(token),
  });

  if (!request.data) {
    return (
      <Step
        submit={texts.sendCode}
        busy={request.isPending}
        problem={request.error && explain(request.error, texts, texts.wrongPhone)}
        onSubmit={(values) => request.mutate(String(values.get("phone")))}
      >
        {/* Only here: the conversation keeps the language the code was requested in. */}
        <LanguageChoice label={texts.language} value={language} onChange={rememberLanguage} />
        <p>{texts.intro}</p>
        <TextField key="phone" label={texts.phone} hint={texts.phoneHint} name="phone" type="tel" autoComplete="tel" required maxLength={30} />
      </Step>
    );
  }
  return (
    <Step
      submit={start}
      busy={confirm.isPending}
      problem={confirm.error && explain(confirm.error, texts, texts.wrongCode)}
      onSubmit={(values) => confirm.mutate(String(values.get("code")))}
    >
      <p role="status">
        {texts.codeSent} {request.data.phone}
      </p>
      <TextField key="code" label={texts.code} name="code" inputMode="numeric" autoComplete="one-time-code" pattern="[0-9]{6}" maxLength={6} required autoFocus />
      <Button
        look="quiet"
        className="justify-self-start"
        onClick={() => {
          request.reset();
          confirm.reset();
        }}
      >
        {texts.otherNumber}
      </Button>
    </Step>
  );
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
      <Button type="submit" look="primary" busy={busy} className="justify-self-start">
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
          <button key={page} type="button" aria-current={shown === page ? "page" : undefined} onClick={() => setShown(page)} className="min-h-12 grow px-4 font-medium outline-offset-[-3px] aria-[current]:border-b-4 aria-[current]:border-gentian aria-[current]:text-gentian">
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
  return agreed ? <Conversation {...conversation} /> : <Consent api={api} texts={texts} onAgreed={() => setAgreed(true)} onDeclined={onDeclined} onExpired={() => onRestart("expired")} />;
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
    <div className="grow overflow-y-auto p-4">
      <Step submit={texts.agree} busy={agree.isPending} problem={agree.error && explain(agree.error, texts, texts.failed)} onSubmit={() => agree.mutate()}>
        <p>{texts.consent}</p>
        <p className="font-semibold">{texts.emergency}</p>
      </Step>
      <Button look="quiet" className="mt-4" onClick={onDeclined}>
        {texts.decline}
      </Button>
    </div>
  );
}

type ConversationProps = Omit<AreaProps, "token"> & { api: Api; visible: boolean };

function Conversation({ api, language, texts, voice: voiceEnabled, visible, onRestart }: ConversationProps) {
  const voice = useVoice(language, voiceEnabled);
  const { stop: stopVoice } = voice;
  const [lines, setLines] = useState<Line[]>([]);
  const [draft, setDraft] = useState("");
  const [status, setStatus] = useState<ChatSession["status"]>("ACTIVE");
  const [confirming, setConfirming] = useState(false);
  const [emergency, setEmergency] = useState(false);
  const end = useRef<HTMLDivElement>(null);
  const input = useRef<HTMLInputElement>(null);
  const names = { CALLER: texts.you, ASSISTANT: texts.helper };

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
    end.current?.scrollIntoView({ block: "nearest" });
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
    if (message.trim() && !send.isPending) {
      stopVoice();
      setDraft("");
      send.mutate(message.trim());
    }
  }

  return (
    <>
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
            {send.error && <Problem>{explain(send.error, texts, texts.failed)}</Problem>}
            <Composer language={language} confirming={confirming} busy={send.isPending} draft={draft} onDraft={write} onSend={submit} input={input} label={texts.message} send={texts.send} />
            <VoiceControls voice={voice} language={language} busy={send.isPending} onText={(text) => setDraft([draft.trim(), text].filter(Boolean).join(" ").slice(0, 1000))} />
            <Button
              look="quiet"
              className="justify-self-start"
              busy={finish.isPending}
              disabled={send.isPending}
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

/** In every language: whoever is holding the phone has to understand it. */
function EmergencyNotice({ first }: { first: Language }) {
  const others = (Object.keys(LANGUAGES) as Language[]).filter((language) => language !== first);
  return (
    <div role="alert" className="grid gap-3 border-b-4 border-iodine bg-iodine-tint p-4">
      {[first, ...others].map((language) => (
        <p key={language} lang={LANGUAGES[language].tag} className={language === first ? "text-lg font-semibold" : ""}>
          {TEXTS[language].emergencyNow}
        </p>
      ))}
      <a href="tel:112" className="justify-self-start rounded-sm bg-iodine px-6 py-3 text-xl font-semibold text-white">
        {TEXTS[first].call112}
      </a>
    </div>
  );
}
