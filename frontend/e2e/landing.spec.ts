import { expect, test, type Page } from "@playwright/test";

import { FakeBackend } from "./fake-backend";

const LANGUAGES = [
  { button: "English", lang: "en", welcome: "Welcome to Niva", visiting: "Who is visiting today?", patient: "I'm a patient", staff: "I'm hospital staff", sign: "Only approved answers", emergency: "In an emergency, call 112." },
  { button: "ಕನ್ನಡ", lang: "kn", welcome: "Niva ಗೆ ಸುಸ್ವಾಗತ", visiting: "ಇಂದು ಯಾರು ಬಂದಿದ್ದೀರಿ?", patient: "ನಾನು ರೋಗಿ", staff: "ನಾನು ಆಸ್ಪತ್ರೆ ಸಿಬ್ಬಂದಿ", sign: "ಅನುಮೋದಿತ ಉತ್ತರಗಳು ಮಾತ್ರ", emergency: "ತುರ್ತು ಸಂದರ್ಭದಲ್ಲಿ 112ಕ್ಕೆ ಕರೆ ಮಾಡಿ." },
  { button: "हिन्दी", lang: "hi", welcome: "Niva में आपका स्वागत है", visiting: "आज कौन आया है?", patient: "मैं मरीज़ हूँ", staff: "मैं अस्पताल का स्टाफ हूँ", sign: "सिर्फ़ मंज़ूर जवाब", emergency: "आपातकाल में 112 पर कॉल करें।" },
];

async function heights(page: Page, selector: string) {
  return page.locator(selector).evaluateAll((elements) => elements.map((element) => element.getBoundingClientRect().height));
}

test.describe("the entrance at 390px", () => {
  test.use({ viewport: { width: 390, height: 844 } });

  for (const language of LANGUAGES) {
    test(`welcomes visitors in ${language.button} and leads to both logins`, async ({ page, context }) => {
      await new FakeBackend("RECEPTIONIST").attach(context, false);
      await page.goto("/");
      await page.getByRole("button", { name: language.button }).click();
      await expect(page.getByRole("button", { name: language.button })).toHaveAttribute("aria-pressed", "true");
      await expect(page.locator("div:has(> main)")).toHaveAttribute("lang", language.lang);

      // Headings in order: one h1, then the h2s, the signs as h3s
      await expect(page.getByRole("heading", { level: 1 })).toHaveText(language.welcome);
      expect(await page.locator("h1, h2, h3").evaluateAll((all) => all.map((h) => h.tagName))).toEqual(["H1", "H2", "H2", "H3", "H3", "H3"]);
      await expect(page.getByRole("heading", { level: 2, name: language.visiting })).toBeVisible();
      await expect(page.getByRole("heading", { level: 3, name: language.sign })).toBeVisible();
      await expect(page.getByRole("link", { name: language.emergency })).toHaveAttribute("href", "tel:112");

      // The receptionist: alt text, but decoration for screen readers; no 3D without a model
      await expect(page.locator("figure img")).toHaveAttribute("alt", /Niva/);
      await expect(page.locator("figure")).toHaveAttribute("aria-hidden", "true");
      await expect(page.locator("canvas")).toHaveCount(0);

      // Mobile: one column, touch targets of at least 44px
      expect(await page.evaluate(() => document.documentElement.scrollWidth)).toBeLessThanOrEqual(390);
      const patient = await page.getByRole("link", { name: language.patient }).boundingBox();
      const staff = await page.getByRole("link", { name: language.staff }).boundingBox();
      expect(staff!.y).toBeGreaterThan(patient!.y + patient!.height); // stacked
      expect(Math.min(...(await heights(page, "main a, header a, header button")))).toBeGreaterThanOrEqual(44);

      await page.getByRole("link", { name: language.staff }).click();
      await expect(page).toHaveURL("/login");
      await expect(page.getByRole("heading", { name: "Log in" })).toBeVisible();
      await page.goBack();
      await page.getByRole("link", { name: language.patient }).click();
      await expect(page).toHaveURL("/care");
    });
  }

  test("no doors open when motion is reduced", async ({ page, context }) => {
    await new FakeBackend("RECEPTIONIST").attach(context, false);
    await page.emulateMedia({ reducedMotion: "reduce" });
    await page.goto("/");
    await expect(page.locator(".entrance-doors")).toBeHidden();
    await page.emulateMedia({ reducedMotion: "no-preference" });
    await page.reload();
    await expect(page.locator(".entrance-doors")).toHaveCSS("pointer-events", "none"); // never in the way of a click
  });
});

test("on a desktop, Niva stands beside the doors, and the staff login has the same look", async ({ page, context }) => {
  await new FakeBackend("RECEPTIONIST").attach(context, false);
  await page.setViewportSize({ width: 1440, height: 900 });
  await page.goto("/");
  const niva = await page.locator("figure").boundingBox();
  const patient = await page.getByRole("link", { name: "I'm a patient" }).boundingBox();
  const staff = await page.getByRole("link", { name: "I'm hospital staff" }).boundingBox();
  expect(niva!.x).toBeGreaterThan(staff!.x + staff!.width);
  expect(staff!.y).toBeCloseTo(patient!.y, 0); // side by side
  const background = await page.locator("main").evaluate((main) => getComputedStyle(main.parentElement!).backgroundColor);

  await page.goto("/login");
  expect(await page.locator("main").evaluate((main) => getComputedStyle(main.parentElement!).backgroundColor)).toBe(background);
  await expect(page.locator("main .glass")).toBeVisible();
  await page.getByRole("link", { name: "Niva" }).click();
  await expect(page).toHaveURL("/");
});
