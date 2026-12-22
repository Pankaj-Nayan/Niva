"use client";

import { useCallback, useEffect, useRef, useState, useSyncExternalStore } from "react";

import { LANGUAGES } from "@/components/languages";
import { Button } from "@/components/ui";
import { Problem } from "@/features/patient-problem";
import type { Language } from "@/lib/api/types";
import { canListen, canSpeak, listen, onVoicesChanged, silence, speak, type SpeechProblem } from "@/lib/speech";

const ENGLISH = {
  speak: "Speak",
  stop: "Stop listening",
  listening: "Listening. Speak now.",
  check: "Check the text before you send it.",
  aloud: "Read answers aloud",
  aloudOn: "Answers are read aloud.",
  privacy: "Your browser turns your speech into text. Its maker may receive the recording for this. The hospital gets only the text.",
  blocked: "The microphone is not allowed. Allow it in your browser, or type your message.",
  failed: "We could not understand that. Try again, or type your message.",
};

const TEXTS: Record<Language, typeof ENGLISH> = {
  ENGLISH,
  HINDI: {
    speak: "बोलें",
    stop: "सुनना बंद करें",
    listening: "सुन रहे हैं। अब बोलें।",
    check: "भेजने से पहले लिखा हुआ जाँच लें।",
    aloud: "जवाब बोलकर सुनाएँ",
    aloudOn: "जवाब बोलकर सुनाए जाएँगे।",
    privacy: "आपका ब्राउज़र आपकी आवाज़ को लिखित रूप में बदलता है। इसके लिए रिकॉर्डिंग ब्राउज़र बनाने वाली कंपनी को जा सकती है। अस्पताल को केवल लिखा हुआ मिलता है।",
    blocked: "माइक्रोफ़ोन की अनुमति नहीं है। ब्राउज़र में अनुमति दें, या अपना संदेश लिखें।",
    failed: "हम समझ नहीं पाए। फिर कोशिश करें, या अपना संदेश लिखें।",
  },
  KANNADA: {
    speak: "ಮಾತನಾಡಿ",
    stop: "ಆಲಿಸುವುದನ್ನು ನಿಲ್ಲಿಸಿ",
    listening: "ಆಲಿಸುತ್ತಿದ್ದೇವೆ. ಈಗ ಮಾತನಾಡಿ.",
    check: "ಕಳುಹಿಸುವ ಮೊದಲು ಪಠ್ಯವನ್ನು ಪರಿಶೀಲಿಸಿ.",
    aloud: "ಉತ್ತರಗಳನ್ನು ಓದಿ ಹೇಳಿ",
    aloudOn: "ಉತ್ತರಗಳನ್ನು ಓದಿ ಹೇಳಲಾಗುತ್ತದೆ.",
    privacy: "ನಿಮ್ಮ ಬ್ರೌಸರ್ ನಿಮ್ಮ ಮಾತನ್ನು ಪಠ್ಯವಾಗಿ ಬದಲಾಯಿಸುತ್ತದೆ. ಇದಕ್ಕಾಗಿ ಧ್ವನಿಮುದ್ರಣ ಬ್ರೌಸರ್ ತಯಾರಕರಿಗೆ ಹೋಗಬಹುದು. ಆಸ್ಪತ್ರೆಗೆ ಪಠ್ಯ ಮಾತ್ರ ಸಿಗುತ್ತದೆ.",
    blocked: "ಮೈಕ್ರೊಫೋನ್‌ಗೆ ಅನುಮತಿ ಇಲ್ಲ. ಬ್ರೌಸರ್‌ನಲ್ಲಿ ಅನುಮತಿ ನೀಡಿ, ಅಥವಾ ನಿಮ್ಮ ಸಂದೇಶವನ್ನು ಬರೆಯಿರಿ.",
    failed: "ನಮಗೆ ಅರ್ಥವಾಗಲಿಲ್ಲ. ಮತ್ತೆ ಪ್ರಯತ್ನಿಸಿ, ಅಥವಾ ನಿಮ್ಮ ಸಂದೇಶವನ್ನು ಬರೆಯಿರಿ.",
  },
};

const never = () => () => undefined;

/** Speaking and listening in one conversation. Without `enabled` it does nothing. */
export function useVoice(language: Language, enabled: boolean) {
  const { tag } = LANGUAGES[language];
  const mayListen = useSyncExternalStore(never, () => enabled && canListen(), () => false);
  const maySpeak = useSyncExternalStore(onVoicesChanged, () => enabled && canSpeak(tag), () => false);
  const [listening, setListening] = useState(false);
  const [heard, setHeard] = useState(false);
  const [aloud, setAloud] = useState(false);
  const [problem, setProblem] = useState<SpeechProblem>();
  const abort = useRef<() => void>(undefined);

  /** Ends both. */
  const stop = useCallback(() => {
    abort.current?.();
    silence();
  }, []);
  useEffect(() => stop, [stop]);

  return {
    mayListen,
    maySpeak,
    listening,
    heard,
    aloud,
    problem,
    stop,
    start(onText: (text: string) => void) {
      silence(); // or it would hear itself
      setProblem(undefined);
      setHeard(false);
      setListening(true);
      abort.current = listen(tag, {
        onText: (text) => {
          setHeard(true);
          onText(text);
        },
        onProblem: setProblem,
        onEnd: () => setListening(false),
      });
    },
    toggleAloud() {
      setAloud(!aloud);
      if (aloud) {
        silence();
      } else {
        speak(TEXTS[language].aloudOn, tag); // iPhones only speak later if the first time follows a tap
      }
    },
    answer(text: string) {
      if (aloud && maySpeak) {
        speak(text, tag);
      }
    },
  };
}

type Voice = ReturnType<typeof useVoice>;

/** What is heard goes into the message field, not to the assistant: the patient checks it first. */
export function VoiceControls({ voice, language, busy, onText }: { voice: Voice; language: Language; busy: boolean; onText: (text: string) => void }) {
  const texts = TEXTS[language];
  if (!voice.mayListen && !voice.maySpeak) {
    return null;
  }
  return (
    <div className="grid gap-2">
      <div className="flex flex-wrap gap-3">
        {voice.mayListen && (
          <Button className="min-h-11" disabled={busy} onClick={() => (voice.listening ? voice.stop() : voice.start(onText))}>
            {voice.listening ? texts.stop : texts.speak}
          </Button>
        )}
        {voice.maySpeak && (
          <Button className="min-h-11 aria-pressed:border-gentian aria-pressed:bg-gentian-tint" aria-pressed={voice.aloud} onClick={voice.toggleAloud}>
            {texts.aloud}
          </Button>
        )}
      </div>
      <p role="status" className="font-medium empty:hidden">
        {voice.listening ? texts.listening : voice.heard && !busy ? texts.check : ""}
      </p>
      {voice.problem && <Problem>{texts[voice.problem]}</Problem>}
      {voice.mayListen && <p className="text-sm text-ink-soft">{texts.privacy}</p>}
    </div>
  );
}
