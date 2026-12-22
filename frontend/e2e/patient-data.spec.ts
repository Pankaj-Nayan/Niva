import { readFile } from "node:fs/promises";

import { expect, test } from "@playwright/test";

import { FakeBackend } from "./fake-backend";

test("an admin hands out and deletes a patient's data", async ({ page, context }) => {
  const backend = new FakeBackend("HOSPITAL_ADMIN");
  backend.appointments = [{ id: "a1", startAt: "2030-01-01T05:00:00Z", status: "BOOKED" }];
  await backend.attach(context);
  await page.goto("/patients");
  await page.getByRole("button", { name: "Data of Asha Verma" }).click();
  const dialog = page.getByRole("dialog", { name: "Data of Asha Verma" });

  const downloading = page.waitForEvent("download");
  await dialog.getByRole("button", { name: "Download data" }).click();
  const file = await downloading;
  expect(file.suggestedFilename()).toBe("patient-p1.json");
  expect(JSON.parse(await readFile(await file.path(), "utf8")).patient.fullName).toBe("Asha Verma");

  await dialog.getByRole("button", { name: "Delete personal data" }).click();
  await dialog.getByRole("button", { name: "Delete for good" }).click();
  await expect(dialog.getByText("Cancel them first")).toBeVisible();

  backend.appointments = [];
  await dialog.getByRole("button", { name: "Delete for good" }).click();
  await expect(dialog).toBeHidden();
  await expect(page.getByText("No patients yet")).toBeVisible();
});
