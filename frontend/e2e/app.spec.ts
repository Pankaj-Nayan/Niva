import { expect, test } from "@playwright/test";

import { FakeBackend } from "./fake-backend";

test("login shows errors, then opens the start page of the role", async ({ page, context }) => {
  const backend = new FakeBackend("RECEPTIONIST");
  await backend.attach(context, false);
  await page.goto("/appointments");
  await expect(page).toHaveURL("/login");
  await page.getByLabel("Email").fill("user@city.test");
  await page.getByLabel("Password").fill("wrong-password");
  await page.getByRole("button", { name: "Log in" }).click();
  await expect(page.getByText("Invalid email or password")).toBeVisible();
  await page.getByLabel("Password").fill("correct-password");
  await page.getByRole("button", { name: "Log in" }).click();
  await expect(page).toHaveURL("/appointments");
  await expect(page.getByText("City General")).toBeVisible();
  // Nothing that outlives the tab holds a token.
  expect(await page.evaluate(() => localStorage.length + sessionStorage.length + document.cookie.length)).toBe(0);
});

test("an admin logs in with a code, and replaces a lost device with a recovery code", async ({ page, context }) => {
  const backend = new FakeBackend("HOSPITAL_ADMIN");
  backend.secondStep = "VERIFY";
  await backend.attach(context, false);
  const enterPassword = async () => {
    await page.goto("/login");
    await page.getByLabel("Email").fill("user@city.test");
    await page.getByLabel("Password").fill("correct-password");
    await page.getByRole("button", { name: "Log in" }).click();
  };
  await enterPassword();
  await page.getByLabel("6-digit code").fill("000000");
  await page.getByRole("button", { name: "Log in" }).click();
  await expect(page.getByText("The code is wrong")).toBeVisible();
  await page.getByRole("button", { name: "I lost my device" }).click();
  await page.getByLabel("Recovery code").fill("AAAA-BBBB");
  await page.getByRole("button", { name: "Log in" }).click();
  await expect(page.getByRole("img", { name: "QR code" })).toBeVisible();
  await expect(page.getByText("ABCD EFGH IJKL MNOP")).toBeVisible();
  await page.getByLabel("6-digit code from the app").fill("123456");
  await page.getByRole("button", { name: "Turn on" }).click();
  await expect(page.getByText("CCCC-DDDD")).toBeVisible();
  await page.getByRole("button", { name: "I saved them" }).click();
  await expect(page).toHaveURL("/appointments");

  await page.getByRole("button", { name: "Log out" }).click();
  await expect(page).toHaveURL("/login");
  await enterPassword();
  await page.getByLabel("6-digit code").fill("123456");
  await page.getByRole("button", { name: "Log in" }).click();
  await expect(page).toHaveURL("/appointments");
});

