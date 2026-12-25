import { expect, test, type Page } from "@playwright/test";

import { FakeBackend } from "./fake-backend";

test.use({ viewport: { width: 390, height: 844 } });

async function signIn(page: Page) {
  await page.getByLabel("Mobile number").fill("98765 43210");
  await page.getByLabel("Stay signed in on this phone").check();
  await page.getByRole("button", { name: "Send code" }).click();
  await page.getByLabel("6-digit code").fill("123456");
  await page.getByRole("button", { name: "Continue" }).click();
}

const bar = (page: Page) => page.getByRole("navigation", { name: "Main" });

async function fitsTheScreen(page: Page) {
  const width = page.viewportSize()?.width ?? 0;
  expect(await page.evaluate(() => document.documentElement.scrollWidth)).toBeLessThanOrEqual(width);
}

test("the bar at the bottom reaches home, the chat and My Care, and marks where you are", async ({ page, context }) => {
  await new FakeBackend("RECEPTIONIST").attach(context, false);
  await page.goto("/care/city-general");
  await expect(bar(page).getByRole("link")).toHaveCount(3);
  await expect(bar(page).getByRole("link", { name: "Home" })).toHaveAttribute("aria-current", "page");
  await expect(page.getByRole("link", { name: /^Back/ })).toHaveCount(0); // the start page has no way back
  for (const link of await bar(page).getByRole("link").all()) {
    const box = await link.boundingBox();
    expect(box?.height).toBeGreaterThanOrEqual(48);
    expect(box?.width).toBeGreaterThanOrEqual(48);
    expect((box?.y ?? 0) + (box?.height ?? 0)).toBeGreaterThan(844 - 2); // at the very bottom
  }

  await bar(page).getByRole("link", { name: "Chat" }).click();
  await expect(page).toHaveURL("/care/city-general/talk");
  await expect(bar(page).getByRole("link", { name: "Chat" })).toHaveAttribute("aria-current", "page");
  await expect(bar(page).getByRole("link", { name: "Home" })).not.toHaveAttribute("aria-current", /.*/);
  await expect(page.getByRole("heading", { name: "Talk to Niva", level: 1 })).toBeFocused();
  await fitsTheScreen(page);

  // With the keyboard: the bar is links in a row, after the page.
  await bar(page).getByRole("link", { name: "My care" }).focus();
  await page.keyboard.press("Enter");
  await expect(page).toHaveURL("/care/city-general/my-care");
  await expect(bar(page).getByRole("link", { name: "My care" })).toHaveAttribute("aria-current", "page");
  await fitsTheScreen(page);
});

test("Back goes to the page before, or home when the page was opened directly", async ({ page, context }) => {
  await new FakeBackend("RECEPTIONIST").attach(context, false);
  await page.goto("/care/city-general/messages");
  const back = page.getByRole("link", { name: "Back to Home" });
  await expect(back).toBeVisible();
  await back.click();
  await expect(page).toHaveURL("/care/city-general");

  await page.getByRole("navigation", { name: "Services" }).getByRole("link", { name: "Blood Finder" }).click();
  await bar(page).getByRole("link", { name: "Chat" }).click();
  await page.getByRole("link", { name: "Back to Blood Finder" }).click();
  await expect(page).toHaveURL("/care/city-general/blood");
  await page.getByRole("link", { name: "Back to Home" }).click();
  await expect(page).toHaveURL("/care/city-general");
});

test("going back and forth, Back always names the page it goes to", async ({ page, context }) => {
  await new FakeBackend("RECEPTIONIST").attach(context, false);
  await page.goto("/care/city-general");
  for (const tab of ["Chat", "My care", "Chat"]) {
    await bar(page).getByRole("link", { name: tab }).click();
  }
  await expect(page).toHaveURL("/care/city-general/talk");
  await page.getByRole("link", { name: "Back to My Care" }).click();
  await expect(page).toHaveURL("/care/city-general/my-care");
  await page.goBack(); // the phone's own button
  await expect(page).toHaveURL("/care/city-general/talk");
  await page.getByRole("link", { name: "Back to Home" }).click();
  await expect(page).toHaveURL("/care/city-general");
  await expect(page.getByRole("link", { name: /^Back/ })).toHaveCount(0);
});

