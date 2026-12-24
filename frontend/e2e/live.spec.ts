import { expect, test } from "@playwright/test";

import { FakeBackend } from "./fake-backend";

function conversation(id: string, medium: string, messageCount: number) {
  const at = new Date().toISOString();
  return {
    id, channel: "PATIENT", medium, callerPhone: "+919876543210", language: "ENGLISH", status: "ACTIVE", lastIntent: null, handoffReason: null,
    messageCount, startedBy: null, startedAt: at, lastActivityAt: at, endedAt: null, urgency: "NONE", urgencySigns: [], urgencyRaisedAt: null,
    takenOverBy: null as string | null, takenOverAt: null,
  }; // prettier-ignore
}

test("the front desk follows conversations as they happen and takes one over", async ({ page, context }) => {
  const backend = new FakeBackend("RECEPTIONIST");
  backend.live = [conversation("s5", "WHATSAPP", 2), conversation("s6", "WEB", 4)];
  backend.liveMessages = { s5: [{ author: "CALLER", content: "Is the clinic open on Sunday?" }, { author: "ASSISTANT", content: "Yes, until noon." }] };
  await backend.attach(context);
  await page.goto("/appointments");
  await page.getByRole("navigation", { name: "Main" }).getByRole("link", { name: "Live conversations" }).click();

  const list = page.getByRole("navigation", { name: "Ongoing conversations" });
  await expect(list.getByRole("button")).toHaveCount(2);
  await list.getByRole("button", { name: /Patient, WhatsApp/ }).click();
  const transcript = page.getByRole("log", { name: "Transcript" });
  await expect(transcript).toContainText("Is the clinic open on Sunday?");
  await expect(page.getByText("+••••••••3210")).toBeVisible();

  // What is said next appears without reloading the page.
  backend.liveMessages.s5!.push({ author: "CALLER", content: "Can I bring my mother?" });
  await expect(transcript).toContainText("Can I bring my mother?", { timeout: 15_000 });
  backend.live.push(conversation("s7", "TELEGRAM", 1));
  await expect(list.getByRole("button")).toHaveCount(3, { timeout: 15_000 });
  expect(backend.liveStreams).toBeGreaterThan(0);

  await page.getByRole("button", { name: "Take over" }).click();
  await expect(page.getByText("You took this conversation over. The assistant no longer answers.")).toBeVisible();
  await expect(list.getByRole("button", { name: /Patient, WhatsApp/ })).toContainText("Needs a person");
});

test("nobody talking with the assistant is said plainly", async ({ page, context }) => {
  const backend = new FakeBackend("HOSPITAL_ADMIN");
  await backend.attach(context);
  await page.goto("/live");
  await expect(page.getByText("Nobody is talking with the assistant right now.")).toBeVisible();
});

test("the front desk sees how quickly urgent cases and callbacks are answered", async ({ page, context }) => {
  const backend = new FakeBackend("RECEPTIONIST");
  await backend.attach(context);
  await page.goto("/urgent");
  const panel = page.getByRole("region", { name: "Response times" });
  const taken = panel.getByRole("row", { name: /Urgent case taken/ });
  await expect(taken).toContainText("4 min");
  await expect(taken).toContainText("12 min");
  await expect(taken).toContainText("28");
  await expect(panel.getByRole("row", { name: /Urgent case resolved/ })).toContainText("1 h 5 min");
  await expect(panel.getByRole("row", { name: /Question called back/ })).toContainText("No answers yet");
  await panel.getByLabel("Came in during").selectOption({ label: "Last 30 days" });
  await expect(taken).toContainText("120");
});
