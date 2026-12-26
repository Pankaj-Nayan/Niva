import { expect, test, type Page } from "@playwright/test";

import { FakeBackend } from "./fake-backend";

async function verify(page: Page) {
  await page.getByLabel("Mobile number").fill("9123456789");
  await page.getByRole("button", { name: "Send code" }).click();
  await page.getByLabel("6-digit code").fill("123456");
  await page.getByRole("button", { name: "Continue" }).click();
}

test.describe("patients", () => {
  test.use({ viewport: { width: 360, height: 640 } });

  test("choose WhatsApp for their messages only where the hospital offers it, and stop again", async ({ page, context }) => {
    const backend = new FakeBackend("RECEPTIONIST");
    await backend.attach(context, false);
    await page.goto("/care/city-general/messages");
    await verify(page);
    await expect(page.getByText("The hospital has not sent you any messages yet.")).toBeVisible();
    await expect(page.getByRole("heading", { name: "Get these messages on WhatsApp" })).toHaveCount(0);

    backend.whatsApp.enabled = true;
    await page.reload();
    await verify(page);
    const section = page.getByRole("region", { name: "Get these messages on WhatsApp" });
    await expect(section).toContainText("If WhatsApp can't deliver one, it comes by SMS.");
    await section.getByRole("button", { name: "Send them on WhatsApp" }).click();
    await expect(section.getByRole("status")).toHaveText("You get these messages on WhatsApp.");
    expect(backend.whatsAppOptIn).toBe(true);

    await section.getByRole("button", { name: "Stop WhatsApp messages" }).click();
    await expect(section.getByRole("button", { name: "Send them on WhatsApp" })).toBeVisible();
    expect(backend.whatsAppOptIn).toBe(false);
    expect(await page.evaluate(() => document.documentElement.scrollWidth)).toBeLessThanOrEqual(360);
  });

  test("see the choice in Hindi", async ({ page, context }) => {
    const backend = new FakeBackend("RECEPTIONIST");
    backend.whatsApp.enabled = true;
    await backend.attach(context, false);
    await page.goto("/care/city-general/messages");
    await verify(page);
    await page.getByRole("navigation", { name: "Main" }).getByRole("link", { name: "Home" }).click();
    await page.getByRole("button", { name: "हिन्दी" }).click();
    await page.getByRole("link", { name: /^संदेश/ }).click();
    await expect(page.getByRole("button", { name: "WhatsApp पर भेजें" })).toBeVisible();
  });
});

test("an admin sets the WhatsApp number and checks it; without a key nothing reaches patients", async ({ page, context }) => {
  const backend = new FakeBackend("HOSPITAL_ADMIN");
  await backend.attach(context);
  await page.goto("/settings");
  const whatsApp = page.getByRole("region", { name: "WhatsApp" });
  await expect(whatsApp.getByRole("note")).toHaveText("Key not set: WhatsApp messages are only written to the log, nothing reaches patients.");
  await expect(whatsApp.getByRole("button", { name: "Check the number now" })).toHaveCount(0);

  await whatsApp.getByLabel("Hospital's WhatsApp number").fill("98000");
  await whatsApp.getByRole("button", { name: "Save WhatsApp" }).click();
  await expect(whatsApp.getByText("Give the WhatsApp number with its country code")).toBeVisible();

  await whatsApp.getByLabel("Hospital's WhatsApp number").fill("+91 98000 00000");
  await whatsApp.getByLabel("Send on WhatsApp to patients who opted in").check();
  await whatsApp.getByRole("button", { name: "Save WhatsApp" }).click();
  await expect(whatsApp.getByText("Not checked since the number was set.")).toBeVisible();
  expect(backend.whatsApp).toMatchObject({ number: "+919800000000", enabled: true });

  await whatsApp.getByRole("button", { name: "Check the number now" }).click();
  await expect(whatsApp.getByRole("status")).toContainText("Key not set: messages are only written to the log");

  backend.whatsApp.provider = "LIVE";
  await page.reload();
  await expect(whatsApp.getByRole("note")).toHaveCount(0);
  await whatsApp.getByRole("button", { name: "Check the number now" }).click();
  await expect(whatsApp.getByRole("status")).toContainText("Ready: Twilio lists the number and it can send.");
});