test("My Care starts with who is signed in, and signing out is one button", async ({ page, context }) => {
  const backend = new FakeBackend("RECEPTIONIST");
  backend.appointments = [{ id: "a1", startAt: new Date(Date.now() + 86_400_000).toISOString(), status: "BOOKED" }];
  backend.family = [{ id: "f0", fullName: "Ravi Verma", relationship: "CHILD" }];
  await backend.attach(context, false);
  await page.goto("/care/city-general/my-care");
  await signIn(page);

  const profile = page.getByRole("region", { name: "My profile" });
  await expect(profile).toBeVisible();
  await expect(profile.getByRole("definition").nth(0)).toHaveText("Asha Verma");
  await expect(profile.getByRole("definition").nth(1)).toHaveText("+••••••••6789"); // masked by the hospital
  await expect(profile).not.toContainText("98765");
  await expect(profile.getByRole("definition").nth(2)).toHaveText("Ravi Verma");
  await expect(profile.getByRole("definition").nth(3)).toHaveText("2 phones") // this one and another;
  // It comes before the appointments.
  const top = async (name: string) => (await page.getByRole("heading", { name, exact: true }).boundingBox())?.y ?? 0;
  expect(await top("My profile")).toBeLessThan(await top("Upcoming"));
  await fitsTheScreen(page);

  const signOut = profile.getByRole("button", { name: "Sign out" });
  await expect(signOut).toHaveAccessibleDescription("Signs you out on this phone. Your appointments stay booked.");
  await signOut.click();
  await expect(page.getByLabel("Mobile number")).toBeVisible();
  expect(backend.remembered).toBe(false);
});

test("the bar, Back and the profile speak Hindi and Kannada", async ({ page, context }) => {
  const backend = new FakeBackend("RECEPTIONIST");
  backend.appointments = [{ id: "a1", startAt: new Date(Date.now() + 86_400_000).toISOString(), status: "BOOKED" }];
  await backend.attach(context, false);
  await page.goto("/care/city-general/my-care");
  await signIn(page);
  await expect(page.getByRole("region", { name: "My profile" })).toBeVisible();

  await page.getByRole("link", { name: "Back to Home" }).click();
  await page.getByRole("button", { name: "हिन्दी" }).click();
  const hindi = page.getByRole("navigation", { name: "मुख्य" });
  await expect(hindi.getByRole("link", { name: "होम" })).toHaveAttribute("aria-current", "page");
  await hindi.getByRole("link", { name: "मेरी देखभाल" }).click();
  await expect(page.getByRole("region", { name: "मेरी प्रोफ़ाइल" })).toBeVisible();
  await expect(page.getByRole("button", { name: "साइन आउट करें" }).first()).toBeVisible();
  await expect(page.getByRole("link", { name: "वापस: होम" })).toBeVisible();

  await page.getByRole("link", { name: "वापस: होम" }).click();
  await page.getByRole("button", { name: "ಕನ್ನಡ" }).click();
  const kannada = page.getByRole("navigation", { name: "ಮುಖ್ಯ" });
  await expect(kannada.getByRole("link", { name: "ಮುಖಪುಟ" })).toHaveAttribute("aria-current", "page");
  await kannada.getByRole("link", { name: "ನನ್ನ ಆರೈಕೆ" }).click();
  await expect(page.getByRole("region", { name: "ನನ್ನ ಪ್ರೊಫೈಲ್" })).toBeVisible();
  await expect(page.getByRole("link", { name: "ಹಿಂದೆ: ಮುಖಪುಟ" })).toBeVisible();
  await fitsTheScreen(page);
});

