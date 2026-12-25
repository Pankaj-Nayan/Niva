import { expect, type Page, test } from "@playwright/test";

import { FakeBackend } from "./fake-backend";

async function signIn(page: Page) {
  await page.getByLabel("Mobile number").fill("98765 43210");
  await page.getByRole("button", { name: "Send code" }).click();
  await page.getByLabel("6-digit code").fill("123456");
  await page.getByRole("button", { name: "Continue" }).click();
}

test("a nurse finds the patient by number and enters, then stops, a reminder", async ({ page, context }) => {
  const backend = new FakeBackend("NURSE");
  await backend.attach(context);
  await page.goto("/medicines");

  await page.getByLabel("Phone number").fill("+919876543210");
  await page.getByRole("button", { name: "Find" }).click();
  await page.getByRole("button", { name: "Asha Verma" }).click();
  await expect(page.getByText("No medicine reminders yet.")).toBeVisible();

  await page.getByLabel("Medicine", { exact: true }).fill("Amoxicillin 250 mg");
  await page.getByLabel("Instructions").fill("1 tablet after food");
  await page.getByLabel("Time 1").fill("08:00");
  await page.getByRole("button", { name: "Add a time" }).click();
  await page.getByLabel("Time 2").fill("20:00");
  await page.getByRole("button", { name: "Add reminder" }).click();

  const reminder = page.getByRole("listitem", { name: "Amoxicillin 250 mg" });
  await expect(reminder).toContainText("1 tablet after food");
  await expect(reminder).toContainText("At 08:00, 20:00");
  await expect(reminder).toContainText("Entered by Nurse Lata");
  expect(backend.reminders[0]).toMatchObject({ patientId: "p1", times: ["08:00", "20:00"] });
  await expect(page.getByLabel("Medicine", { exact: true })).toHaveValue(""); // ready for the next one

  await reminder.getByRole("button", { name: "Stop reminder" }).click();
  await expect(reminder).toContainText("Stopped");
  await expect(reminder.getByRole("button", { name: "Stop reminder" })).toHaveCount(0);
});

test("the patient sees today's medicines on the app's start page and marks a dose as taken", async ({ page, context }) => {
  const backend = new FakeBackend("RECEPTIONIST");
  const soon = new Date(Date.now() - 10 * 60_000).toISOString();
  const later = new Date(Date.now() + 3 * 60 * 60_000).toISOString();
  backend.reminders = [{
    id: "r0", patientId: "p1", medicine: "Amoxicillin 250 mg", instructions: "1 tablet after food", times: [], startDate: "2026-12-01",
    endDate: "2026-12-31", stopped: false, createdByName: "Nurse Lata", createdAt: soon, doses: [{ dueAt: soon, takenAt: null }, { dueAt: later, takenAt: null }],
  }];
  await backend.attach(context, false);
  await page.goto("/care/city-general");
  await page.getByRole("navigation", { name: "Services" }).getByRole("link", { name: /My Care/ }).click();
  await signIn(page);
  await page.getByRole("navigation", { name: "Main" }).getByRole("link", { name: "Home" }).click();

  const medicines = page.getByRole("region", { name: "Today's medicines" });
  await expect(medicines).toContainText("As your doctor or nurse entered them.");
  await expect(medicines).toContainText("1 tablet after food");
  await expect(medicines).toContainText("until December 31");
  await expect(medicines.getByRole("button", { name: /Mark as taken/ })).toHaveCount(1); // the later one not yet
  await medicines.getByRole("button", { name: /Mark as taken/ }).click();
  await expect(medicines).toContainText("Taken ✓");
  expect(backend.taken).toEqual([{ dueAt: soon }]);
  await expect(medicines.getByRole("button", { name: /Mark as taken/ })).toHaveCount(0);
});
