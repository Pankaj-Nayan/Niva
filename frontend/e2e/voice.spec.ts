import { expect, test, type Page } from "@playwright/test";

import { FakeBackend } from "./fake-backend";

const WITH_VOICE = "http://localhost:3101";

type Fake = { heard: (text: string) => void; refuse: () => void; spoken: string[]; listening: () => boolean; lang: () => string };
declare global {
  interface Window {
    fake: Fake;
  }
}

/** The test browser has neither a microphone nor voices. */
async function fakeSpeech(page: Page) {
  await page.addInitScript(() => {
    type Handler = ((event: unknown) => void) | null;
    const active: Recognition[] = [];
    class Recognition {
      lang = "";
      onresult: Handler = null;
      onerror: Handler = null;
      onend: (() => void) | null = null;
      start() {
        active.push(this);
      }
      abort() {
        active.pop();
        setTimeout(() => this.onend?.());
      }
    }
    const spoken: string[] = [];
    const finish = (what: (recognition: Recognition) => void) => {
      const recognition = active.pop();
      if (recognition) {
        what(recognition);
        recognition.onend?.();
      }
    };
    window.fake = {
      heard: (text) => finish((r) => r.onresult?.({ results: [[{ transcript: text }]] })),
      refuse: () => finish((r) => r.onerror?.({ error: "not-allowed" })),
      spoken,
      listening: () => active.length > 0,
      lang: () => active[0]?.lang ?? "",
    };
    Object.defineProperty(window, "webkitSpeechRecognition", { value: Recognition });
    Object.defineProperty(window, "SpeechRecognition", { value: Recognition });
    const voices = [{ lang: "kn-IN", localService: true }, { lang: "en-IN", localService: true }, { lang: "hi-IN", localService: false }];
    Object.defineProperty(window, "SpeechSynthesisUtterance", { value: class { constructor(readonly text: string) {} } });
    Object.defineProperty(window, "speechSynthesis", {
      value: { getVoices: () => voices, speak: ({ text }: { text: string }) => spoken.push(text), cancel: () => spoken.push("(silence)"), addEventListener: () => undefined, removeEventListener: () => undefined },
    });
  });
}

async function open(page: Page, address: string, language: string) {
  await page.goto(address);
  await page.getByRole("button", { name: language }).click();
  await page.locator("main a[href$='/talk']").first().click(); // the start page's own link, not the bar's or the sidebar's
  await page.locator("input[type=tel]").fill("9123456789");
  await page.locator("button[type=submit]").click();
  await page.locator("input[name=code]").fill("123456");
  await page.locator("button[type=submit]").click();
  await expect(page.locator("input[name=code]")).toHaveCount(0);
  await page.locator("button[type=submit]").click(); // agrees to the assistant
}

test("a patient speaks Kannada, checks the text, and hears the answer", async ({ page, context }) => {
  await page.setViewportSize({ width: 360, height: 740 });
  await fakeSpeech(page);
  const backend = new FakeBackend("RECEPTIONIST");
  await backend.attach(context, false);
  await open(page, `${WITH_VOICE}/care/city-general`, "ಕನ್ನಡ");
  await expect(page.getByText("ಆಸ್ಪತ್ರೆಗೆ ಪಠ್ಯ ಮಾತ್ರ ಸಿಗುತ್ತದೆ")).toBeVisible(); // where the recording may go

  await page.getByRole("button", { name: "ಉತ್ತರಗಳನ್ನು ಓದಿ ಹೇಳಿ" }).click();
  await page.getByRole("button", { name: "ಮಾತನಾಡಿ" }).click();
  await expect(page.getByText("ಆಲಿಸುತ್ತಿದ್ದೇವೆ")).toBeVisible();
  expect(await page.evaluate(() => window.fake.lang())).toBe("kn-IN");
  await page.evaluate(() => window.fake.heard("visiting hours"));
  await expect(page.getByLabel("ನಿಮ್ಮ ಸಂದೇಶ")).toHaveValue("visiting hours");
  expect(backend.chat).toEqual([]); // not before the patient sends it
  await page.getByRole("button", { name: "ಕಳುಹಿಸಿ" }).click();
  await expect(page.getByText("From four to six")).toBeVisible();
  expect(backend.chat).toEqual(["visiting hours"]);
  expect(await page.evaluate(() => window.fake.spoken.filter((text) => text !== "(silence)"))).toEqual(["ಉತ್ತರಗಳನ್ನು ಓದಿ ಹೇಳಲಾಗುತ್ತದೆ.", "From four to six"]);
  expect(await page.evaluate(() => document.documentElement.scrollWidth)).toBeLessThanOrEqual(360);
});

test("a refused microphone is explained, typing and leaving the chat stop listening", async ({ page, context }) => {
  await fakeSpeech(page);
  await new FakeBackend("RECEPTIONIST").attach(context, false);
  await open(page, `${WITH_VOICE}/care/city-general`, "English");
  const speak = page.getByRole("button", { name: "Speak" });
  await speak.click();
  await page.evaluate(() => window.fake.refuse());
  await expect(page.getByText("The microphone is not allowed")).toBeVisible();
  await speak.click();
  await page.getByLabel("Your message").fill("I type");
  await expect(speak).toBeVisible();
  expect(await page.evaluate(() => window.fake.listening())).toBe(false);
  await speak.click();
  await page.getByRole("navigation", { name: "Main" }).getByRole("link", { name: "Home" }).click();
  await expect.poll(() => page.evaluate(() => window.fake.listening())).toBe(false);
});

