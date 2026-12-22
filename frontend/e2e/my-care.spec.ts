import { expect, test, type Page } from "@playwright/test";

import { FakeBackend } from "./fake-backend";

test.use({ viewport: { width: 360, height: 740 } });

async function open(page: Page, language: string, button: { send: string; start: string; care: string }) {
  await page.goto("/patient/city-general");
  await page.getByRole("button", { name: language }).click();
  await page.locator("input[type=tel]").fill("9123456789");
  await page.getByRole("button", { name: button.send }).click();
  await page.locator("input[name=code]").fill("123456");
  await page.getByRole("button", { name: button.start }).click();
  await page.getByRole("button", { name: button.care }).click();
}
const HINDI = { send: "कोड भेजें", start: "चैट शुरू करें", care: "मेरे अपॉइंटमेंट" };
const ENGLISH = { send: "Send code", start: "Start chat", care: "My appointments" };

test("a patient books, moves and cancels without the assistant, in Hindi", async ({ page, context }) => {
  const backend = new FakeBackend("RECEPTIONIST");
  backend.slotTaken = true;
  await backend.attach(context, false);
  await open(page, "हिन्दी", HINDI);
  await expect(page.getByText("आपका कोई आने वाला अपॉइंटमेंट नहीं है।")).toBeVisible();

  await page.getByRole("button", { name: "अपॉइंटमेंट बुक करें" }).click();
  await page.getByLabel("डॉक्टर", { exact: true }).selectOption({ label: "Dr. Meera Rao, Heart" });
  await page.getByRole("button", { name: "10:00" }).click();
  await page.getByLabel("मरीज़ का पूरा नाम").fill("Asha Verma");
  await page.getByRole("button", { name: "यह समय बुक करें" }).click();
  await expect(page.getByText("यह समय अब खाली न हो")).toBeVisible(); // somebody was faster
  await page.getByRole("button", { name: "11:00" }).click();
  await page.getByRole("button", { name: "यह समय बुक करें" }).click();
  await expect(page.getByText("आपका अपॉइंटमेंट बुक हो गया है।")).toBeVisible();
  expect(backend.bookings).toMatchObject([{ doctorId: "d1", fullName: "Asha Verma" }]);

  await page.getByRole("button", { name: "समय बदलें" }).click();
  await page.getByRole("button", { name: "12:00" }).click();
  await page.getByRole("button", { name: "इस समय पर बदलें" }).click();
  await expect(page.getByRole("listitem").getByText("12:00")).toBeVisible();

  await page.getByRole("button", { name: "अपॉइंटमेंट रद्द करें" }).click();
  await page.getByRole("button", { name: "हाँ, रद्द करें" }).click();
  await expect(page.getByText("आपका अपॉइंटमेंट रद्द हो गया है।")).toBeVisible();
  await expect(page.getByRole("listitem").getByText("रद्द", { exact: true })).toBeVisible();
  expect(await page.evaluate(() => document.documentElement.scrollWidth)).toBeLessThanOrEqual(360);
});

test("on the day the patient sees the token and when it is called", async ({ page, context }) => {
  await page.clock.install();
  const backend = new FakeBackend("RECEPTIONIST");
  backend.appointments = ["a1", "a2"].map((id) => ({ id, startAt: new Date().toISOString(), status: "BOOKED" }));
  await backend.attach(context, false);
  await open(page, "English", ENGLISH);
  await expect(page.getByText("You are next")).toHaveCount(2);
  backend.callToken("a2");
  await page.clock.runFor(21_000);
  await expect(page.getByRole("status").filter({ hasText: "It is your turn" })).toContainText("2");
});

test("the chat goes on where it was, and an ended session asks for the number again", async ({ page, context }) => {
  const backend = new FakeBackend("RECEPTIONIST");
  await backend.attach(context, false);
  await open(page, "English", ENGLISH);
  await page.getByRole("button", { name: "Chat", exact: true }).click();
  await page.getByRole("button", { name: "Continue without the assistant" }).click();
  await expect(page.getByText("You have no upcoming appointments.")).toBeVisible();
  await page.getByRole("button", { name: "Chat", exact: true }).click();
  await page.getByRole("button", { name: "I agree" }).click();
  await page.getByLabel("Your message").fill("visiting hours");
  await page.getByRole("button", { name: "Send" }).click();
  await expect(page.getByText("From four to six")).toBeVisible();
  await page.getByRole("button", { name: "My appointments" }).click();
  await expect(page.getByText("You have no upcoming appointments.")).toBeVisible();
  await page.getByRole("button", { name: "Chat", exact: true }).click();
  await expect(page.getByText("From four to six")).toBeVisible();

  backend.patientTokenExpired = true;
  await page.getByRole("button", { name: "My appointments" }).click();
  await expect(page.getByText("Your time is up")).toBeVisible();
  await expect(page.getByLabel("Mobile number")).toBeVisible();
});
