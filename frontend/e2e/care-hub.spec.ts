import { expect, test, type Page } from "@playwright/test";

import { FakeBackend } from "./fake-backend";

test.use({ viewport: { width: 360, height: 640 } });

async function verify(page: Page) {
  await page.getByLabel("Mobile number").fill("9123456789");
  await page.getByRole("button", { name: "Send code" }).click();
  await page.getByLabel("6-digit code").fill("123456");
  await page.getByRole("button", { name: "Continue" }).click();
}

test("one code opens every service, and the conversation survives going back and forth", async ({ page, context }) => {
  const backend = new FakeBackend("RECEPTIONIST");
  backend.appointments = [{ id: "a1", startAt: new Date(Date.now() + 86_400_000).toISOString(), status: "BOOKED" }];
  await backend.attach(context, false);
  await page.goto("/care/city-general");
  await expect(page.getByRole("navigation", { name: "Services" }).getByRole("link")).toHaveCount(4);
  await page.getByRole("link", { name: "Messages" }).click();
  await expect(page).toHaveURL("/care/city-general/messages");
  await expect(page.getByRole("heading", { name: "Messages" })).toBeFocused();
  await verify(page);
  await expect(page.getByText("Booking confirmed")).toBeVisible();
  await expect(page.getByText("Could not be sent by SMS")).toBeVisible();

  await page.getByRole("navigation", { name: "Main" }).getByRole("link", { name: "Home" }).click();
  await page.getByRole("link", { name: "Talk to Niva" }).click();
  await page.getByRole("button", { name: "I agree" }).click();
  await page.getByLabel("Your message").fill("visiting hours");
  await page.getByRole("button", { name: "Send" }).click();
  await expect(page.getByText("From four to six")).toBeVisible();
  await expect(page).toHaveURL("/care/city-general/talk");
  // My Care and the conversation stay mounted while hidden, so their content shows the moment the view
  // changes, before the router has written the history entry: wait for the address before going back.
  await page.goBack(); // the button of the phone
  await expect(page).toHaveURL("/care/city-general");
  await page.getByRole("navigation", { name: "Services" }).getByRole("link", { name: "My Care" }).click();
  await expect(page).toHaveURL("/care/city-general/my-care");
  await expect(page.getByText("Dr. Meera Rao")).toBeVisible();
  await page.goBack();
  await expect(page).toHaveURL("/care/city-general");
  await page.getByRole("link", { name: "Talk to Niva" }).click();
  await expect(page).toHaveURL("/care/city-general/talk");
  await expect(page.getByText("From four to six")).toBeVisible();
  await page.goBack();
  await expect(page).toHaveURL("/care/city-general");
  await page.getByRole("button", { name: "हिन्दी" }).click();
  await page.getByRole("link", { name: "Niva से बात करें" }).click();
  await expect(page.getByLabel("Your message")).toBeVisible(); // this conversation is in English
  expect(backend.verifying).toHaveLength(1);
  expect(await page.evaluate(() => document.documentElement.scrollWidth)).toBeLessThanOrEqual(360);
});

test("without the assistant, and when the time is up", async ({ page, context }) => {
  const backend = new FakeBackend("RECEPTIONIST");
  await backend.attach(context, false);
  await page.goto("/care/city-general/talk");
  await verify(page);
  await page.getByRole("button", { name: "Continue without the assistant" }).click();
  await page.getByRole("link", { name: "My Care", exact: true }).click();
  await expect(page.getByText("You have no upcoming appointments.")).toBeVisible();
  await page.getByRole("navigation", { name: "Main" }).getByRole("link", { name: "Home" }).click();
  backend.patientTokenExpired = true;
  await page.getByRole("link", { name: "Messages" }).click();
  await expect(page.getByText("Your time is up")).toBeVisible();
  await expect(page.getByLabel("Mobile number")).toBeVisible();
});

test("help with blood needs no phone number and leads to the official directory", async ({ page, context }) => {
  await new FakeBackend("RECEPTIONIST").attach(context, false);
  await page.goto("/care/city-general");
  await page.getByRole("button", { name: "ಕನ್ನಡ" }).click();
  await page.getByRole("link", { name: "ರಕ್ತ ಹುಡುಕಿ" }).click();
  await expect(page.getByRole("link", { name: "e-RaktKosh ತೆರೆಯಿರಿ" })).toHaveAttribute("href", "https://eraktkosh.mohfw.gov.in/");
  await expect(page.getByRole("link", { name: "108ಕ್ಕೆ ಕರೆ ಮಾಡಿ" })).toHaveAttribute("href", "tel:108");
});

test("former addresses lead to the services, and unknown hospitals have none", async ({ page, context }) => {
  await new FakeBackend("RECEPTIONIST").attach(context, false);
  await page.goto("/patient/city-general");
  await expect(page).toHaveURL("/care/city-general");
  await page.goto("/patient");
  await expect(page).toHaveURL("/care");
  await page.goto("/care/unknown");
  await expect(page.getByText("no online chat right now")).toBeVisible();
  await expect(page.getByRole("navigation")).toHaveCount(0);
});
