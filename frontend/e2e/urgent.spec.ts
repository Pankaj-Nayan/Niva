import { expect, test } from "@playwright/test";

import { FakeBackend } from "./fake-backend";

const banner = "[role=alert]:not(#__next-route-announcer__)";

function conversation(id: string, urgency: "HIGH" | "MEDIUM", signs: string[]) {
  const at = new Date().toISOString();
  return {
    id, channel: "PATIENT", callerPhone: "+919876543210", language: "HINDI", status: urgency === "HIGH" ? "HANDOFF" : "ACTIVE",
    lastIntent: "EMERGENCY", handoffReason: "Possible emergency", messageCount: 2, startedBy: null, startedAt: at, lastActivityAt: at,
    endedAt: null, urgency, urgencySigns: signs, urgencyRaisedAt: at, takenOverBy: null, takenOverAt: null,
  };
}

function careCase(id: string, sessionId: string, urgency: "HIGH" | "MEDIUM", signs: string[], state = "OPEN") {
  const at = new Date().toISOString();
  return {
    id, sessionId, state, urgency, signs, channel: "PATIENT", language: "HINDI", openedAt: at, dueAt: at,
    assignedTo: null, assignedToName: null, assignedAt: null, resolvedBy: null, resolvedByName: null, resolvedAt: null, outcome: null,
  };
}

test("a nurse goes on duty, takes an escalated case, hands it over and sees it in the history", async ({ page, context }) => {
  const backend = new FakeBackend("NURSE");
  backend.urgent = [conversation("s9", "HIGH", ["unconscious"]), conversation("s8", "MEDIUM", ["fever"])];
  backend.cases = [careCase("c9", "s9", "HIGH", ["unconscious"], "ESCALATED"), careCase("c8", "s8", "MEDIUM", ["fever"])];
  await backend.attach(context);

  // Nurses see the care queue and medicines only.
  await page.goto("/patients");
  await expect(page).toHaveURL("/urgent");
  await expect(page.getByRole("navigation", { name: "Main" }).getByRole("link")).toHaveText(["Care queue", "Medicines", "My account"]);
  await page.getByRole("link", { name: "My account" }).click();
  await expect(page.locator(banner)).toContainText("A case may be an emergency. Nobody has taken it yet.");
  await page.locator(banner).getByRole("link", { name: "Open the care queue" }).click();
  await expect(page.locator(banner)).toBeHidden();
  expect(backend.urgentStreams).toBeGreaterThan(0);

  await expect(page.getByText("Nobody is on duty.")).toBeVisible();
  await page.getByRole("button", { name: "Go on duty" }).click();
  await expect(page.getByText("On duty: Test User.")).toBeVisible();

  const open = page.getByRole("navigation", { name: "Open cases" });
  await expect(open.getByRole("button")).toHaveCount(2);
  await expect(open.getByRole("button").first()).toContainText("Escalated");
  await expect(page.getByText("Urgency HIGH: unconscious. Language: Hindi.")).toBeVisible();
  await expect(page.getByText("+••••••••3210")).toBeVisible();
  await page.getByRole("button", { name: "Show the caller's number" }).click();
  await page.getByRole("form", { name: "Show the caller's number" }).getByRole("button", { name: "Show" }).click();
  await expect(page.getByRole("link", { name: "Call +919876543210" })).toHaveAttribute("href", "tel:+919876543210");
  expect(backend.reveals).toEqual([{ id: "s9", reason: "CALLING_PATIENT" }]);

  await page.getByRole("button", { name: "Take the case" }).click();
  await expect(page.getByText("You have this case.")).toBeVisible();
  await page.getByRole("button", { name: "Hand over" }).click();
  await page.getByRole("dialog").getByLabel("To").selectOption({ label: "Rohan Das" });
  await page.getByRole("dialog").getByRole("button", { name: "Hand over" }).click();
  await expect(page.getByText("Rohan Das has this case.")).toBeVisible();
  await expect(page.getByText("Handed over by Test User to Rohan Das")).toBeVisible();

  await page.getByRole("button", { name: "Resolve" }).click();
  await page.getByRole("dialog").getByLabel("Outcome").selectOption({ label: "Sent to emergency care" });
  await page.getByRole("dialog").getByLabel("Note").fill("Son drives him to the emergency department");
  await page.getByRole("dialog").getByRole("button", { name: "Resolve" }).click();
  await expect(open.getByRole("button")).toHaveCount(1);

  await page.getByRole("tab", { name: "History" }).click();
  const resolved = page.getByRole("navigation", { name: "Resolved cases" });
  await expect(resolved.getByRole("button")).toContainText("Sent to emergency care");
  await expect(page.getByText("Sent to emergency care: Son drives him to the emergency department")).toBeVisible();
  await expect(page.getByText("Resolved by Test User")).toBeVisible();
});

test("front-desk staff see a waiting emergency on every page until somebody takes it", async ({ page, context }) => {
  const backend = new FakeBackend("RECEPTIONIST");
  backend.urgent = [conversation("s9", "HIGH", ["chest pain"])];
  backend.cases = [careCase("c9", "s9", "HIGH", ["chest pain"])];
  await backend.attach(context);
  await page.goto("/appointments");
  await expect(page.locator(banner)).toContainText("A case may be an emergency");
  Object.assign(backend.cases[0]!, { state: "TAKEN", assignedTo: "u2", assignedToName: "Asha Nair" });
  await page.goto("/assistant");
  await expect(page.locator(banner)).toBeHidden();
  await page.getByRole("link", { name: "Care queue" }).click();
  await expect(page.getByText("Asha Nair has this case.")).toBeVisible();
});
