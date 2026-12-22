import { createServer } from "node:http";
import type { AddressInfo } from "node:net";

import { expect, test } from "@playwright/test";

import { FakeBackend } from "./fake-backend";

test("a patient confirms a number and chats in their language", async ({ page, context }) => {
  const backend = new FakeBackend("RECEPTIONIST");
  await backend.attach(context, false);
  await page.goto("/chat/city-general");
  await expect(page.getByRole("heading", { name: "City General" })).toBeVisible();
  await page.getByRole("button", { name: "ಕನ್ನಡ" }).click();
  await page.getByLabel("ಮೊಬೈಲ್ ಸಂಖ್ಯೆ").fill("9123456789");
  await page.getByRole("button", { name: "ಕೋಡ್ ಕಳುಹಿಸಿ" }).click();
  await page.getByLabel("6 ಅಂಕಿಗಳ ಕೋಡ್").fill("000000");
  await page.getByRole("button", { name: "ಚಾಟ್ ಪ್ರಾರಂಭಿಸಿ" }).click();
  await expect(page.getByText("ಕೋಡ್ ತಪ್ಪಾಗಿದೆ")).toBeVisible();
  await page.getByLabel("6 ಅಂಕಿಗಳ ಕೋಡ್").fill("123456");
  await page.getByRole("button", { name: "ಚಾಟ್ ಪ್ರಾರಂಭಿಸಿ" }).click();
  await expect(page.locator("form").getByText("112")).toBeVisible(); // next to the question, not only in the header
  await expect(page.getByLabel("ನಿಮ್ಮ ಸಂದೇಶ")).toHaveCount(0);
  await page.getByRole("button", { name: "ನಾನು ಒಪ್ಪುತ್ತೇನೆ" }).click();
  await page.getByLabel("ನಿಮ್ಮ ಸಂದೇಶ").fill("ಅಪಾಯಿಂಟ್ಮೆಂಟ್ ಬೇಕು");
  await page.getByRole("button", { name: "ಕಳುಹಿಸಿ" }).click();
  await page.getByRole("button", { name: "ಹೌದು" }).click();
  await expect(page.getByText("ಬುಕ್ ಆಗಿದೆ")).toBeVisible();
  expect(backend.verifying).toEqual([{ phone: "+919123456789", language: "KANNADA" }]);
  // Only the language outlives the tab, not the token.
  expect(await page.evaluate(() => [{ ...localStorage }, sessionStorage.length, document.cookie])).toEqual([{ "niva-language": "KANNADA" }, 0, ""]);

  await page.getByLabel("ನಿಮ್ಮ ಸಂದೇಶ").fill("ಸಿಬ್ಬಂದಿ");
  await page.getByRole("button", { name: "ಕಳುಹಿಸಿ" }).click();
  await expect(page.getByText("ನಮ್ಮ ಸಿಬ್ಬಂದಿ ನೀವು ದೃಢೀಕರಿಸಿದ")).toBeVisible();
});

test("an expired chat leads back to the confirmation, and an unknown hospital has no chat", async ({ page, context }) => {
  const backend = new FakeBackend("RECEPTIONIST");
  await backend.attach(context, false);
  await page.goto("/chat/city-general");
  await page.getByLabel("Mobile number").fill("9123456789");
  await page.getByRole("button", { name: "Send code" }).click();
  await page.getByLabel("6-digit code").fill("123456");
  await page.getByRole("button", { name: "Start chat" }).click();
  await page.getByRole("button", { name: "I agree" }).click();
  await expect(page.getByLabel("Your message")).toBeVisible();
  backend.patientTokenExpired = true;
  await page.getByLabel("Your message").fill("hello");
  await page.getByRole("button", { name: "Send" }).click();
  await expect(page.getByText("Your time is up")).toBeVisible();
  await expect(page.getByLabel("Mobile number")).toBeVisible();

  await page.goto("/chat/unknown");
  await expect(page.getByText("no online chat right now")).toBeVisible();
});

test("an answer about the hospital shows the document it comes from", async ({ page, context }) => {
  await new FakeBackend("RECEPTIONIST").attach(context, false);
  await page.goto("/chat/city-general");
  await page.getByLabel("Mobile number").fill("9123456789");
  await page.getByRole("button", { name: "Send code" }).click();
  await page.getByLabel("6-digit code").fill("123456");
  await page.getByRole("button", { name: "Start chat" }).click();
  await page.getByRole("button", { name: "I agree" }).click();
  await page.getByLabel("Your message").fill("visiting hours");
  await page.getByRole("button", { name: "Send" }).click();
  const source = page.getByRole("figure");
  await expect(source).toContainText("From the hospital's information: Visiting rules");
  await expect(source).toContainText("Visitors are welcome from 16:00 to 18:00.");
});

test("an emergency shows the number to call in all three languages", async ({ page, context }) => {
  await new FakeBackend("RECEPTIONIST").attach(context, false);
  await page.setViewportSize({ width: 360, height: 640 });
  await page.goto("/chat/city-general");
  await page.getByLabel("Mobile number").fill("9123456789");
  await page.getByRole("button", { name: "Send code" }).click();
  await page.getByLabel("6-digit code").fill("123456");
  await page.getByRole("button", { name: "Start chat" }).click();
  await page.getByRole("button", { name: "I agree" }).click();
  await page.getByLabel("Your message").fill("chest pain");
  await page.getByRole("button", { name: "Send" }).click();
  const notice = page.getByRole("alert").filter({ hasText: "This may be an emergency" });
  await expect(notice).toContainText("अभी 112 पर कॉल करें");
  await expect(notice).toContainText("ಈಗಲೇ 112ಕ್ಕೆ ಕರೆ ಮಾಡಿ");
  await expect(notice.getByRole("link", { name: "Call 112" })).toHaveAttribute("href", "tel:112");
  await expect(notice.getByRole("link")).toBeInViewport();
  await expect(page.getByText("Our staff will contact you")).toBeInViewport();
});

test("the widget opens on another website, which can't frame anything else", async ({ page, context }) => {
  await new FakeBackend("RECEPTIONIST").attach(context, false);
  // A real server: browsers don't let a page that was faked by the test load scripts from localhost.
  const site = createServer((_, response) => {
    response.setHeader("Content-Type", "text/html");
    response.end('<!doctype html><title>Clinic</title><style>button { display: none }</style><script src="http://localhost:3100/widget.js" data-hospital="city-general" async></script>');
  });
  await new Promise<void>((started) => site.listen(0, "localhost", started));
  const address = `http://localhost:${(site.address() as AddressInfo).port}/`;
  await page.setViewportSize({ width: 375, height: 740 });
  await page.goto(address);
  const open = page.getByRole("button", { name: "Book an appointment" });
  await open.click();
  const chat = page.frameLocator("iframe");
  await expect(chat.getByLabel("Mobile number")).toBeVisible();
  expect(await page.evaluate(() => document.documentElement.scrollWidth)).toBeLessThanOrEqual(375);
  await open.click();
  await expect(page.locator("iframe")).toBeHidden();
  site.close();

  const login = await page.request.get("http://localhost:3100/login");
  expect(login.headers()["content-security-policy"]).toContain("frame-ancestors 'none'");
});
