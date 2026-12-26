import { describe, expect, test } from "vitest";

import { MY_CARE_TEXTS } from "@/features/my-care-texts";
import { SERVICE_TEXTS, type StageService } from "@/features/service-texts";
import { CALL_TEXTS } from "@/features/voice-call";
import type { Language } from "@/lib/api/types";

const LANGUAGES: Language[] = ["ENGLISH", "HINDI", "KANNADA"];
const SERVICES: StageService[] = ["talk", "my-care", "messages"];

describe("the texts around the patient's phone", () => {
  test("every language has every text, none of them empty", () => {
    const keys = Object.keys(SERVICE_TEXTS.ENGLISH).sort();
    for (const language of LANGUAGES) {
      const texts = SERVICE_TEXTS[language];
      expect(Object.keys(texts).sort()).toEqual(keys);
      for (const value of Object.values(texts)) {
        if (typeof value === "string") expect(value.trim()).not.toBe("");
      }
    }
  });

  test("every language has the same examples, step for step, on each page", () => {
    for (const service of SERVICES) {
      const english = SERVICE_TEXTS.ENGLISH.scripts[service];
      expect(english.map((script) => script.title)).toHaveLength(4); // booking, for family, urgent, timings
      for (const language of LANGUAGES) {
        const scripts = SERVICE_TEXTS[language].scripts[service];
        expect(scripts.map((script) => script.steps.length)).toEqual(english.map((script) => script.steps.length));
        expect(scripts.map((script) => script.steps.map((step) => Boolean(step.spoken)))).toEqual(english.map((script) => script.steps.map((step) => Boolean(step.spoken))));
        expect(SERVICE_TEXTS[language].explain[service].length).toBeGreaterThan(0);
      }
    }
  });

  test("what to say in Hindi or Kannada has its meaning in English; English lines need none", () => {
    for (const language of LANGUAGES) {
      for (const service of SERVICES) {
        for (const step of SERVICE_TEXTS[language].scripts[service].flatMap((script) => script.steps)) {
          expect(Boolean(step.meaning)).toBe(language !== "ENGLISH" && Boolean(step.spoken));
        }
      }
    }
  });

  test("the urgent example uses words the assistant treats as an emergency", () => {
    const urgent = (language: Language) => SERVICE_TEXTS[language].scripts.talk[2]!.steps[0]!.say;
    expect(urgent("ENGLISH")).toContain("chest pain");
    expect(urgent("HINDI")).toContain("सीने में दर्द");
    expect(urgent("KANNADA")).toContain("ಎದೆ ನೋವು");
  });

  test("the buttons the examples name are the buttons on the page", () => {
    for (const language of LANGUAGES) {
      const texts = SERVICE_TEXTS[language];
      expect(texts.keysNote).toContain(CALL_TEXTS[language].repeat);
      expect(texts.keysNote).toContain(CALL_TEXTS[language].staff);
      expect(texts.scripts.talk[2]!.steps[1]!.say).toContain(CALL_TEXTS[language].staff);
      const care = texts.scripts["my-care"];
      expect(care[0]!.steps[0]!.say).toContain(MY_CARE_TEXTS[language].book);
      expect(care[0]!.steps[0]!.then).toContain(MY_CARE_TEXTS[language].upcoming);
      expect(care[0]!.steps[1]!.say).toContain(MY_CARE_TEXTS[language].move);
      expect(care[1]!.steps[0]!.say).toContain(MY_CARE_TEXTS[language].family);
      expect(care[1]!.steps[0]!.say).toContain(MY_CARE_TEXTS[language].addFamily);
      expect(care[1]!.steps[1]!.say).toContain(MY_CARE_TEXTS[language].forWhom);
      expect(care[3]!.steps[0]!.say).toContain(MY_CARE_TEXTS[language].token);
    }
  });
});
