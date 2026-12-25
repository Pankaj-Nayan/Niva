import { render, screen } from "@testing-library/react";
import { describe, expect, test } from "vitest";

import { Receptionist } from "@/features/receptionist";
import { RECEPTIONIST_MODEL, shows3d, type Device } from "@/features/receptionist-model";
import { START_TEXTS } from "@/features/start-texts";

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

  test("no model is set until one with a known licence is added", () => {
    expect(RECEPTIONIST_MODEL).toBeNull();
  });

  test("the image has alt text, and screen readers skip the decoration", () => {
    const { container } = render(<Receptionist alt={START_TEXTS.KANNADA.receptionist} />);
    expect(container.querySelector("figure")).toHaveProperty("ariaHidden", "true");
    expect(container.querySelector("img")?.getAttribute("alt")).toBe(START_TEXTS.KANNADA.receptionist);
    expect(container.querySelector("canvas")).toBeNull();
    expect(screen.queryByRole("img")).toBeNull(); // hidden from the accessibility tree
  });
});

test("every language has every text of the start pages", () => {
  const keys = Object.keys(START_TEXTS.ENGLISH).sort();
  for (const texts of Object.values(START_TEXTS)) {
    expect(Object.keys(texts).sort()).toEqual(keys);
    expect(Object.values(texts).every((text) => text.trim().length > 0)).toBe(true);
  }
});
