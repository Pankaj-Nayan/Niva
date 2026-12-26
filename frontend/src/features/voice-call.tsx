"use client";

import { useCallback, useEffect, useRef, useState } from "react";

import { Button } from "@/components/ui";
import { Problem } from "@/features/patient-problem";
import { call as request, type patientApi } from "@/lib/api/client";
import { ApiError } from "@/lib/api/errors";
import type { CallStart, Language } from "@/lib/api/types";
import { readEvent, type AgentState, type CallEvent, type EndReason } from "@/lib/call-events";
import { connectLiveKit, type CallLine, type Connect } from "@/lib/call-line";
import { setNivaSpeaking } from "@/lib/niva-speaking";

const ENGLISH = {
  call: "Talk on a call",
  connecting: "Connecting the call…",
  listening: "Listening. Speak now.",
  thinking: "One moment…",
  speaking: "The assistant is speaking. Speak to interrupt.",
  hangUp: "Hang up",
  keys: "Quick answers",
  yes: "Yes",
  no: "No",
  repeat: "Repeat",
  staff: "Talk to a person",
  privacy: "Your voice is turned into text by the hospital's speech service. The recording is not kept; the conversation is saved as text, like the chat.",
  simulated: "Speech is not set up on this server (no key). Type or tap your answers; the voice is only a tone.",
  hear: "Tap to hear the assistant",
  failed: "The call could not connect to the voice service. Try again, or write in the chat.",
  again: "Try again",
  microphone: "The microphone is not allowed. Allow it in your browser, or write in the chat.",
  unavailable: "Calls are not available right now. Write in the chat instead.",
  limit: "You have called often. Write in the chat instead.",
  ended: "The call has ended. You can go on in the chat.",
  time: "The time for the call was up. You can go on in the chat.",
  silence: "The call ended because we could not hear you. You can go on in the chat.",
};

type CallTexts = typeof ENGLISH;

