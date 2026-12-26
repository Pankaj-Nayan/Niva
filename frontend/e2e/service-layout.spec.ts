import { expect, test, type Page } from "@playwright/test";

import { FakeBackend } from "./fake-backend";

const TALK = "/care/city-general/talk";

/** Confirms the phone and agrees to the assistant, as a patient would. */
async function signIn(page: Page) {
  await page.locator("input[type=tel]").fill("9123456789");
  await page.locator("button[type=submit]").click();
  await page.locator("input[name=code]").fill("123456");
  await page.locator("button[type=submit]").click();
  await expect(page.locator("input[name=code]")).toHaveCount(0);
  await page.locator("button[type=submit]").click(); // agrees to the assistant
}

async function box(page: Page, locator: ReturnType<Page["locator"]>) {
  const found = await locator.boundingBox();
  if (!found) throw new Error("not on the page");
  return found;
}

test.describe("on a desktop", () => {
  test.use({ viewport: { width: 1440, height: 900 } });

  test("the page stands in a phone, between what it is for and Things to try", async ({ page, context }) => {
    await new FakeBackend("RECEPTIONIST").attach(context, false);
    await page.goto(TALK);
    const about = page.getByText("Niva answers like the hospital's phone line");
    const phone = page.getByLabel("Mobile number");
    const examples = page.getByRole("heading", { name: "Things to try" });
    await expect(phone).toBeVisible();
    await expect(about).toBeVisible();
    await expect(examples).toBeVisible();
    const [left, middle, right] = [await box(page, about), await box(page, phone), await box(page, examples)];
    expect(left.x + left.width).toBeLessThan(middle.x);
    expect(middle.x + middle.width).toBeLessThan(right.x);
    // The phone has the time at its top
    await expect(page.getByText(/^\d{1,2}:\d{2}$/)).toBeVisible();
    // On My Care and Messages too
    for (const [service, line] of [["my-care", "Your appointments, today's token"], ["messages", "What the hospital sent you about your visits"]] as const) {
      await page.goto(`/care/city-general/${service}`);
      await expect(page.getByText(line)).toBeVisible();
      await expect(page.getByRole("heading", { name: "Things to try" })).toBeVisible();
    }
  });

  test("the examples open one by one, with the mouse or the keyboard", async ({ page, context }) => {
    await new FakeBackend("RECEPTIONIST").attach(context, false);
    await page.goto(TALK);
    await expect(page.getByText("“I'd like to book a check-up tomorrow morning.”")).toBeVisible(); // the first is open
    const urgent = page.getByText("“I have chest pain.”");
    await expect(urgent).toBeHidden();
    await page.getByText("Something urgent", { exact: true }).click();
    await expect(urgent).toBeVisible();
    await expect(page.getByText("Niva stops at once, shows the emergency number 112")).toBeVisible();

    const timings = page.getByText("Ask about timings", { exact: true });
    await timings.focus();
    await page.keyboard.press("Enter");
    await expect(page.getByText("“When is the OPD open?”")).toBeVisible();
    expect(await timings.evaluate((summary) => summary.getBoundingClientRect().height)).toBeGreaterThanOrEqual(44);
  });
});

test.describe("on a phone", () => {
  test.use({ viewport: { width: 390, height: 844 } });

  test("the page comes first, then what it is for and the examples, with no phone drawn around it", async ({ page, context }) => {
    await new FakeBackend("RECEPTIONIST").attach(context, false);
    await page.goto(TALK);
    const phone = await box(page, page.getByLabel("Mobile number"));
    const about = await box(page, page.getByRole("heading", { name: "How this page works" }));
    const examples = await box(page, page.getByRole("heading", { name: "Things to try" }));
    expect(phone.y).toBeLessThan(about.y);
    expect(about.y).toBeLessThan(examples.y);
    await expect(page.getByText(/^\d{1,2}:\d{2}$/)).toBeHidden();
    expect(await page.evaluate(() => document.documentElement.scrollWidth)).toBeLessThanOrEqual(390);
  });
});

test("the examples come in the page's language, with their meaning in English", async ({ page, context }) => {
  await context.addInitScript(() => localStorage.setItem("niva-language", "KANNADA"));
  await new FakeBackend("RECEPTIONIST").attach(context, false);
  await page.goto(TALK);
  await expect(page.getByRole("heading", { name: "ಪ್ರಯತ್ನಿಸಿ ನೋಡಿ" })).toBeVisible();
  await expect(page.getByText("“ನಾಳೆ ಬೆಳಿಗ್ಗೆ ತಪಾಸಣೆಗೆ ಬುಕ್ ಮಾಡಬೇಕು.”")).toBeVisible();
  await expect(page.getByText("I'd like to book a check-up tomorrow morning.")).toHaveAttribute("lang", "en");
  await page.goto("/care/city-general/my-care");
  await expect(page.getByText("ಅಪಾಯಿಂಟ್‌ಮೆಂಟ್ ಬುಕ್ ಮಾಡಿ ಒತ್ತಿ.")).toBeVisible();
});

test("before the phone is confirmed, the call button leads to the phone number", async ({ page, context }) => {
  await new FakeBackend("RECEPTIONIST").attach(context, false);
  await page.goto(TALK);
  await expect(page.getByText("First confirm your phone number below. Then you can call.")).toBeVisible();
  await page.getByRole("button", { name: "Start a call with Niva" }).click();
  await expect(page.getByLabel("Mobile number")).toBeFocused();
});

