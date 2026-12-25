/**
 * Speech in the browser. Niva neither receives nor stores audio: the browser gives us text. Many
 * browsers send the recording to their maker for that, which patients are told next to the button.
 */

import { setNivaSpeaking } from "@/lib/niva-speaking";

/** The part of the Web Speech API used here. TypeScript doesn't know it, as not all browsers have it. */
type Recognition = {
  lang: string;
  interimResults: boolean;
  onresult: ((event: { results: ArrayLike<ArrayLike<{ transcript: string }>> }) => void) | null;
  onerror: ((event: { error: string }) => void) | null;
  onend: (() => void) | null;
  start: () => void;
  abort: () => void;
};
type RecognitionWindow = { SpeechRecognition?: new () => Recognition; webkitSpeechRecognition?: new () => Recognition };

export type SpeechProblem = "blocked" | "failed";

const recognitionType = () => {
  const { SpeechRecognition, webkitSpeechRecognition } = window as unknown as RecognitionWindow;
  return SpeechRecognition ?? webkitSpeechRecognition;
};

export const canListen = () => recognitionType() !== undefined;

type Listener = { onText: (text: string) => void; onProblem: (problem: SpeechProblem) => void; onEnd: () => void };

/** Listens until the speaker pauses. Returns a function that stops at once, after which no text arrives. */
export function listen(tag: string, { onText, onProblem, onEnd }: Listener): () => void {
  const Type = recognitionType();
  if (!Type) {
    onProblem("failed");
    onEnd();
    return () => undefined;
  }
  const recognition = new Type();
  let stopped = false;
  recognition.lang = `${tag}-IN`;
  recognition.interimResults = true;
  recognition.onresult = ({ results }) => {
    if (!stopped) {
      onText(Array.from(results, (result) => result[0]?.transcript ?? "").join("").trim());
    }
  };
  recognition.onerror = ({ error }) => {
    if (!stopped) {
      onProblem(error === "not-allowed" || error === "service-not-allowed" ? "blocked" : "failed");
    }
  };
  recognition.onend = onEnd;
  try {
    recognition.start();
  } catch {
    onProblem("failed");
    onEnd();
  }
  return () => {
    stopped = true;
    recognition.abort();
  };
}

/**
 * Only voices on the device. For others the browser would send the text away, and answers contain
 * names and appointments.
 */
const voiceFor = (tag: string) =>
  window.speechSynthesis?.getVoices().find((voice) => voice.localService && voice.lang.toLowerCase().split(/[-_]/)[0] === tag);

export const canSpeak = (tag: string) => voiceFor(tag) !== undefined;

/** The browser loads its voices after the page. */
export function onVoicesChanged(listener: () => void): () => void {
  window.speechSynthesis?.addEventListener("voiceschanged", listener);
  return () => window.speechSynthesis?.removeEventListener("voiceschanged", listener);
}

export function speak(text: string, tag: string) {
  const voice = voiceFor(tag);
  silence();
  if (voice) {
    const utterance = new SpeechSynthesisUtterance(text);
    utterance.voice = voice;
    utterance.lang = voice.lang;
    utterance.onstart = () => setNivaSpeaking("aloud", true);
    utterance.onend = () => setNivaSpeaking("aloud", false);
    utterance.onerror = () => setNivaSpeaking("aloud", false);
    window.speechSynthesis.speak(utterance);
  }
}

export function silence() {
  window.speechSynthesis?.cancel();
  setNivaSpeaking("aloud", false);
}
