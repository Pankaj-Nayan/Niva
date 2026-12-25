import { render, screen } from "@testing-library/react";
import { describe, expect, test } from "vitest";

import { Receptionist } from "@/features/receptionist";
import { RECEPTIONIST_MODEL, RECEPTIONIST_STILL, shows3d, type Device } from "@/features/receptionist-model";
import { START_TEXTS } from "@/features/start-texts";
import { CARE_TEXTS } from "@/features/care-texts";

const CAPABLE: Device = { webgl: true, reducedMotion: false, slowNetwork: false, lowEnd: false };

describe("the 3D receptionist", () => {
  test("loads only with a model and a device that can show it", () => {
    expect(shows3d("/avatar/niva.vrm", CAPABLE)).toBe(true);
    expect(shows3d(null, CAPABLE)).toBe(false);
  });

  test.each<keyof Device>(["reducedMotion", "slowNetwork", "lowEnd"])("is not loaded with %s", (limit) => {
    expect(shows3d("/avatar/niva.vrm", { ...CAPABLE, [limit]: true })).toBe(false);
  });

  test("is not loaded without WebGL", () => {
    expect(shows3d("/avatar/niva.vrm", { ...CAPABLE, webgl: false })).toBe(false);
  });

  test("the model is pixiv's sample, served with Niva", () => {
    expect(RECEPTIONIST_MODEL).toBe("/avatar/niva.vrm");
  });

  test("the still has alt text; the canvas is decoration for screen readers and waits for the page to be idle", () => {
    render(<Receptionist alt={START_TEXTS.KANNADA.receptionist} />);
    expect(screen.getByRole("img", { name: START_TEXTS.KANNADA.receptionist }).getAttribute("src")).toBe(RECEPTIONIST_STILL);
    const canvas = document.querySelector("canvas");
    expect(canvas?.getAttribute("aria-hidden")).toBe("true");
    expect(canvas?.hasAttribute("data-live")).toBe(false); // jsdom has no WebGL: the still stays
  });

  test("the small figure on Talk to Niva is the same still, with its own alt text", () => {
    render(<Receptionist alt={CARE_TEXTS.HINDI.receptionist} size="small" />);
    expect(screen.getByRole("img", { name: CARE_TEXTS.HINDI.receptionist }).getAttribute("src")).toBe(RECEPTIONIST_STILL);
  });
});

test("every language has every text of the start pages", () => {
  const keys = Object.keys(START_TEXTS.ENGLISH).sort();
  for (const texts of Object.values(START_TEXTS)) {
    expect(Object.keys(texts).sort()).toEqual(keys);
    expect(Object.values(texts).every((text) => text.trim().length > 0)).toBe(true);
  }
});
