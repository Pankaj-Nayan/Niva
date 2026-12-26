import { expect, type Page, test } from "@playwright/test";

import { FakeBackend } from "./fake-backend";

const menu = (page: Page) => page.getByRole("navigation", { name: "Main" });
const conversation = (id: string) => ({ id, channel: "PATIENT", medium: "WEB", status: "ACTIVE", language: "ENGLISH", urgency: "NONE", messageCount: 2, startedAt: new Date().toISOString(), lastActivityAt: new Date().toISOString() });

test("a receptionist sees reception and services with counts, and nothing for admins", async ({ page, context }) => {
  const backend = new FakeBackend("RECEPTIONIST");
  backend.live = [conversation("s1")];
  backend.callbacks = [{ id: "c1", sessionId: "s1", question: "Is there parking?", phone: "+919000000011", language: "ENGLISH", createdAt: new Date().toISOString() }];
  backend.handovers = 2;
  await backend.attach(context, true);
  await page.goto("/blood");
  await expect(menu(page).getByRole("link", { name: "Live conversations 1 going on" })).toBeVisible();
  await expect(menu(page).getByRole("link", { name: "Callbacks & handovers 3 to do" })).toBeVisible();
  await expect(menu(page).getByRole("link", { name: "Blood Finder" })).toHaveAttribute("aria-current", "page");
  await expect(page.getByRole("navigation", { name: "Where you are" })).toHaveText("Services / Blood Finder");
  await expect(page.getByRole("button", { name: "Administration" })).toHaveCount(0);
  for (const name of ["Access log", "Staff", "Settings", "Developer tools", "Doctors"]) {
    await expect(page.getByRole("link", { name, exact: true })).toHaveCount(0);
  }
  await expect(page.getByText("Mock AI model")).toHaveCount(0);
  // The lists behind the counts are not read: that would be in the access log as viewing the conversations.
  expect(backend.calls.filter((call) => /receptionist\/(live|callbacks|sessions)$/.test(call))).toEqual([]);

  // An admin's page sends them away, as before
  await page.goto("/dev-tools");
  await expect(page).toHaveURL(/\/(appointments|patients)/);
});

test("an admin has the administration, and sees that the AI model is a mock", async ({ page, context }) => {
  const backend = new FakeBackend("HOSPITAL_ADMIN");
  backend.demo = true;
  await backend.attach(context, true);
  await page.goto("/patients");
  for (const name of ["Access log", "Staff", "Settings", "Developer tools"]) {
    await expect(menu(page).getByRole("link", { name, exact: true })).toBeVisible();
  }
  await expect(page.getByText("DEMO", { exact: true })).toBeVisible();
  await page.getByRole("link", { name: "Mock AI model" }).click();
  await expect(page).toHaveURL("/dev-tools");

  await page.getByRole("button", { name: "Administration" }).click();
  await expect(menu(page).getByRole("link", { name: "Access log" })).toBeHidden();
});

test("outside a demo there is no DEMO tag", async ({ page, context }) => {
  await new FakeBackend("RECEPTIONIST").attach(context, true);
  await page.goto("/patients");
  await expect(page.getByText("City General")).toBeVisible();
  await expect(page.getByText("DEMO", { exact: true })).toHaveCount(0);
});

test("the menu shrinks to icons, keeps its names, and stays small after a reload", async ({ page, context }) => {
  await new FakeBackend("RECEPTIONIST").attach(context, true);
  await page.goto("/patients");
  const before = (await menu(page).boundingBox())!.width;
  await page.getByRole("button", { name: "Collapse" }).click();
  await expect(page.getByRole("button", { name: "Expand the menu" })).toHaveAttribute("aria-expanded", "false");
  expect((await menu(page).boundingBox())!.width).toBeLessThan(before / 2);
  await page.reload();
  const small = menu(page).getByRole("link", { name: "Sent messages" });
  const box = (await small.boundingBox())!;
  expect(Math.min(box.width, box.height)).toBeGreaterThanOrEqual(44);
  await small.click();
  await expect(page).toHaveURL("/outbox");
  await page.getByRole("button", { name: "Expand the menu" }).click();
  await expect(menu(page).getByRole("button", { name: "Messages" })).toHaveAttribute("aria-expanded", "true");
});

test("Book a visit opens the free times", async ({ page, context }) => {
  await new FakeBackend("RECEPTIONIST").attach(context, true);
  await page.goto("/patients");
  await menu(page).getByRole("link", { name: "Book a visit" }).click();
  await expect(page.getByText("To book a visit, choose the day")).toBeVisible();
  await expect(menu(page).locator("[aria-current=page]")).toHaveText("Book a visit");
  await menu(page).getByRole("link", { name: "Appointments" }).click();
  await expect(page.getByText("To book a visit, choose the day")).toHaveCount(0);
});

test.describe("on a phone", () => {
  test.use({ viewport: { width: 390, height: 844 } });

  test("the menu opens over the page, works with the keyboard, and closes on the way out", async ({ page, context }) => {
    await new FakeBackend("RECEPTIONIST").attach(context, true);
    await page.goto("/patients");
    await expect(menu(page)).toHaveCount(0);
    const open = page.getByRole("button", { name: "Open the menu" });
    await open.press("Enter");
    await expect(page.getByRole("dialog", { name: "Menu" })).toBeVisible();
    await page.keyboard.press("Escape");
    await expect(page.getByRole("dialog", { name: "Menu" })).toBeHidden();
    await expect(open).toBeFocused();
    await open.click();
    await menu(page).getByRole("link", { name: "Blood Finder" }).click();
    await expect(page).toHaveURL("/blood");
    await expect(page.getByRole("dialog", { name: "Menu" })).toBeHidden();
    expect(await page.evaluate(() => document.documentElement.scrollWidth <= window.innerWidth)).toBe(true);
  });
});
