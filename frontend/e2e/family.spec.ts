import { expect, test } from "@playwright/test";

import { FakeBackend } from "./fake-backend";

test("front-desk staff register a child under the mother's number, with her consent", async ({ page, context }) => {
  const backend = new FakeBackend("RECEPTIONIST");
  await backend.attach(context);
  await page.goto("/patients");
  await page.getByRole("button", { name: "Family of Asha Verma" }).click();
  const dialog = page.getByRole("dialog");
  await expect(dialog).toContainText("Reached through +••••••••3210, the number of Asha Verma.");
  await expect(dialog).toContainText("No family members yet.");

  await dialog.getByLabel("Full name").fill("Ravi Verma");
  await dialog.getByLabel("Relation to Asha Verma").selectOption({ label: "Child" });
  await dialog.getByRole("button", { name: "Add family member" }).click();
  expect(backend.patients).toHaveLength(1); // the consent box is required
  await dialog.getByLabel("Asha Verma agrees that the hospital reaches this family member through their number.").check();
  await dialog.getByRole("button", { name: "Add family member" }).click();
  await expect(dialog.getByRole("list", { name: "Family members" })).toHaveText("Ravi Verma (Child)");
  await page.keyboard.press("Escape");

  const ravi = page.getByRole("row").filter({ hasText: "Ravi Verma" });
  await expect(ravi).toContainText("+••••••••3210");
  await expect(ravi).toContainText("Child of Asha Verma");
  await ravi.getByRole("button", { name: "Edit Ravi Verma" }).click();
  await expect(page.getByRole("dialog").getByLabel("Own phone")).toHaveValue("");
});

test("a verified caller adds a parent and books for her, in Kannada", async ({ page, context }) => {
  const backend = new FakeBackend("RECEPTIONIST");
  backend.appointments = [{ id: "a1", startAt: new Date(Date.now() + 86_400_000).toISOString(), status: "BOOKED" }];
  await backend.attach(context, false);
  await page.setViewportSize({ width: 360, height: 740 });
  await page.goto("/chat/city-general");
  await page.getByRole("button", { name: "ಕನ್ನಡ" }).click();
  await page.locator("input[type=tel]").fill("9123456789");
  await page.locator("form").getByRole("button").last().click();
  await page.locator("input[name=code]").fill("123456");
  await page.locator("form").getByRole("button").last().click();
  await page.getByRole("button", { name: "ನನ್ನ ಅಪಾಯಿಂಟ್‌ಮೆಂಟ್‌ಗಳು" }).click();

  await expect(page.getByText("ಸ್ವಂತ ಫೋನ್ ಇಲ್ಲದ ಮಗು ಅಥವಾ ಪೋಷಕರನ್ನು ಸೇರಿಸಿ")).toBeVisible();
  await page.getByRole("button", { name: "ಕುಟುಂಬದ ಸದಸ್ಯರನ್ನು ಸೇರಿಸಿ" }).click();
  await page.getByLabel("ಅವರ ಪೂರ್ಣ ಹೆಸರು").fill("Kamala Verma");
  await page.getByLabel("ನನ್ನೊಂದಿಗೆ ಸಂಬಂಧ").selectOption({ label: "ತಂದೆ/ತಾಯಿ" });
  await page.getByLabel("ಆಸ್ಪತ್ರೆ ನನ್ನ ಫೋನ್ ಸಂಖ್ಯೆಯ ಮೂಲಕ").check();
  await page.getByRole("button", { name: "ಸೇರಿಸಿ", exact: true }).click();
  await expect(page.getByText("ಕುಟುಂಬದ ಸದಸ್ಯರನ್ನು ಸೇರಿಸಲಾಗಿದೆ.")).toBeVisible();
  await expect(page.getByRole("listitem").filter({ hasText: "Kamala Verma" })).toContainText("ತಂದೆ/ತಾಯಿ");
  expect(backend.family).toEqual([{ id: "f0", fullName: "Kamala Verma", relationship: "PARENT" }]);

  await page.getByRole("button", { name: "ಅಪಾಯಿಂಟ್‌ಮೆಂಟ್ ಬುಕ್ ಮಾಡಿ" }).click();
  await page.getByLabel("ಯಾರಿಗಾಗಿ").selectOption({ label: "Kamala Verma" });
  await page.getByLabel("ವೈದ್ಯರು", { exact: true }).selectOption({ label: "Dr. Meera Rao, Heart" });
  await page.getByRole("button", { name: "10:00" }).click();
  await page.getByRole("button", { name: "ಈ ಸಮಯವನ್ನು ಬುಕ್ ಮಾಡಿ" }).click();
  await expect(page.getByText("ನಿಮ್ಮ ಅಪಾಯಿಂಟ್‌ಮೆಂಟ್ ಬುಕ್ ಆಗಿದೆ.")).toBeVisible();
  expect(backend.bookings).toMatchObject([{ patientId: "f0" }]);
  await expect(page.getByText("ಯಾರಿಗಾಗಿ: Kamala Verma")).toBeVisible();
  await expect(page.getByText("ಯಾರಿಗಾಗಿ: Asha Verma")).toBeVisible();
  expect(await page.evaluate(() => document.documentElement.scrollWidth)).toBeLessThanOrEqual(360);
});
