import { describe, expect, test } from "vitest";

import { DEMO_TEXTS } from "@/features/demo-texts";

describe("the texts of the demo patients", () => {
  test("every language has every text, none of them empty or left in English", () => {
    const flat = (language: keyof typeof DEMO_TEXTS) => {
      const { story, ...rest } = DEMO_TEXTS[language];
      return Object.entries({ ...rest, ...story }).sort(([a], [b]) => a.localeCompare(b));
    };
    const english = flat("ENGLISH");
    for (const language of ["HINDI", "KANNADA"] as const) {
      const texts = flat(language);
      expect(texts.map(([name]) => name)).toEqual(english.map(([name]) => name));
      texts.forEach(([, text], index) => {
        expect(text.trim()).not.toBe("");
        expect(text).not.toBe(english[index]?.[1]);
      });
    }
  });
});
