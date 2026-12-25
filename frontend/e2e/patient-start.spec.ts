import { expect, test } from "@playwright/test";

import { FakeBackend } from "./fake-backend";

test("patients and staff find their way from the start page", async ({ page, context }) => {
  await new FakeBackend("RECEPTIONIST").attach(context, false);
  await page.setViewportSize({ width: 360, height: 700 });
  await page.goto("/");
  await page.getByRole("link", { name: "I'm hospital staff" }).click();
  await expect(page).toHaveURL("/login");

  await page.goto("/");
  await page.getByRole("button", { name: "हिन्दी" }).click();
  await page.getByRole("link", { name: "मैं मरीज़ हूँ" }).click();
  await page.getByLabel("अस्पताल का कोड या लिंक").fill("City General!");
  await page.getByRole("button", { name: "आगे बढ़ें" }).click();
  await expect(page.getByText("यह अस्पताल का कोड नहीं है")).toBeVisible();
  await page.getByLabel("अस्पताल का कोड या लिंक").fill("https://niva.example/patient/city-general?x=1");
  await page.getByRole("button", { name: "आगे बढ़ें" }).click();
  await expect(page).toHaveURL("/care/city-general");
  await expect(page.getByRole("heading", { level: 1, name: "आज हम कैसे मदद करें?" })).toBeVisible();
  await expect(page.getByRole("link", { name: "Niva City General" })).toBeVisible(); // the hospital, next to the sign
  // The language was remembered, also after closing the page.
  await expect(page.getByRole("link", { name: "Niva से बात करें" })).toBeVisible();
  await page.reload();
  await expect(page.getByRole("link", { name: "Niva से बात करें" })).toBeVisible();
  expect(await page.evaluate(() => document.documentElement.scrollWidth)).toBeLessThanOrEqual(360);
});
