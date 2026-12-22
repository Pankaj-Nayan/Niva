import { expect, test } from "@playwright/test";

import { FakeBackend } from "./fake-backend";

const entry = (id: string, change: object) => ({ id, at: "2026-12-22T05:00:00Z", actorType: "STAFF", actorId: "u9", actorName: "Ravi Desk", action: "VIEWED", recordType: "PATIENT", recordId: "p1", patientId: "p1", patientName: "Asha Verma", correlationId: "c", ...change });

test("an admin sees who opened a patient's data, and narrows it down", async ({ page, context }) => {
  const backend = new FakeBackend("HOSPITAL_ADMIN");
  backend.accessLog = [
    entry("1", {}),
    entry("2", { action: "BOOKED", actorType: "PATIENT", actorName: null, recordType: "APPOINTMENT" }),
    entry("3", { actorName: null, patientId: "p2", patientName: null }),
    entry("4", { recordType: "CONVERSATION", patientId: null, patientName: null }),
  ];
  await backend.attach(context);
  await page.goto("/access-log");
  const rows = page.getByRole("table").getByRole("row");
  await expect(rows).toHaveCount(5);
  await expect(rows.nth(1)).toContainText("Ravi Desk");
  await expect(rows.nth(1)).toContainText("10:30"); // in the hospital's time zone
  await expect(rows.nth(2)).toContainText("The patient, online");
  await expect(rows.nth(3)).toContainText("Deleted account");
  await expect(rows.nth(3)).toContainText("Deleted patient");
  await page.getByLabel("Action").selectOption("Booked");
  await expect(rows).toHaveCount(2);

  await page.goto("/patients");
  await page.getByRole("button", { name: "Data of Asha Verma" }).click();
  await page.getByRole("link", { name: "Open the access log" }).click();
  await expect(page.getByText("Only entries about one patient")).toBeVisible();
  await expect(rows).toHaveCount(3);
  await page.getByRole("link", { name: "Show all patients" }).click();
  await expect(rows).toHaveCount(5);
});

test("the front desk has no access log", async ({ page, context }) => {
  await new FakeBackend("RECEPTIONIST").attach(context);
  await page.goto("/patients");
  await expect(page.getByRole("cell", { name: "Asha Verma", exact: true })).toBeVisible();
  await expect(page.getByRole("link", { name: /Access log/ })).toHaveCount(0);
  await expect(page.getByRole("button", { name: /Data of/ })).toHaveCount(0);
  await page.goto("/access-log");
  await expect(page).toHaveURL(/appointments/);
});