test("an emergency answer is read to its end, although the chat is over", async ({ page, context }) => {
  await fakeSpeech(page);
  await new FakeBackend("RECEPTIONIST").attach(context, false);
  await open(page, `${WITH_VOICE}/care/city-general`, "English");
  await page.getByRole("button", { name: "Read answers aloud" }).click();
  await page.getByLabel("Your message").fill("chest pain");
  await page.getByRole("button", { name: "Send" }).click();
  await expect(page.getByText("Our staff will contact you")).toBeVisible();
  expect(await page.evaluate(() => window.fake.spoken.at(-1))).toBe("Please call 112");
});

test("without a voice on the device, Hindi answers are not read aloud", async ({ page, context }) => {
  await fakeSpeech(page);
  await new FakeBackend("RECEPTIONIST").attach(context, false);
  await open(page, `${WITH_VOICE}/care/city-general`, "हिन्दी");
  await expect(page.getByRole("button", { name: "बोलें" })).toBeVisible();
  await expect(page.getByRole("button", { name: "जवाब बोलकर सुनाएँ" })).toBeHidden();
});

test("a call that can't connect is explained, and the chat goes on", async ({ page, context }) => {
  await fakeSpeech(page);
  const backend = new FakeBackend("RECEPTIONIST");
  backend.callsOffered = true;
  await backend.attach(context, false);
  await open(page, `${WITH_VOICE}/care/city-general`, "English");
  await expect(page.getByText("The recording is not kept")).toBeVisible();

  backend.callAnswer = [503, { detail: "Calls are not available right now." }];
  await page.getByRole("button", { name: "Talk on a call" }).click();
  await expect(page.getByText("Calls are not available right now. Write in the chat instead.")).toBeVisible();
  expect(backend.callsStarted).toBe(1);

  // Nothing answers at the call server's address.
  backend.callAnswer = [200, { url: "ws://127.0.0.1:9", token: "call", simulatedSpeech: true, maxSeconds: 900 }];
  await page.getByRole("button", { name: "Talk on a call" }).click();
  const failed = page.getByText("The call could not connect to the voice service. Try again, or write in the chat.");
  await expect(failed).toBeVisible({ timeout: 20_000 });
  expect(backend.callsStarted).toBe(2);
  // Trying again really tries again
  await page.getByRole("alert").getByRole("button", { name: "Try again" }).click();
  await expect.poll(() => backend.callsStarted).toBe(3);
  await expect(failed).toBeVisible({ timeout: 20_000 });
  await page.getByLabel("Your message").fill("visiting hours");
  await page.getByRole("button", { name: "Send" }).click();
  await expect(page.getByText("From four to six")).toBeVisible();

  const policy = (await page.request.get(`${WITH_VOICE}/care/city-general`)).headers()["content-security-policy"];
  expect(policy).toContain("ws://127.0.0.1:9 http://127.0.0.1:9");
});

test("without the voice option, or when the backend offers none, there is no call", async ({ page, context }) => {
  await fakeSpeech(page);
  const backend = new FakeBackend("RECEPTIONIST");
  backend.callsOffered = true;
  await backend.attach(context, false);
  await open(page, "/care/city-general", "English");
  await expect(page.getByLabel("Your message")).toBeVisible();
  await expect(page.getByRole("button", { name: "Talk on a call" })).toBeHidden();
  expect((await page.request.get("/care/city-general")).headers()["content-security-policy"]).not.toContain("127.0.0.1:9");

  const offline = new FakeBackend("RECEPTIONIST");
  await offline.attach(context, false);
  await open(page, `${WITH_VOICE}/care/city-general`, "English");
  await expect(page.getByRole("button", { name: "Speak" })).toBeVisible();
  await expect(page.getByRole("button", { name: "Talk on a call" })).toBeHidden();
});

test("voice is off by default, and only patient pages may use the microphone", async ({ page, context }) => {
  await fakeSpeech(page);
  await new FakeBackend("RECEPTIONIST").attach(context, false);
  await open(page, "/care/city-general", "English");
  await expect(page.getByLabel("Your message")).toBeVisible();
  await expect(page.getByRole("button", { name: "Speak" })).toBeHidden();
  const policy = async (address: string) => (await page.request.get(address)).headers()["permissions-policy"];
  expect(await policy("/care/city-general")).toContain("microphone=()");
  expect(await policy(`${WITH_VOICE}/login`)).toContain("microphone=()");
  expect(await policy(`${WITH_VOICE}/chat/city-general`)).toContain("microphone=(self)");
  expect(await policy(`${WITH_VOICE}/care/city-general`)).toContain("microphone=(self)");

  // The browser keeps the policy of the page it loaded, so coming from the start page needs a new one.
  await page.goto(WITH_VOICE);
  await page.getByRole("link", { name: "I'm a patient" }).click();
  await page.getByLabel("Hospital code or link").fill("city-general");
  await page.getByRole("button", { name: "Continue" }).click();
  await expect(page.getByRole("link", { name: "Talk to Niva" })).toBeVisible();
  const allowed = () => (document as Document & { featurePolicy?: { allowsFeature: (name: string) => boolean } }).featurePolicy?.allowsFeature("microphone");
  expect(await page.evaluate(allowed)).toBe(true);
});

test("the round button at the top of Talk to Niva starts the same call", async ({ page, context }) => {
  await fakeSpeech(page);
  const backend = new FakeBackend("RECEPTIONIST");
  backend.callsOffered = true;
  await backend.attach(context, false);
  await open(page, `${WITH_VOICE}/care/city-general`, "English");
  await expect(page.getByText("Speak in Kannada, Hindi or English.")).toBeVisible();
  await page.getByRole("button", { name: "Start a call with Niva" }).click();
  await expect.poll(() => backend.callsStarted).toBe(1);
  // Nothing answers at the call server's address in this test: the card explains and offers to try again
  await expect(page.getByText("The call could not connect to the voice service.")).toBeVisible({ timeout: 20_000 });
});
