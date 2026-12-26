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

      // Headings in order: the question is the h1, the welcome a line above it, then the h2s, the signs as h3s
      await expect(page.getByRole("heading", { level: 1 })).toHaveText(language.visiting);
      await expect(page.getByText(language.welcome, { exact: true })).toBeVisible();
      expect(await page.locator("h1, h2, h3").evaluateAll((all) => all.map((h) => h.tagName))).toEqual(["H1", "H2", "H2", "H3", "H3", "H3"]);
      await expect(page.getByRole("heading", { level: 3, name: language.sign })).toBeVisible();
      await expect(page.getByRole("link", { name: language.emergency })).toHaveAttribute("href", "tel:112");

      // The receptionist: the still in this language for screen readers, the canvas decoration
      await expect(page.getByRole("img", { name: /Niva/ })).toBeVisible();
      await expect(page.locator("figure canvas")).toHaveAttribute("aria-hidden", "true");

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

  test("opens at once, with nothing over the page", async ({ page, context }) => {
    await new FakeBackend("RECEPTIONIST").attach(context, false);
    await page.goto("/");
    await expect(page.getByRole("heading", { level: 1 })).toBeVisible();
    // No doors, veil or other layer that covers the window
    expect(await page.locator("body *").evaluateAll((all) => all.filter((one) => getComputedStyle(one).position === "fixed" && one.getBoundingClientRect().height > innerHeight / 2).length)).toBe(0);
  });
});

test("on a desktop, Niva stands beside the cards, and the staff login has the same look", async ({ page, context }) => {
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

/** Relative luminance as WCAG defines it, of "rgb(…)" colours. */
function luminance(colour: string) {
  const [r, g, b] = (colour.match(/[\d.]+/g) ?? []).slice(0, 3).map((part) => {
    const c = Number(part) / 255;
    return c <= 0.04045 ? c / 12.92 : ((c + 0.055) / 1.055) ** 2.4;
  });
  return 0.2126 * r! + 0.7152 * g! + 0.0722 * b!;
}

test("the end of the headline goes from navy to sky blue on its own line, readable along the whole gradient", async ({ page, context }) => {
  await new FakeBackend("RECEPTIONIST").attach(context, false);
  await page.goto("/");
  const { background, wall, fontSize, lines } = await page.locator("h1 .headline-end").evaluate((end) => {
    const heading = end.parentElement!;
    return {
      background: getComputedStyle(end).backgroundImage,
      wall: getComputedStyle(document.querySelector(".aqua-wall")!).backgroundColor,
      fontSize: parseFloat(getComputedStyle(heading).fontSize),
      lines: end.getBoundingClientRect().top > heading.getBoundingClientRect().top,
    };
  });
  expect(lines).toBe(true);
  expect(fontSize).toBeGreaterThanOrEqual(24); // large text
  const colours = background.match(/rgb\([^)]*\)/g) ?? [];
  expect(colours.length).toBeGreaterThanOrEqual(2);
  for (const colour of colours) {
    expect((luminance(wall) + 0.05) / (luminance(colour) + 0.05)).toBeGreaterThanOrEqual(3);
  }
});

test("cards rise under the pointer, and don't move for visitors who ask for less motion", async ({ page, context }) => {
  await new FakeBackend("RECEPTIONIST").attach(context, false);
  await page.goto("/");
  const card = page.getByRole("link", { name: "I'm a patient" });
  await expect(card).toHaveCSS("translate", "none");
  const shadow = await card.evaluate((one) => getComputedStyle(one).boxShadow);
  await card.hover();
  await expect(card).toHaveCSS("translate", "0px -3px");
  await expect(card).not.toHaveCSS("box-shadow", shadow);
  await page.emulateMedia({ reducedMotion: "reduce" });
  await expect(card).toHaveCSS("translate", "none");
});
