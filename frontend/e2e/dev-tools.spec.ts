import { expect, test } from "@playwright/test";

import { FakeBackend } from "./fake-backend";

test("an admin sees which services are real, the missing keys and what the assistant did", async ({ page, context }) => {
  const backend = new FakeBackend("HOSPITAL_ADMIN");
  backend.toolCalls = [
    { id: "t1", sessionId: "s1", tool: "find_patient", principal: "ai", arguments: '{"phone":"+91•••••3210"}', outcome: "REJECTED", result: "Not the caller's number", durationMs: 12, correlationId: "c", createdAt: "2026-12-22T05:00:00Z" },
    { id: "t2", sessionId: "s1", tool: "list_doctors", principal: "ai", arguments: "{}", outcome: "SUCCESS", result: null, durationMs: 8, correlationId: "c", createdAt: "2026-12-22T04:59:00Z" },
  ]; // prettier-ignore
  await backend.attach(context);
  await page.goto("/appointments");
  await page.getByRole("navigation", { name: "Main" }).getByRole("link", { name: "Developer tools" }).click();

  const services = page.getByRole("table", { name: "Outside services" });
  const ai = services.getByRole("row", { name: /AI receptionist/ });
  await expect(ai).toContainText("Simulated");
  await expect(ai.getByRole("note")).toHaveText("Key not set: NIVA_AI_LLM_PROVIDER");
  await expect(services.getByRole("row", { name: /SMS/ })).toContainText("Real");
  await expect(services.getByRole("row", { name: /Voice calls/ })).toContainText("Off");

  const calls = page.getByRole("table", { name: "AI tool calls" });
  await expect(calls.getByRole("row", { name: /find_patient/ })).toContainText("Refused");
  await expect(calls.getByRole("row", { name: /find_patient/ })).toContainText("Not the caller's number");
  await expect(calls.getByRole("row", { name: /list_doctors/ })).toContainText("Done");

  await expect(page.getByRole("region", { name: "Messaging simulator" })).toBeVisible();
  await expect(page.getByText("This server doesn't serve the description.")).toBeVisible();
});

test("the front desk has no developer tools", async ({ page, context }) => {
  const backend = new FakeBackend("RECEPTIONIST");
  await backend.attach(context);
  await page.goto("/dev-tools");
  await expect(page).not.toHaveURL("/dev-tools");
  await expect(page.getByRole("navigation", { name: "Main" }).getByRole("link", { name: "Developer tools" })).toHaveCount(0);
});
