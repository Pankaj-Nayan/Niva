import { expect, test, type Page } from "@playwright/test";

import { FakeBackend } from "./fake-backend";

// Runs as an iPhone SE and a Pixel 7, see playwright.config.ts.

async function signIn(page: Page, { remember }: { remember: boolean }) {
  await page.getByLabel("Mobile number").fill("98765 43210");
  if (remember) {
    await page.getByLabel("Stay signed in on this phone").check();
  }
  await page.getByRole("button", { name: "Send code" }).click();
  await page.getByLabel("6-digit code").fill("123456");
  await page.getByRole("button", { name: "Continue" }).click();
}

async function fitsTheScreen(page: Page) {
  const width = page.viewportSize()?.width ?? 0;
  expect(await page.evaluate(() => document.documentElement.scrollWidth)).toBeLessThanOrEqual(width);
}

test("the language comes first, and the fields suit a phone keyboard", async ({ page, context }) => {
  const backend = new FakeBackend("RECEPTIONIST");
  await backend.attach(context, false);
  await page.goto("/care/city-general/talk");
  await page.getByRole("button", { name: "हिन्दी" }).click();
  const phone = page.getByLabel("मोबाइल नंबर");
  await expect(phone).toHaveAttribute("type", "tel");
  await expect(phone).toHaveAttribute("autocomplete", "tel-national");
  await expect(page.getByLabel("देश का कोड")).toHaveText("+91");
  const remember = page.locator("label", { hasText: "इस फ़ोन पर साइन इन रहें" });
  for (const target of [phone, page.getByRole("button", { name: "कोड भेजें" }), page.getByRole("button", { name: "English" }), remember]) {
    expect((await target.boundingBox())?.height).toBeGreaterThanOrEqual(48);
  }
  await phone.fill("098765 43210");
  await page.getByRole("button", { name: "कोड भेजें" }).click();
  const code = page.getByLabel("6 अंकों का कोड");
  await expect(code).toHaveAttribute("inputmode", "numeric");
  await expect(code).toHaveAttribute("autocomplete", "one-time-code");
  await expect(code).toBeFocused();
  expect(backend.verifying).toEqual([{ phone: "+919876543210", language: "HINDI" }]);
  await fitsTheScreen(page);
});

test("a remembered phone opens again without a code and goes on with the conversation", async ({ page, context }) => {
  const backend = new FakeBackend("RECEPTIONIST");
  await backend.attach(context, false);
  await page.goto("/care/city-general/talk");
  await signIn(page, { remember: true });
  expect(backend.confirmations).toEqual([{ code: "123456", remember: true }]);
  await page.getByRole("button", { name: "I agree" }).click();
  await page.getByLabel("Your message").fill("visiting hours");
  await page.getByRole("button", { name: "Send" }).click();
  await expect(page.getByText("From four to six")).toBeVisible();

  await page.reload(); // or the browser dropped the page in the background
  await expect(page.getByText("From four to six")).toBeVisible();
  await expect(page.getByLabel("Your message")).toBeVisible();
  expect(backend.verifying).toHaveLength(1);
  // The token stays in memory: only the language is stored by the page itself.
  expect(await page.evaluate(() => [{ ...localStorage }, sessionStorage.length, document.cookie])).toEqual([{}, 0, ""]);

  backend.patientTokenExpired = true; // an hour later
  await page.getByLabel("Your message").fill("hello");
  await page.getByRole("button", { name: "Send" }).click();
  await expect(page.getByLabel("Your message")).toBeVisible();
  await expect(page.getByLabel("Mobile number")).toHaveCount(0);
  expect(backend.resumes.length).toBeGreaterThanOrEqual(2);
  await fitsTheScreen(page);
});

test("without staying signed in, reloading asks for the number again", async ({ page, context }) => {
  const backend = new FakeBackend("RECEPTIONIST");
  await backend.attach(context, false);
  await page.goto("/care/city-general/my-care");
  await signIn(page, { remember: false });
  await expect(page.getByText("You have no upcoming appointments.")).toBeVisible();
  await expect(page.getByText("You don't stay signed in on any phone")).toHaveCount(0); // another phone is
  await page.reload();
  await expect(page.getByLabel("Mobile number")).toBeVisible();
});

test("a new code waits for the pause, and the number can be changed", async ({ page, context }) => {
  await page.clock.install();
  const backend = new FakeBackend("RECEPTIONIST");
  await backend.attach(context, false);
  await page.goto("/care/city-general/messages");
  await page.getByLabel("Mobile number").fill("9876543210");
  await page.getByRole("button", { name: "Send code" }).click();
  await expect(page.getByText("New code possible in 1:00")).toBeVisible();
  await expect(page.getByRole("button", { name: "Send a new code" })).toHaveCount(0);
  await page.clock.runFor(61_000);
  await page.getByRole("button", { name: "Send a new code" }).click();
  await expect(page.getByText("New code possible in")).toBeVisible();
  expect(backend.verifying).toHaveLength(2);
  await page.getByRole("button", { name: "Change the number" }).click();
  await expect(page.getByLabel("Mobile number")).toBeVisible();
});

test("Android fills in the code from the SMS", async ({ page, context }) => {
  // What Chrome on Android does when the SMS ends with "@host #code" for this page.
  await page.addInitScript(() => {
    Object.defineProperty(window, "OTPCredential", { value: class {} });
    navigator.credentials.get = () => new Promise((resolve) => setTimeout(() => resolve({ code: "123456", type: "otp" } as unknown as Credential), 300));
  });
  const backend = new FakeBackend("RECEPTIONIST");
  await backend.attach(context, false);
  await page.goto("/care/city-general/talk");
  await page.getByLabel("Mobile number").fill("9876543210");
  await page.getByRole("button", { name: "Send code" }).click();
  await expect(page.getByRole("button", { name: "I agree" })).toBeVisible();
  expect(backend.confirmations).toEqual([{ code: "123456", remember: false }]);
});

test("phones are signed out from My Care, this one too", async ({ page, context }) => {
  const backend = new FakeBackend("RECEPTIONIST");
  await backend.attach(context, false);
  await page.goto("/care/city-general/my-care");
  await signIn(page, { remember: true });
  const devices = page.getByRole("region", { name: "Signed in on" });
  await expect(devices.getByText("This phone", { exact: true })).toBeVisible();
  await devices.getByRole("button", { name: "Sign out", exact: true }).click();
  await expect(page.getByText("That phone is signed out.")).toBeVisible();
  expect(backend.otherDevices).toHaveLength(0);

  await devices.getByRole("button", { name: "Sign out on this phone" }).click();
  await expect(page.getByLabel("Mobile number")).toBeVisible();
  await page.reload();
  await expect(page.getByLabel("Mobile number")).toBeVisible();
  expect(backend.remembered).toBe(false);
  await fitsTheScreen(page);
});
