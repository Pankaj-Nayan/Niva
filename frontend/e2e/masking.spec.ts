import { expect, test } from "@playwright/test";

import { FakeBackend } from "./fake-backend";

test("front-desk staff see numbers and birth dates only after saying why", async ({ page, context }) => {
  const backend = new FakeBackend("RECEPTIONIST");
  backend.patients[0]!.dateOfBirth = "1990-02-28";
  await backend.attach(context);
  await page.goto("/patients");
  const asha = page.getByRole("row").filter({ hasText: "Asha Verma" });
  await expect(asha).toContainText("+••••••••3210");
  await expect(asha).toContainText("Born 1990");
  await expect(asha).not.toContainText("1990-02-28");

  await asha.getByRole("button", { name: "Show the number and birth date of Asha Verma" }).click();
  const why = asha.getByRole("form", { name: "Show the number and birth date of Asha Verma" });
  await expect(why).toContainText("This is recorded in the access log.");
  await why.getByLabel("Why do you need it?").selectOption({ label: "Confirming who they are" });
  await why.getByRole("button", { name: "Show" }).click();
  await expect(asha).toContainText("+919876543210");
  await expect(asha).toContainText("1990-02-28");
  expect(backend.reveals).toEqual([{ id: "p1", reason: "CONFIRMING_IDENTITY" }]);
});

test("editing a patient shows the full details, recorded as updating them", async ({ page, context }) => {
  const backend = new FakeBackend("RECEPTIONIST");
  backend.patients[0]!.dateOfBirth = "1990-02-28";
  await backend.attach(context);
  await page.goto("/patients");
  await page.getByRole("button", { name: "Edit Asha Verma" }).click();
  const dialog = page.getByRole("dialog", { name: "Edit Asha Verma" });
  await expect(dialog.getByLabel("Phone")).toHaveValue("+919876543210");
  await expect(dialog.getByLabel("Date of birth")).toHaveValue("1990-02-28");
  expect(backend.reveals).toEqual([{ id: "p1", reason: "UPDATING_DETAILS" }]);
});

test("the access log says why a number was shown, and filters by it", async ({ page, context }) => {
  const backend = new FakeBackend("HOSPITAL_ADMIN");
  const entry = { at: "2026-12-22T05:00:00Z", actorType: "STAFF", actorId: "u9", actorName: "Ravi Desk", recordType: "PATIENT", recordId: "p1", patientId: "p1", patientName: "Asha Verma", correlationId: "c" };
  backend.accessLog = [
    { ...entry, id: "1", action: "REVEALED", reason: "CALLING_PATIENT" },
    { ...entry, id: "2", action: "REVEALED", reason: "BOOKING" },
    { ...entry, id: "3", action: "VIEWED", reason: null },
  ];
  await backend.attach(context);
  await page.goto("/access-log");
  const rows = page.getByRole("table").getByRole("row");
  await expect(rows).toHaveCount(4);
  await expect(rows.nth(1)).toContainText("Phone or birth date shown");
  await expect(rows.nth(1)).toContainText("Calling the patient");
  await page.getByLabel("Reason for showing").selectOption({ label: "Booking or changing a visit" });
  await expect(rows).toHaveCount(2);
  await expect(rows.nth(1)).toContainText("Booking or changing a visit");
});
