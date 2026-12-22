import { expect, test } from "@playwright/test";

import { FakeBackend } from "./fake-backend";

test("an admin adds a document from a file, changes and deletes it", async ({ page, context }) => {
  const backend = new FakeBackend("HOSPITAL_ADMIN");
  await backend.attach(context);
  await page.goto("/information");
  await page.getByRole("button", { name: "Add document" }).click();
  const dialog = page.getByRole("dialog");
  const file = dialog.getByLabel("Fill in from a text file");
  await file.setInputFiles({ name: "scan.pdf", mimeType: "application/pdf", buffer: Buffer.from([0x25, 0x50, 0xff, 0xfe, 0]) });
  await expect(dialog.getByText("not a plain text file")).toBeVisible();
  await file.setInputFiles({ name: "Visiting hours.txt", mimeType: "text/plain", buffer: Buffer.from("ಭೇಟಿ ಸಮಯ 16:00 - 18:00\r\nTwo visitors") });
  await expect(dialog.getByText("not a plain text file")).toBeHidden();
  await expect(dialog.getByLabel("Title")).toHaveValue("Visiting hours");
  await dialog.getByLabel("Topic").selectOption("Visiting rules");
  await dialog.getByRole("button", { name: "Add document" }).click();
  await expect(page.getByRole("cell", { name: "Visiting hours", exact: true })).toBeVisible();
  expect(backend.documents[0]).toMatchObject({ topic: "VISITING", content: "ಭೇಟಿ ಸಮಯ 16:00 - 18:00\nTwo visitors" });

  await page.getByRole("button", { name: "Edit Visiting hours" }).click();
  await dialog.getByLabel("Text", { exact: true }).fill("17:00 - 18:00");
  await dialog.getByRole("button", { name: "Save changes" }).click();
  await expect(dialog).toBeHidden();
  expect(backend.documents[0]?.content).toBe("17:00 - 18:00");

  await page.getByRole("button", { name: "Edit Visiting hours" }).click();
  await dialog.getByRole("button", { name: "Delete document" }).click();
  await expect(page.getByText("No documents yet")).toBeVisible();
});