test("scripts run only with the nonce of the response", async ({ page }) => {
  const policies = await Promise.all(["/login", "/login", "/chat/x"].map(async (path) => (await page.request.get(path)).headers()["content-security-policy"] ?? ""));
  for (const policy of policies) {
    expect(policy).toMatch(/script-src 'self' 'nonce-[\w+/=]{20,}' 'strict-dynamic'(;| )/);
    expect(policy.split("style-src")[0]).not.toContain("unsafe-inline");
  }
  expect(new Set(policies.map((policy) => /nonce-([^']+)/.exec(policy)?.[1])).size).toBe(3);
});

test("a forgotten password is replaced through the e-mailed link", async ({ page, context }) => {
  await new FakeBackend("RECEPTIONIST").attach(context, false);
  await page.goto("/login");
  await page.getByRole("link", { name: "Forgot your password?" }).click();
  await expect(page).toHaveURL("/forgot-password");
  await page.getByLabel("Email").fill("user@city.test");
  await page.getByRole("button", { name: "Send link" }).click();
  await expect(page.getByText("If user@city.test has an account")).toBeVisible();

  await page.goto("/reset-password#token=used");
  await page.getByLabel("New password").fill("a-new-password");
  await page.getByRole("button", { name: "Change password" }).click();
  await expect(page.getByText("already used")).toBeVisible();
  await expect(page.getByRole("link", { name: "Request a new link" })).toBeVisible();

  await page.goto("about:blank");
  await page.goto("/reset-password#token=good");
  await page.getByLabel("New password").fill("a-new-password");
  await page.getByRole("button", { name: "Change password" }).click();
  await expect(page.getByText("Your password is changed")).toBeVisible();
});

test("tabs opened together never use a refresh token twice", async ({ context }) => {
  const backend = new FakeBackend("RECEPTIONIST");
  await backend.attach(context);
  const tabs = await Promise.all([1, 2, 3, 4].map(() => context.newPage()));
  await Promise.all(tabs.map((tab) => tab.goto("/patients")));
  for (const tab of tabs) {
    await expect(tab.getByRole("cell", { name: "Asha Verma", exact: true })).toBeVisible();
  }
  expect(backend.reuseDetected).toBe(false);

  await tabs[0]?.getByRole("button", { name: "Log out" }).click();
  for (const tab of tabs) {
    await expect(tab).toHaveURL("/login");
  }
});

test("a role can't open another role's page", async ({ page, context }) => {
  await new FakeBackend("RECEPTIONIST").attach(context);
  await page.goto("/staff");
  await expect(page).toHaveURL("/appointments");
  await expect(page.getByRole("link", { name: "Staff" })).toHaveCount(0);
});

test("book a free time on the board, then cancel it", async ({ page, context }) => {
  const backend = new FakeBackend("RECEPTIONIST");
  await backend.attach(context);
  await page.goto("/appointments");
  await page.getByRole("button", { name: "Next", exact: true }).click();
  // 10:00 in the hospital, although this browser is in New York.
  await page.getByRole("button", { name: "Book 10:00 with Dr. Meera Rao" }).click();
  await page.getByLabel("Find the patient").fill("asha");
  await page.getByRole("button", { name: /Asha Verma/ }).click();
  await page.getByLabel("Reason for the visit").fill("Check-up");
  await page.getByRole("button", { name: "Book appointment" }).click();
  await expect(page.getByRole("dialog")).toBeHidden();
  await expect(page.getByRole("button", { name: "Book 10:00 with Dr. Meera Rao" })).toHaveCount(0);
  expect(backend.appointments[0]?.startAt).toMatch(/T04:30:00/);

  await page.getByRole("button", { name: "10:00 Asha Verma" }).click();
  await page.getByRole("button", { name: "Cancel appointment" }).click();
  await page.getByRole("dialog").getByRole("button", { name: "Cancel appointment" }).click();
  await expect(page.getByRole("button", { name: "Book 10:00 with Dr. Meera Rao" })).toBeVisible();
  await page.getByRole("button", { name: "Show as list" }).click();
  await expect(page.getByRole("cell", { name: "Cancelled" })).toBeVisible();
});

test("a user changes the password and stays logged in", async ({ page, context }) => {
  await new FakeBackend("DOCTOR").attach(context);
  await page.goto("/account");
  await page.getByLabel("Current password").fill("wrong-password");
  await page.getByLabel("New password").fill("a-new-password");
  await page.getByRole("button", { name: "Change password" }).click();
  await expect(page.getByText("The current password is wrong")).toBeVisible();
  await page.getByLabel("Current password").fill("correct-password");
  await page.getByRole("button", { name: "Change password" }).click();
  await expect(page.getByText("Your password is changed.")).toBeVisible();
  await expect(page.getByLabel("New password")).toHaveValue("");
  await expect(page).toHaveURL("/account");
});

test("an admin chooses the language of messages", async ({ page, context }) => {
  const backend = new FakeBackend("HOSPITAL_ADMIN");
  await backend.attach(context);
  await page.goto("/settings");
  await page.getByLabel("Language of messages").selectOption({ label: "ಕನ್ನಡ" });
  await page.getByRole("button", { name: "Save settings" }).click();
  await expect(page.getByText("Saved.")).toBeVisible();
  expect(backend.language).toBe("KANNADA");
});

test("chat asks for confirmation in the chosen language", async ({ page, context }) => {
  const backend = new FakeBackend("RECEPTIONIST");
  await backend.attach(context);
  await page.goto("/assistant");
  await page.getByRole("button", { name: "Start conversation" }).click(); // stopped by the empty checkbox
  await expect(page.getByLabel("Message", { exact: true })).toHaveCount(0);
  await page.getByLabel("The caller knows that an AI helps, and agrees").check();
  await page.getByRole("button", { name: "Start conversation" }).click();
  await page.getByLabel("Message", { exact: true }).fill("अपॉइंटमेंट चाहिए");
  await page.getByRole("button", { name: "Send" }).click();
  await page.getByRole("button", { name: "हाँ" }).click();
  await expect(page.getByText("बुक हो गया है")).toBeVisible();
  await expect(page.getByRole("button", { name: "हाँ" })).toHaveCount(0);
  expect(backend.chat).toEqual(["अपॉइंटमेंट चाहिए", "हाँ"]);
});

test("an invitation link creates the account", async ({ page, context }) => {
  await new FakeBackend("DOCTOR").attach(context, false);
  await page.goto("/accept-invite#token=good");
  await page.getByLabel("Your name").fill("Dr. New");
  await page.getByLabel("Password").fill("long-enough");
  await page.getByRole("button", { name: "Create account" }).click();
  await expect(page.getByText("Log in as new@city.test")).toBeVisible();
  await page.goto("/accept-invite");
  await expect(page.getByText("This link is incomplete")).toBeVisible();
});

test("the board works on a phone without scrolling the page sideways", async ({ page, context }) => {
  await new FakeBackend("RECEPTIONIST").attach(context);
  await page.setViewportSize({ width: 375, height: 740 });
  await page.goto("/appointments");
  await expect(page.getByRole("group", { name: "Day board" })).toBeVisible();
  expect(await page.evaluate(() => document.documentElement.scrollWidth)).toBeLessThanOrEqual(375);
});

test("staff see the questions to call back about and close them", async ({ page, context }) => {
  const backend = new FakeBackend("RECEPTIONIST");
  const common = { sessionId: "s1", status: "OPEN", createdAt: new Date().toISOString(), closedAt: null, closedBy: null };
  backend.callbacks = [
    { ...common, id: "c1", phone: "+919123456789", language: "KANNADA", question: "ಪಾರ್ಕಿಂಗ್ ಇದೆಯಾ?" },
    { ...common, id: "c2", phone: null, language: "ENGLISH", question: "Do you take insurance?" },
  ];
  await backend.attach(context);
  await page.goto("/assistant");
  const section = page.getByRole("region", { name: "Call back (2)" });
  // The number is masked until staff say why they need it.
  await expect(section).toContainText("+••••••••6789");
  await expect(section.getByRole("link", { name: "+919123456789" })).toHaveCount(0);
  await section.getByRole("button", { name: "Show the number for: ಪಾರ್ಕಿಂಗ್ ಇದೆಯಾ?" }).click();
  const why = section.getByRole("form", { name: "Show the number for: ಪಾರ್ಕಿಂಗ್ ಇದೆಯಾ?" });
  await expect(why.getByLabel("Why do you need it?")).toHaveValue("CALLING_PATIENT");
  await why.getByRole("button", { name: "Show" }).click();
  await expect(section.getByRole("link", { name: "+919123456789" })).toHaveAttribute("href", "tel:+919123456789");
  expect(backend.reveals).toEqual([{ id: "c1", reason: "CALLING_PATIENT" }]);
  await section.getByRole("button", { name: "Mark as called: ಪಾರ್ಕಿಂಗ್ ಇದೆಯಾ?" }).click();
  await expect(page.getByText("ಪಾರ್ಕಿಂಗ್ ಇದೆಯಾ?")).toBeHidden();
  await page.getByRole("button", { name: "Mark as called: Do you take insurance?" }).click();
  await expect(page.getByRole("heading", { name: /Call back/ })).toBeHidden();
});

test("staff call the next patient from the day board and complete the token", async ({ page, context }) => {
  const backend = new FakeBackend("RECEPTIONIST");
  const day = new Intl.DateTimeFormat("en-CA", { timeZone: "Asia/Kolkata" }).format(new Date());
  for (const [id, name, hour] of [["a1", "Asha Verma", "09"], ["a2", "Ravi Kumar", "10"]] as const) {
    backend.appointments.push({
      id, patientId: "p1", patientName: name, patientPhone: "+919876543210", doctorId: "d1", doctorName: "Dr. Meera Rao", departmentId: "dep", departmentName: "Heart",
      startAt: `${day}T${hour}:00:00+05:30`, endAt: `${day}T${hour}:30:00+05:30`, status: "BOOKED", source: "STAFF", reason: null, cancelReason: null,
    }); // prettier-ignore
  }
  await backend.attach(context);
  await page.goto("/appointments");
  await expect(page.getByText("2 waiting")).toBeVisible();
  await page.getByRole("button", { name: "Call next patient of Dr. Meera Rao" }).click();
  await expect(page.getByText("Called: 1")).toBeVisible();
  await page.getByRole("button", { name: /Asha Verma.*Token 1 called/ }).click();
  const dialog = page.getByRole("dialog");
  await expect(dialog.getByText("Token 1, called")).toBeVisible();
  await expect(dialog.getByRole("button", { name: "Call again" })).toBeVisible();
  await dialog.getByRole("button", { name: "Mark as completed" }).click();
  await expect(page.getByText("Nobody called")).toBeVisible();
  await expect(page.getByText("1 waiting")).toBeVisible();
});