export const CALL_TEXTS: Record<Language, CallTexts> = {
  ENGLISH,
  HINDI: {
    call: "कॉल पर बात करें",
    connecting: "कॉल जुड़ रही है…",
    listening: "सुन रहे हैं। अब बोलें।",
    thinking: "एक पल…",
    speaking: "सहायक बोल रही है। बीच में बोलकर रोक सकते हैं।",
    hangUp: "कॉल काटें",
    keys: "झटपट जवाब",
    yes: "हाँ",
    no: "नहीं",
    repeat: "फिर से सुनाएँ",
    staff: "किसी व्यक्ति से बात करें",
    privacy: "आपकी आवाज़ अस्पताल की स्पीच सेवा लिखित रूप में बदलती है। रिकॉर्डिंग नहीं रखी जाती; बातचीत चैट की तरह लिखित रूप में सहेजी जाती है।",
    simulated: "इस सर्वर पर स्पीच सेट नहीं है (कुंजी नहीं है)। अपने जवाब लिखें या बटन दबाएँ; आवाज़ केवल एक धुन है।",
    hear: "सहायक को सुनने के लिए दबाएँ",
    failed: "कॉल आवाज़ सेवा से नहीं जुड़ पाई। फिर कोशिश करें, या चैट में लिखें।",
    again: "फिर कोशिश करें",
    microphone: "माइक्रोफ़ोन की अनुमति नहीं है। ब्राउज़र में अनुमति दें, या चैट में लिखें।",
    unavailable: "अभी कॉल उपलब्ध नहीं है। इसके बजाय चैट में लिखें।",
    limit: "आपने कई बार कॉल किया है। इसके बजाय चैट में लिखें।",
    ended: "कॉल समाप्त हो गई। आप चैट में बात जारी रख सकते हैं।",
    time: "कॉल का समय पूरा हो गया। आप चैट में बात जारी रख सकते हैं।",
    silence: "आपकी आवाज़ नहीं आई, इसलिए कॉल समाप्त हो गई। आप चैट में बात जारी रख सकते हैं।",
  },
  KANNADA: {
    call: "ಕರೆಯಲ್ಲಿ ಮಾತನಾಡಿ",
    connecting: "ಕರೆ ಸಂಪರ್ಕಿಸಲಾಗುತ್ತಿದೆ…",
    listening: "ಆಲಿಸುತ್ತಿದ್ದೇವೆ. ಈಗ ಮಾತನಾಡಿ.",
    thinking: "ಒಂದು ಕ್ಷಣ…",
    speaking: "ಸಹಾಯಕಿ ಮಾತನಾಡುತ್ತಿದ್ದಾರೆ. ನಡುವೆ ಮಾತನಾಡಿ ನಿಲ್ಲಿಸಬಹುದು.",
    hangUp: "ಕರೆ ಮುಗಿಸಿ",
    keys: "ತ್ವರಿತ ಉತ್ತರಗಳು",
    yes: "ಹೌದು",
    no: "ಇಲ್ಲ",
    repeat: "ಮತ್ತೆ ಹೇಳಿ",
    staff: "ಒಬ್ಬ ವ್ಯಕ್ತಿಯೊಂದಿಗೆ ಮಾತನಾಡಿ",
    privacy: "ಆಸ್ಪತ್ರೆಯ ಧ್ವನಿ ಸೇವೆ ನಿಮ್ಮ ಮಾತನ್ನು ಪಠ್ಯವಾಗಿ ಬದಲಾಯಿಸುತ್ತದೆ. ಧ್ವನಿಮುದ್ರಣವನ್ನು ಇಡುವುದಿಲ್ಲ; ಸಂಭಾಷಣೆಯನ್ನು ಚಾಟ್‌ನಂತೆ ಪಠ್ಯವಾಗಿ ಉಳಿಸಲಾಗುತ್ತದೆ.",
    simulated: "ಈ ಸರ್ವರ್‌ನಲ್ಲಿ ಧ್ವನಿ ಸೇವೆ ಹೊಂದಿಸಿಲ್ಲ (ಕೀ ಇಲ್ಲ). ನಿಮ್ಮ ಉತ್ತರಗಳನ್ನು ಬರೆಯಿರಿ ಅಥವಾ ಬಟನ್ ಒತ್ತಿ; ಧ್ವನಿ ಕೇವಲ ಒಂದು ನಾದ.",
    hear: "ಸಹಾಯಕಿಯನ್ನು ಕೇಳಲು ಒತ್ತಿ",
    failed: "ಕರೆ ಧ್ವನಿ ಸೇವೆಗೆ ಸಂಪರ್ಕವಾಗಲಿಲ್ಲ. ಮತ್ತೆ ಪ್ರಯತ್ನಿಸಿ, ಅಥವಾ ಚಾಟ್‌ನಲ್ಲಿ ಬರೆಯಿರಿ.",
    again: "ಮತ್ತೆ ಪ್ರಯತ್ನಿಸಿ",
    microphone: "ಮೈಕ್ರೊಫೋನ್‌ಗೆ ಅನುಮತಿ ಇಲ್ಲ. ಬ್ರೌಸರ್‌ನಲ್ಲಿ ಅನುಮತಿ ನೀಡಿ, ಅಥವಾ ಚಾಟ್‌ನಲ್ಲಿ ಬರೆಯಿರಿ.",
    unavailable: "ಈಗ ಕರೆ ಲಭ್ಯವಿಲ್ಲ. ಬದಲಿಗೆ ಚಾಟ್‌ನಲ್ಲಿ ಬರೆಯಿರಿ.",
    limit: "ನೀವು ಹಲವು ಬಾರಿ ಕರೆ ಮಾಡಿದ್ದೀರಿ. ಬದಲಿಗೆ ಚಾಟ್‌ನಲ್ಲಿ ಬರೆಯಿರಿ.",
    ended: "ಕರೆ ಮುಗಿದಿದೆ. ನೀವು ಚಾಟ್‌ನಲ್ಲಿ ಮುಂದುವರಿಸಬಹುದು.",
    time: "ಕರೆಯ ಸಮಯ ಮುಗಿಯಿತು. ನೀವು ಚಾಟ್‌ನಲ್ಲಿ ಮುಂದುವರಿಸಬಹುದು.",
    silence: "ನಿಮ್ಮ ಧ್ವನಿ ಕೇಳಿಸದ ಕಾರಣ ಕರೆ ಮುಗಿದಿದೆ. ನೀವು ಚಾಟ್‌ನಲ್ಲಿ ಮುಂದುವರಿಸಬಹುದು.",
  },
};

type Problem = "failed" | "microphone" | "unavailable" | "limit";
type Key = "yes" | "no" | "repeat" | "staff";
export type Caption = Extract<CallEvent, { type: "caption" }>;

type CallState = {
  phase: "idle" | "connecting" | "live" | "ended";
  agent?: AgentState;
  simulated: boolean;
  audioBlocked: boolean;
  problem?: Problem;
  ended?: EndReason;
};

type Options = {
  api: ReturnType<typeof patientApi>;
  onCaption: (caption: Caption) => void;
  onExpired: () => void;
  connect?: Connect;
};

