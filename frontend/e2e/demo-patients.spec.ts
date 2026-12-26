import { expect, test, type BrowserContext, type Page } from "@playwright/test";

import { FakeBackend } from "./fake-backend";

const TALK = "/care/city-general/talk";
const MY_CARE = "/care/city-general/my-care";
const PATIENTS = [
  { id: "meenakshi", name: "Meenakshi Kulkarni", language: "KANNADA", story: "VISIT" },
  { id: "devraj", name: "Devraj Thakur", language: "HINDI", story: "MEDICINES" },
  { id: "savitri", name: "Savitri Bhat", language: "KANNADA", story: "FAMILY" },
  { id: "nikhil", name: "Nikhil Fernandes", language: "ENGLISH", story: "NEW" },
];

async function demo(context: BrowserContext) {
  const backend = new FakeBackend("RECEPTIONIST");
  backend.demoPatients = PATIENTS;
  await backend.attach(context, false);
  return backend;
}

const choice = (page: Page, name: string) => page.getByRole("button", { name: new RegExp(name) });

test("outside a demo there is nobody to choose, and nothing says Demo", async ({ page, context }) => {
  await new FakeBackend("RECEPTIONIST").attach(context, false);
  for (const path of [TALK, MY_CARE, "/care/city-general/messages"]) {
    await page.goto(path);
    await expect(page.getByLabel("Mobile number")).toBeVisible();
    await expect(page.getByRole("heading", { name: /Signed in as|Calling as/ })).toHaveCount(0);
    await expect(page.getByText("Demo", { exact: true })).toHaveCount(0);
  }
});

test("choosing a patient signs in without a code, and choosing another shows only theirs", async ({ page, context }) => {
  const backend = await demo(context);
  await page.goto(MY_CARE);
  await expect(page.getByRole("heading", { name: "Signed in as" })).toBeVisible();
  await expect(page.getByText("Demo", { exact: true })).toBeVisible();
  await expect(page.getByLabel("Mobile number")).toBeVisible(); // the usual way stays

  await choice(page, "Meenakshi Kulkarni").click();
  const profile = page.getByRole("region", { name: "My profile" });
  await expect(profile).toContainText("Meenakshi Kulkarni");
  await expect(choice(page, "Meenakshi Kulkarni")).toHaveAttribute("aria-pressed", "true");
  await expect(page.getByLabel("Mobile number")).toHaveCount(0);

  // Slowly, to see that nothing of the first patient stays meanwhile
  await page.route("**/session/demo", async (route) => {
    await new Promise((resolve) => setTimeout(resolve, 500));
    await route.fallback();
  });
  await choice(page, "Devraj Thakur").click();
  await expect(profile).toHaveCount(0);
  await expect(profile).toContainText("Devraj Thakur");
  await expect(profile).not.toContainText("Meenakshi");
  await expect(choice(page, "Meenakshi Kulkarni")).toHaveAttribute("aria-pressed", "false");
  expect(backend.demoSignIns).toEqual([
    { patient: "meenakshi", language: "ENGLISH" },
    { patient: "devraj", language: "ENGLISH" },
  ]);
  expect(backend.verifying).toHaveLength(0);
});

test("the choice is kept from page to page and after a reload, and ends with signing out", async ({ page, context }) => {
  await demo(context);
  await page.goto(MY_CARE);
  await choice(page, "Savitri Bhat").click();
  await expect(choice(page, "Savitri Bhat")).toHaveAttribute("aria-pressed", "true");
  await page.reload();
  await expect(choice(page, "Savitri Bhat")).toHaveAttribute("aria-pressed", "true");
  await page.goto(TALK);
  await expect(page.getByRole("heading", { name: "Calling as" })).toBeVisible();
  await expect(choice(page, "Savitri Bhat")).toHaveAttribute("aria-pressed", "true");
  await expect(page.getByRole("button", { name: "I agree" })).toBeVisible(); // the assistant still asks first

  await page.goto(MY_CARE);
  await page.getByRole("region", { name: "My profile" }).getByRole("button", { name: "Sign out" }).click();
  await expect(page.getByLabel("Mobile number")).toBeVisible();
  await expect(choice(page, "Savitri Bhat")).toHaveAttribute("aria-pressed", "false");
  expect(await page.evaluate(() => Object.keys(localStorage).filter((key) => key.includes("demo")))).toEqual([]);
});

test("when it fails, the page says so and the patient before stays signed in", async ({ page, context }) => {
  const backend = await demo(context);
  await page.goto(MY_CARE);
  await choice(page, "Nikhil Fernandes").click();
  await expect(page.getByRole("region", { name: "My profile" })).toContainText("Nikhil Fernandes");
  backend.demoFails = true;
  await choice(page, "Devraj Thakur").click();
  await expect(page.getByRole("alert").filter({ hasText: "Signing in as this patient did not work." })).toBeVisible();
  await expect(choice(page, "Nikhil Fernandes")).toHaveAttribute("aria-pressed", "true");
  await expect(page.getByRole("region", { name: "My profile" })).toContainText("Nikhil Fernandes");
});

test("works with the keyboard, with large targets, and names the language for screen readers", async ({ page, context }) => {
  await demo(context);
  await page.goto(MY_CARE);
  const nikhil = page.getByRole("button", { name: "Nikhil Fernandes First visit to book The hospital writes in English" });
  await nikhil.focus();
  await page.keyboard.press("Enter");
  await expect(nikhil).toHaveAttribute("aria-pressed", "true");
  await expect(nikhil).toBeFocused();
  for (const patient of PATIENTS) {
    expect((await choice(page, patient.name).boundingBox())?.height).toBeGreaterThanOrEqual(44);
  }
});

for (const [language, heading, badge] of [["HINDI", "इस नाम से साइन इन", "डेमो"], ["KANNADA", "ಈ ಹೆಸರಿನಲ್ಲಿ ಸೈನ್ ಇನ್", "ಡೆಮೊ"]] as const) {
  test(`on a phone in ${language}, the patients come before the page and fit the screen`, async ({ page, context }) => {
    await page.setViewportSize({ width: 390, height: 844 });
    await context.addInitScript((chosen) => localStorage.setItem("niva-language", chosen), language);
    await demo(context);
    await page.goto(MY_CARE);
    const title = page.getByRole("heading", { name: heading });
    await expect(title).toBeVisible();
    await expect(page.getByText(badge, { exact: true })).toBeVisible();
    const [above, below] = [await title.boundingBox(), await page.locator("input[type=tel]").boundingBox()];
    expect(above?.y ?? 0).toBeLessThan(below?.y ?? 0);
    expect(await page.evaluate(() => document.documentElement.scrollWidth)).toBeLessThanOrEqual(390);
  });
}