test("the front desk sees what was sent, with shortened numbers, and SMS sent instead of WhatsApp", async ({ page, context }) => {
  const backend = new FakeBackend("RECEPTIONIST");
  const at = new Date().toISOString();
  const message = { template: "APPOINTMENT_BOOKED", recipient: "+91 •••••210", attempts: 1, createdAt: at, sentAt: at, referenceId: "a1" };
  backend.outbox = [
    { ...message, id: "n2", channel: "SMS", status: "SENT", lastError: null, fallbackOf: "n1" },
    { ...message, id: "n1", channel: "WHATSAPP", status: "FAILED", lastError: "Not reachable on WhatsApp; sent by SMS", fallbackOf: null, sentAt: null },
    { ...message, id: "n0", channel: "SMS", status: "PENDING", attempts: 3, template: "APPOINTMENT_REMINDER", lastError: "TwilioException", fallbackOf: null, sentAt: null },
  ];
  await backend.attach(context);
  await page.goto("/appointments");
  await page.getByRole("button", { name: "Messages" }).click();
  await page.getByRole("link", { name: "Sent messages" }).click();
  const rows = page.getByRole("row");
  await expect(rows.filter({ hasText: "Instead of WhatsApp" })).toContainText("+91 •••••210");
  await expect(rows.filter({ hasText: "Not reachable on WhatsApp; sent by SMS" })).toContainText("Failed");
  await expect(rows.filter({ hasText: "Reminder" })).toContainText("3 attempts");
  await expect(page.getByText("+919876543210")).toHaveCount(0);

  await page.getByLabel("Channel").selectOption("WHATSAPP");
  await expect(page.getByRole("row")).toHaveCount(2); // the header and one message
  await page.getByLabel("Status").selectOption("SENT");
  await expect(page.getByText("No messages like these.")).toBeVisible();
});

test("an admin sets the Telegram bot and talks to it as a patient in the simulator", async ({ page, context }) => {
  const backend = new FakeBackend("HOSPITAL_ADMIN");
  await backend.attach(context);
  await page.goto("/settings");
  const telegram = page.getByRole("region", { name: "Telegram" });
  await expect(telegram.getByRole("note")).toHaveText("Simulated: nothing reaches Telegram. Replies show up in the simulator under Developer tools.");

  await telegram.getByLabel("Bot token").fill("not-a-token");
  await telegram.getByRole("button", { name: "Save Telegram" }).click();
  await expect(telegram.getByText("Telegram doesn't know this token. Copy it again from BotFather.")).toBeVisible();

  await page.goto("/dev-tools");
  const simulator = page.getByRole("region", { name: "Messaging simulator" });
  await simulator.getByLabel("Messenger").selectOption("TELEGRAM");
  await expect(simulator.getByText("Switch on Telegram under Settings first.")).toBeVisible();

  await page.goto("/settings");
  await telegram.getByLabel("Bot token").fill(`123456:${"A".repeat(35)}`);
  await telegram.getByLabel("Answer messages to the bot").check();
  await telegram.getByRole("button", { name: "Save Telegram" }).click();
  await expect(telegram.getByText("Bot: @simulated_123456_bot")).toBeVisible();
  await expect(telegram.getByRole("status")).toContainText("Simulated: nothing reaches Telegram.");
  await expect(telegram.getByLabel("Bot token")).toHaveValue(""); // never shown again
  expect(backend.telegramToken).toBe(`123456:${"A".repeat(35)}`);

  await page.getByRole("navigation", { name: "Main" }).getByRole("link", { name: "Developer tools" }).click();
  await simulator.getByLabel("Messenger").selectOption("TELEGRAM");

  const chat = simulator.getByRole("list", { name: "Simulated chat" });
  await simulator.getByLabel("Message").fill("Hello");
  await simulator.getByRole("button", { name: "Send as the patient" }).click();
  await expect(chat).toContainText("It is an AI: it can make mistakes and gives no medical advice.");
  await expect(simulator.getByRole("button", { name: "Share my number" })).toHaveCount(0);

  await simulator.getByLabel("Message").fill("YES");
  await simulator.getByRole("button", { name: "Send as the patient" }).click();
  await expect(chat).toContainText("first share your number with the button below");
  await simulator.getByRole("button", { name: "Share my number" }).click();
  await expect(chat).toContainText("Thank you, your number is confirmed.");
  await expect(simulator.getByRole("button", { name: "Share my number" })).toHaveCount(0);

  await simulator.getByLabel("Message").fill("When are you open?");
  await simulator.getByRole("button", { name: "Send as the patient" }).click();
  await expect(chat.getByRole("listitem").last()).toHaveText("Hospital: We are open from 8 am to 8 pm.");
  await expect(chat.getByRole("listitem").nth(-2)).toHaveText("Patient: When are you open?");
});

test("without the development simulator, developer tools show no simulator", async ({ page, context }) => {
  const backend = new FakeBackend("HOSPITAL_ADMIN");
  backend.simulator = false;
  await backend.attach(context);
  await page.goto("/dev-tools");
  await expect(page.getByRole("heading", { name: "AI tool calls" })).toBeVisible();
  await expect(page.getByRole("heading", { name: "Messaging simulator" })).toHaveCount(0);
});