test("when the server can't be reached, the page says so and Try again loads it", async ({ page, context }) => {
  await new FakeBackend("RECEPTIONIST").attach(context, false);
  let down = true;
  await page.route("http://localhost:8080/api/v1/public/hospitals/city-general", (route) => (down ? route.abort("connectionrefused") : route.fallback()));
  await page.goto(TALK);
  const problem = page.getByRole("alert").filter({ hasText: "Niva can't reach the hospital's server right now." });
  await expect(problem).toBeVisible({ timeout: 15_000 });
  down = false;
  await problem.getByRole("button", { name: "Try again" }).click();
  await expect(page.getByLabel("Mobile number")).toBeVisible();
  await expect(problem).toBeHidden();
});

test("when the chat is offline, the page says so and Try again checks again", async ({ page, context }) => {
  await new FakeBackend("RECEPTIONIST").attach(context, false);
  let down = true;
  await page.route("http://localhost:8080/api/v1/public/hospitals/city-general/session/resume", (route) => (down ? route.abort("connectionrefused") : route.fallback()));
  await page.goto(TALK);
  const problem = page.getByRole("alert").filter({ hasText: "The chat is offline for a moment." });
  await expect(problem).toBeVisible();
  down = false;
  await problem.getByRole("button", { name: "Try again" }).click();
  await expect(page.getByLabel("Mobile number")).toBeVisible();
});

test("a message that could not be sent is sent again with Try again", async ({ page, context }) => {
  const backend = new FakeBackend("RECEPTIONIST");
  await backend.attach(context, false);
  await page.goto(TALK);
  await signIn(page);
  let down = true;
  await page.route("http://localhost:8080/api/v1/patient-chat/messages", (route) => (down ? route.fulfill({ status: 503, json: { detail: "Down" } }) : route.fallback()));
  await page.getByLabel("Your message").fill("visiting hours");
  await page.getByRole("button", { name: "Send" }).click();
  const problem = page.getByRole("alert").filter({ hasText: "That did not work." });
  await expect(problem).toBeVisible({ timeout: 15_000 });
  down = false;
  await problem.getByRole("button", { name: "Try again" }).click();
  await expect(page.getByText("From four to six")).toBeVisible();
});

test("signed in, without calls on this server, the card points to the chat", async ({ page, context }) => {
  await new FakeBackend("RECEPTIONIST").attach(context, false);
  await page.goto(TALK);
  await signIn(page);
  await expect(page.getByText("Write to Niva in the chat below.")).toBeVisible();
  await expect(page.getByRole("button", { name: "Start a call with Niva" })).toHaveCount(0);
});

test("in an emergency the number to call and the staff's answer stay in sight on a phone", async ({ page, context }) => {
  await page.setViewportSize({ width: 390, height: 844 });
  await new FakeBackend("RECEPTIONIST").attach(context, false);
  await page.goto(TALK);
  await signIn(page);
  await page.getByLabel("Your message").fill("chest pain");
  await page.getByRole("button", { name: "Send" }).click();
  const notice = page.getByRole("alert").filter({ hasText: "This may be an emergency" });
  await expect(notice.getByRole("link", { name: "Call 112" })).toBeInViewport();
  await expect(page.getByText("Our staff will contact you")).toBeInViewport();
  await expect(page.getByRole("button", { name: "Start a call with Niva" })).toHaveCount(0);
});

for (const [size, viewport] of [["a phone", { width: 390, height: 844 }], ["a desktop", { width: 1440, height: 900 }]] as const) {
  for (const language of ["ENGLISH", "HINDI", "KANNADA"] as const) {
    test(`on ${size} in ${language}, Niva stands above the call button, the greetings touch neither her nor each other, and the consent is whole`, async ({ page, context }) => {
      await page.setViewportSize(viewport);
      await context.addInitScript((chosen) => localStorage.setItem("niva-language", chosen), language);
      await new FakeBackend("RECEPTIONIST").attach(context, false);
      await page.goto(TALK);
      await page.locator("input[type=tel]").fill("9123456789");
      await page.locator("button[type=submit]").click();
      await page.locator("input[name=code]").fill("123456");
      await page.locator("button[type=submit]").click();
      const consent = page.locator("#chat-consent");
      await expect(consent).toBeVisible();

      const niva = await box(page, page.locator("main figure"));
      expect(niva.width).toBeGreaterThanOrEqual(160);
      const greetings = await page.locator("main span[aria-hidden=true][lang]").all();
      expect(greetings).toHaveLength(3);
      const boxes = [niva, ...(await Promise.all(greetings.map((greeting) => box(page, greeting))))];
      boxes.forEach((one, index) =>
        boxes.slice(index + 1).forEach((other) => {
          const apart = one.x + one.width <= other.x || other.x + other.width <= one.x || one.y + one.height <= other.y || other.y + other.height <= one.y;
          expect(apart).toBe(true);
        }),
      );

      // All of the consent without a second scroll box: only the page scrolls, and both ways on can be reached
      const cut = await consent.evaluate((one) => {
        const found = [];
        for (let box: Element | null = one; box && box.parentElement?.tagName !== "MAIN"; box = box.parentElement) {
          if (box.scrollHeight > box.clientHeight + 1 && getComputedStyle(box).overflowY !== "visible") found.push(box.className);
        }
        return found;
      });
      expect(cut).toEqual([]);
      for (const button of await consent.getByRole("button").all()) {
        await button.scrollIntoViewIfNeeded();
        await expect(button).toBeInViewport({ ratio: 1 });
        expect((await box(page, button)).height).toBeGreaterThanOrEqual(44);
      }
      expect(await page.evaluate(() => document.documentElement.scrollWidth)).toBeLessThanOrEqual(viewport.width);
    });
  }
}