/** A voice call that carries on the conversation. What is said comes back as captions, which are also the transcript. */
export function useVoiceCall({ api, onCaption, onExpired, connect = connectLiveKit }: Options) {
  const [state, setState] = useState<CallState>({ phase: "idle", simulated: false, audioBlocked: false });
  const line = useRef<CallLine>(undefined);
  const caption = useRef(onCaption);
  useEffect(() => {
    caption.current = onCaption;
  });

  // Niva's figure moves her mouth while the assistant speaks on the call
  const speaking = state.phase === "live" && state.agent === "speaking";
  useEffect(() => {
    setNivaSpeaking("call", speaking);
    return () => setNivaSpeaking("call", false);
  }, [speaking]);

  const handle = useCallback((event: CallEvent) => {
    switch (event.type) {
      case "ready":
        setState((old) => ({ ...old, phase: "live", simulated: event.simulatedSpeech }));
        break;
      case "state":
        setState((old) => ({ ...old, agent: event.state }));
        break;
      case "unheard":
        setState((old) => ({ ...old, simulated: true }));
        break;
      case "caption":
        caption.current(event);
        break;
      case "ended":
        setState((old) => ({ ...old, phase: "ended", ended: event.reason, agent: undefined }));
        void line.current?.hangUp();
        line.current = undefined;
        break;
    }
  }, []);

  const start = useCallback(async () => {
    setState({ phase: "connecting", simulated: false, audioBlocked: false });
    let started: CallStart;
    try {
      started = await request<CallStart>(api.POST("/api/v1/patient-chat/calls"));
    } catch (error) {
      if (error instanceof ApiError && error.status === 401) {
        onExpired();
      }
      const problem: Problem = error instanceof ApiError && error.status === 429 ? "limit" : "unavailable";
      setState({ phase: "idle", simulated: false, audioBlocked: false, problem });
      return;
    }
    try {
      line.current = await connect(started.url, started.token, {
        onMessage: (message) => {
          const event = readEvent(message);
          if (event) {
            handle(event);
          }
        },
        onClosed: () => {
          line.current = undefined;
          setState((old) => (old.phase === "ended" ? old : { ...old, phase: "ended", ended: old.ended ?? "error", agent: undefined }));
        },
        onAudioBlocked: () => setState((old) => ({ ...old, audioBlocked: true })),
      });
      setState((old) => ({ ...old, phase: "live", simulated: old.simulated || started.simulatedSpeech }));
    } catch (error) {
      const blocked = error instanceof DOMException && (error.name === "NotAllowedError" || error.name === "NotFoundError");
      setState({ phase: "idle", simulated: false, audioBlocked: false, problem: blocked ? "microphone" : "failed" });
    }
  }, [api, connect, handle, onExpired]);

  const hangUp = useCallback(async () => {
    const current = line.current;
    line.current = undefined;
    setState((old) => ({ ...old, phase: "ended", ended: "hangup", agent: undefined }));
    if (current) {
      await current.send({ type: "hangup" }).catch(() => undefined);
      await current.hangUp();
    }
  }, []);

  const say = useCallback((text: string) => void line.current?.send({ type: "text", text: text.slice(0, 1000) }), []);
  const press = useCallback((key: Key) => void line.current?.send({ type: "key", key }), []);
  const hear = useCallback(async () => {
    await line.current?.startAudio();
    setState((old) => ({ ...old, audioBlocked: false }));
  }, []);

  // Leaving the page ends the call.
  useEffect(
    () => () => {
      void line.current?.hangUp();
    },
    [],
  );

  const active = state.phase === "connecting" || state.phase === "live";
  return { ...state, active, start, hangUp, say, press, hear };
}

export type VoiceCall = ReturnType<typeof useVoiceCall>;

/** Starts a call, or shows it: what the voice is doing, the quick answers and hanging up. */
export function CallPanel({ call, language }: { call: VoiceCall; language: Language }) {
  const t = CALL_TEXTS[language];
  if (!call.active) {
    const ended = call.phase === "ended" ? (call.ended === "time" ? t.time : call.ended === "silence" ? t.silence : t.ended) : undefined;
    return (
      <div className="grid gap-2">
        {call.problem && <Problem action={call.problem === "failed" || call.problem === "microphone" ? { label: t.again, onClick: () => void call.start() } : undefined}>{t[call.problem]}</Problem>}
        {ended && <p role="status">{ended}</p>}
        <Button className="justify-self-start" onClick={() => void call.start()}>
          {t.call}
        </Button>
        <p className="text-sm text-ink-soft">{t.privacy}</p>
      </div>
    );
  }
  const doing = call.phase === "connecting" ? t.connecting : call.agent ? t[call.agent] : t.listening;
  // Yes and no are under the message field when the assistant asks; during a call they go to the call.
  const keys: Key[] = ["repeat", "staff"];
  return (
    <section aria-label={t.call} className="grid gap-3 rounded-sm border border-accent/40 bg-sheet p-3">
      <p role="status" aria-live="polite" className="font-medium">
        {doing}
      </p>
      {call.simulated && <p className="border-l-4 border-ink-soft/40 pl-3 text-sm">{t.simulated}</p>}
      {call.audioBlocked && (
        <Button look="primary" className="justify-self-start" onClick={() => void call.hear()}>
          {t.hear}
        </Button>
      )}
      {call.phase === "live" && (
        <div role="group" aria-label={t.keys} className="flex flex-wrap gap-2">
          {keys.map((key) => (
            <Button key={key} onClick={() => call.press(key)}>
              {t[key]}
            </Button>
          ))}
        </div>
      )}
      <Button look="danger" className="justify-self-start" onClick={() => void call.hangUp()}>
        {t.hangUp}
      </Button>
    </section>
  );
}
