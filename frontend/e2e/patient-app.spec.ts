import { expect, test, type Page } from "@playwright/test";

import { FakeBackend } from "./fake-backend";

// Runs as an iPhone SE and a Pixel 7, see playwright.config.ts.

async function signIn(page: Page) {
  await page.getByLabel("Mobile number").fill("98765 43210");
  await page.getByLabel("Stay signed in on this phone").check();
  await page.getByRole("button", { name: "Send code" }).click();
  await page.getByLabel("6-digit code").fill("123456");
  await page.getByRole("button", { name: "Continue" }).click();
}

/**
 * As if opened from the home screen, from the next page load on: the page sees the display mode of an installed
 * app (Android) and navigator.standalone (iPhone). Chromium doesn't emulate the display mode itself.
 */
async function installed(page: Page) {
  await page.addInitScript(() => {
    const real = window.matchMedia.bind(window);
    window.matchMedia = (query: string) => real(query.includes("display-mode: standalone") ? "all" : query);
    Object.defineProperty(navigator, "standalone", { value: true });
  });
}

test("each hospital's services install as an app of their own", async ({ page, request }) => {
  const manifest = await (await request.get("/care/city-general/manifest.webmanifest")).json();
  expect(manifest).toMatchObject({ id: "/care/city-general", start_url: "/care/city-general", scope: "/care/city-general", display: "standalone" });
  expect(manifest.icons.map((icon: { purpose: string }) => icon.purpose)).toEqual(["any", "any", "maskable"]);
  for (const icon of [...manifest.icons.map((one: { src: string }) => one.src), "/app-icon/180"]) {
    const response = await request.get(icon);
    expect(response.headers()["content-type"]).toBe("image/png");
  }
  expect((await request.get("/app-icon/64")).status()).toBe(404);

  const backend = new FakeBackend("RECEPTIONIST");
  await backend.attach(page.context(), false);
  await page.goto("/care/city-general");
  await expect(page.locator("link[rel=manifest]")).toHaveAttribute("href", "/care/city-general/manifest.webmanifest");
  await expect(page.locator("link[rel=apple-touch-icon]")).toHaveAttribute("href", "/app-icon/180");
});

test("installed, the patient stays signed in and sees the next visit and its token move", async ({ page, context }, info) => {
  await page.clock.install();
  const backend = new FakeBackend("RECEPTIONIST");
  backend.appointments = [{ id: "a1", startAt: new Date().toISOString(), status: "BOOKED" }]; // tokens are given on the day
  await backend.attach(context, false);
  await page.goto("/care/city-general");
  const hint = page.getByRole("region", { name: "Install the app" });
  if (info.project.name === "iphone-se") {
    await expect(hint).toContainText("tap Share, then Add to Home Screen");
  }
  await installed(page);
  await page.reload();
  await expect(page.getByRole("link", { name: /My Care/ })).toBeVisible();
  await expect(hint).toHaveCount(0);

  await page.getByRole("link", { name: /My Care/ }).click();
  await signIn(page);
  await page.getByRole("navigation", { name: "Main" }).getByRole("link", { name: "Home" }).click();
  const visit = page.getByRole("region", { name: /^Today, / });
  await expect(visit).toContainText("Dr. Meera Rao");
  await expect(visit.getByRole("status")).toContainText("You are next");
  await expect(page.getByRole("link", { name: /Messages/ })).toContainText("2 new");

  // Opened again from the home screen, the next day of use: no code needed.
  await page.reload();
  await expect(visit).toBeVisible();
  expect(backend.verifying).toHaveLength(1);
  backend.callToken("a1");
  await page.clock.runFor(21_000);
  await expect(visit.getByRole("status")).toContainText("It is your turn");

  await page.getByRole("link", { name: /Messages/ }).click();
  await expect(page.getByText("Booking confirmed").first()).toBeVisible();
  await page.getByRole("navigation", { name: "Main" }).getByRole("link", { name: "Home" }).click();
  await expect(page.getByRole("link", { name: /Messages/ })).not.toContainText("new");
  // Only when the messages were last read is kept on the phone, besides the language.
  expect(Object.keys(await page.evaluate(() => ({ ...localStorage })))).toEqual(["niva.messages-seen.city-general"]);
});

test("once opened, the app opens without a network", async ({ page, context }) => {
  const backend = new FakeBackend("RECEPTIONIST");
  await backend.attach(context, false);
  await page.goto("/care/city-general");
  await page.evaluate(() => navigator.serviceWorker.ready);
  await page.reload(); // now through the service worker, which keeps the page
  await expect(page.getByRole("heading", { level: 1 })).toHaveText("How can we help today?");
  await expect(page.getByRole("link", { name: "Niva City General" })).toBeVisible();

  await context.setOffline(true);
  await page.reload();
  await expect(page.locator("main")).toBeVisible(); // the kept page, not the browser's error
  await page.goto("/care/city-general/messages");
  await expect(page.locator("main")).toBeVisible();
  await page.goto("/care/another-hospital");
  await expect(page.getByRole("heading", { name: "No connection" })).toBeVisible();
  await expect(page.getByText("In an emergency, call 112.")).toBeVisible();
});
