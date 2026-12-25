import { beforeEach, describe, expect, test, vi } from "vitest";

import { isNivaSpeaking } from "@/lib/niva-speaking";
import { canListen, canSpeak, listen, silence, speak } from "@/lib/speech";

class FakeRecognition {
  static last: FakeRecognition;
  lang = "";
  onresult?: (event: unknown) => void;
  onerror?: (event: unknown) => void;
  onend?: () => void;
  start = vi.fn();
  abort = vi.fn();
  constructor() {
    FakeRecognition.last = this;
  }
}

describe("listening", () => {
  const listener = { onText: vi.fn(), onProblem: vi.fn(), onEnd: vi.fn() };
  beforeEach(() => {
    vi.clearAllMocks();
    vi.stubGlobal("webkitSpeechRecognition", FakeRecognition);
  });

  test("gives the text heard so far, in the patient's language", () => {
    listen("kn", listener);
    expect(FakeRecognition.last.lang).toBe("kn-IN");
    FakeRecognition.last.onresult?.({ results: [[{ transcript: "ನಾಳೆ " }], [{ transcript: "ಹತ್ತು ಗಂಟೆ" }]] });
    expect(listener.onText).toHaveBeenCalledWith("ನಾಳೆ ಹತ್ತು ಗಂಟೆ");
  });
  test("nothing arrives after it was stopped", () => {
    listen("en", listener)();
    expect(FakeRecognition.last.abort).toHaveBeenCalled();
    FakeRecognition.last.onresult?.({ results: [[{ transcript: "late" }]] });
    FakeRecognition.last.onerror?.({ error: "aborted" });
    expect(listener.onText).not.toHaveBeenCalled();
    expect(listener.onProblem).not.toHaveBeenCalled();
  });
  test.each([
    ["not-allowed", "blocked"],
    ["service-not-allowed", "blocked"],
    ["no-speech", "failed"],
    ["language-not-supported", "failed"],
  ])("%s is reported as %s", (error, problem) => {
    listen("hi", listener);
    FakeRecognition.last.onerror?.({ error });
    expect(listener.onProblem).toHaveBeenCalledWith(problem);
  });
  test("a browser without it says so", () => {
    vi.stubGlobal("webkitSpeechRecognition", undefined);
    expect(canListen()).toBe(false);
    listen("en", listener);
    expect(listener.onProblem).toHaveBeenCalledWith("failed");
    expect(listener.onEnd).toHaveBeenCalled();
  });
});

describe("speaking", () => {
  const synthesis = { getVoices: vi.fn(), speak: vi.fn(), cancel: vi.fn() };
  beforeEach(() => {
    vi.clearAllMocks();
    vi.stubGlobal("speechSynthesis", synthesis);
    vi.stubGlobal("SpeechSynthesisUtterance", class { constructor(readonly text: string) {} });
  });

  test("uses a voice on the device, never one that sends the text away", () => {
    synthesis.getVoices.mockReturnValue([
      { lang: "hi-IN", localService: false },
      { lang: "kn_IN", localService: true },
    ]);
    expect(canSpeak("kn")).toBe(true);
    expect(canSpeak("hi")).toBe(false);
    speak("आपका अपॉइंटमेंट", "hi");
    expect(synthesis.speak).not.toHaveBeenCalled();
    speak("ನಮಸ್ಕಾರ", "kn");
    expect(synthesis.speak).toHaveBeenCalledWith(expect.objectContaining({ text: "ನಮಸ್ಕಾರ", lang: "kn_IN" }));
  });

  test("Niva's mouth moves while an answer is read aloud", () => {
    synthesis.getVoices.mockReturnValue([{ lang: "en-IN", localService: true }]);
    speak("Your visit is on Monday", "en");
    const utterance = synthesis.speak.mock.calls[0]?.[0] as { onstart: () => void; onend: () => void };
    utterance.onstart();
    expect(isNivaSpeaking()).toBe(true);
    utterance.onend();
    expect(isNivaSpeaking()).toBe(false);
    utterance.onstart();
    silence();
    expect(isNivaSpeaking()).toBe(false);
  });
});
