import { expect, test } from "@playwright/test";

import { FakeBackend } from "./fake-backend";

function urgentConversation(id: string, urgency: "HIGH" | "MEDIUM", signs: string[]) {
  const at = new Date().toISOString();
  return {
    id, channel: "PATIENT", callerPhone: "+919876543210", language: "HINDI", status: urgency === "HIGH" ? "HANDOFF" : "ACTIVE",
    lastIntent: "EMERGENCY", handoffReason: "Possible emergency", messageCount: 2, startedBy: null, startedAt: at, lastActivityAt: at,
    endedAt: null, urgency, urgencySigns: signs, urgencyRaisedAt: at, takenOverBy: null, takenOverAt: null,
  };
}

test("a nurse is alerted to a possible emergency, takes it over, calls back and closes it", async ({ page, context }) => {
  const backend = new FakeBackend("NURSE");
  backend.urgent = [urgentConversation("u9", "HIGH", ["unconscious"]), urgentConversation("u8", "MEDIUM", ["fever"])];
  await backend.attach(context);

  // Nurses see urgent conversations only.
  await page.goto("/patients");
  await expect(page).toHaveURL("/urgent");
  await expect(page.getByRole("navigation", { name: "Main" }).getByRole("link")).toHaveText(["Urgent", "My account"]);
  await page.getByRole("link", { name: "My account" }).click();
  const alert = page.locator("[role=alert]:not(#__next-route-announcer__)");
  await expect(alert).toContainText("A conversation may be an emergency. Nobody has taken it over yet.");
  await alert.getByRole("link", { name: "Open urgent conversations" }).click();
  await expect(page).toHaveURL("/urgent");
  await expect(page.locator("[role=alert]:not(#__next-route-announcer__)")).toBeHidden();
  expect(backend.urgentStreams).toBeGreaterThan(0);

  const list = page.getByRole("navigation", { name: "Urgent conversations" });
  await expect(list.getByRole("button")).toHaveCount(2);
  await expect(list.getByRole("button").first()).toContainText("Possible emergency");
  await expect(page.getByText("Urgency HIGH: unconscious. Language: Hindi.")).toBeVisible();
  await expect(page.getByRole("link", { name: "Call +919876543210" })).toHaveAttribute("href", "tel:+919876543210");

  await page.getByRole("button", { name: "Take over" }).click();
  await expect(page.getByText("You have taken this over.")).toBeVisible();
  await page.getByRole("button", { name: "Mark as dealt with" }).click();
  await expect(list.getByRole("button")).toHaveCount(1);
  await expect(list.getByRole("button")).toContainText("fever");
});

test("front-desk staff see a waiting emergency on every page", async ({ page, context }) => {
  const backend = new FakeBackend("RECEPTIONIST");
  backend.urgent = [urgentConversation("u9", "HIGH", ["chest pain"])];
  await backend.attach(context);
  await page.goto("/appointments");
  await expect(page.locator("[role=alert]:not(#__next-route-announcer__)")).toContainText("may be an emergency");
  backend.urgent[0]!.takenOverBy = "u2";
  await page.goto("/assistant");
  // Somebody took it over: no more alarm, but it stays on the list.
  await expect(page.locator("[role=alert]:not(#__next-route-announcer__)")).toBeHidden();
  await page.getByRole("link", { name: "Urgent" }).click();
  await expect(page.getByText("Somebody else has taken this over.")).toBeVisible();
});