test.describe("on a desktop", () => {
  test.use({ viewport: { width: 1280, height: 800 } });

  test("a sidebar on the left takes the place of the bar, marks where you are and keeps Back", async ({ page, context }) => {
    await new FakeBackend("RECEPTIONIST").attach(context, false);
    await page.goto("/care/city-general/talk");
    const sidebar = bar(page); // the same name as the phone's bar: there is only ever one of them
    await expect(sidebar).toHaveCount(1);
    const box = await sidebar.boundingBox();
    const column = await page.getByRole("main").boundingBox();
    expect((box?.x ?? 0) + (box?.width ?? 0)).toBeLessThanOrEqual(column?.x ?? 0); // left of the page
    await expect(sidebar.getByRole("link")).toHaveText(["Home", "Talk to Niva", "Messages", "My Care", "Blood Finder"]);
    await expect(sidebar.getByRole("link", { name: "Talk to Niva" })).toHaveAttribute("aria-current", "page");
    await expect(page.getByRole("link", { name: "Back to Home" })).toBeVisible();
    for (const link of await sidebar.getByRole("link").all()) {
      expect((await link.boundingBox())?.height).toBeGreaterThanOrEqual(44);
    }

    // Messages opens to its channels, with the keyboard too
    const channels = sidebar.getByRole("button", { name: "WhatsApp and Telegram" });
    await expect(channels).toHaveAttribute("aria-expanded", "false");
    await channels.focus();
    await page.keyboard.press("Enter");
    await expect(channels).toHaveAttribute("aria-expanded", "true");
    await expect(sidebar.getByRole("link", { name: /^WhatsApp/ })).toContainText("Confirm your number to see");
    await expect(sidebar.getByRole("link", { name: /^Telegram/ })).toContainText("Not in this app yet");
    await sidebar.getByRole("link", { name: "Blood Finder" }).click();
    await expect(page).toHaveURL("/care/city-general/blood");
    await expect(page.getByRole("heading", { name: "Blood Finder", level: 1 })).toBeFocused();
    await expect(sidebar.getByRole("link", { name: "Blood Finder" })).toHaveAttribute("aria-current", "page");

    // The language at the bottom: one letter or two, the whole name for screen readers
    await sidebar.locator("..").getByRole("button", { name: "ಕನ್ನಡ" }).click();
    await expect(page.getByRole("navigation", { name: "ಮುಖ್ಯ" }).getByRole("link", { name: "ರಕ್ತ ಹುಡುಕಿ" })).toHaveAttribute("aria-current", "page");
    await expect(page.getByRole("button", { name: "ಕನ್ನಡ" })).toHaveText("ಕ");
  });

  test("signed in, the sidebar shows whether WhatsApp is on, and leads to it on the Messages page", async ({ page, context }) => {
    const backend = new FakeBackend("RECEPTIONIST");
    backend.whatsApp.enabled = true;
    backend.whatsAppOptIn = true;
    await backend.attach(context, false);
    await page.goto("/care/city-general/messages");
    await signIn(page);
    const sidebar = bar(page);
    await expect(sidebar.getByRole("button", { name: "WhatsApp and Telegram" })).toHaveAttribute("aria-expanded", "true"); // open on Messages
    await expect(sidebar.getByRole("link", { name: /^WhatsApp/ })).toContainText("On");
    await sidebar.getByRole("link", { name: /^Telegram/ }).click();
    await expect(page).toHaveURL("/care/city-general/messages#telegram");
    await expect(page.getByRole("region", { name: "Telegram" })).toBeInViewport();
  });

  test("the start page lays the services out in two columns, Talk to Niva first and dark", async ({ page, context }) => {
    await new FakeBackend("RECEPTIONIST").attach(context, false);
    await page.goto("/care/city-general");
    await expect(page.getByRole("heading", { level: 1 })).toHaveText("How can we help today?");
    const cards = page.getByRole("navigation", { name: "Services" }).getByRole("link");
    await expect(cards).toHaveCount(4);
    const [talk, messages, myCare] = await Promise.all([0, 1, 2].map(async (index) => cards.nth(index).boundingBox()));
    expect(messages!.y).toBeCloseTo(talk!.y, 0);
    expect(myCare!.y).toBeGreaterThan(talk!.y + talk!.height - 1);
    await expect(cards.nth(0)).toHaveCSS("color", "rgb(255, 255, 255)");
    expect(await page.evaluate(() => document.documentElement.scrollWidth)).toBeLessThanOrEqual(1280);
  });
});
