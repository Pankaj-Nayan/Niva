import { expect, test, type Page } from "@playwright/test";

import { FakeBackend } from "./fake-backend";

const BANK = { id: "bb0", name: "District Blood Centre", address: "MG Road", district: "Mysuru", phone: "0821 244 0000", openAllDay: true, source: "State blood bank directory", verifiedOn: "2026-12-01" };

function donor(id: string, fullName: string, sharePhone: boolean, district = "Mysuru") {
  return { id, fullName, phone: `+9190000000${id.slice(-2)}`, bloodGroup: "O_POSITIVE", district, sharePhone, active: true, self: false, consentAt: "2026-12-01T10:00:00Z", timesShared: 0 };
}

async function verify(page: Page) {
  await page.getByLabel("Mobile number").fill("9123456789");
  await page.getByRole("button", { name: "Send code" }).click();
  await page.getByLabel("6-digit code").fill("123456");
  await page.getByRole("button", { name: "Continue" }).click();
}

test.describe("patients", () => {
  test.use({ viewport: { width: 360, height: 640 } });

  test("anyone sees the blood banks; donors' first names and numbers need a verified number and their consent", async ({ page, context }) => {
    const backend = new FakeBackend("RECEPTIONIST");
    backend.banks = [BANK];
    backend.donors = [donor("bd01", "Ravi Kumar", true), donor("bd02", "Sunita Rao", false), donor("bd03", "Imran Khan", true)];
    backend.contactsLeft = 1;
    await backend.attach(context, false);

    await page.goto("/care/city-general/blood");
    const bank = page.getByRole("listitem", { name: "District Blood Centre" });
    await expect(bank).toContainText("MG Road, Mysuru · Open 24 hours");
    await expect(bank).toContainText("From State blood bank directory, checked on 1 December 2026");
    await expect(bank.getByRole("link", { name: "Call 0821 244 0000" })).toHaveAttribute("href", "tel:08212440000");
    await expect(page.getByRole("button", { name: "Find donors" })).toHaveCount(0); // not without a verified number

    await page.getByRole("link", { name: "My Care", exact: true }).click(); // not "My care" in the bar
    await verify(page);
    await page.getByRole("navigation", { name: "Main" }).getByRole("link", { name: "Home" }).click();
    await page.getByRole("link", { name: "Blood Finder" }).click();
    await page.getByLabel("Blood group the doctor asked for").selectOption("O_POSITIVE");
    await page.getByRole("button", { name: "Find donors" }).click();

    const found = page.getByRole("list", { name: "Volunteer donors" });
    await expect(found.getByRole("listitem")).toHaveText([/Ravi/, /Imran/]);
    await expect(found).not.toContainText("Kumar"); // first names only
    await expect(page.getByText("1 more donor of this group wants only the hospital to call them.")).toBeVisible();
    await expect(page.getByText("+91900000000")).toHaveCount(0);

    await found.getByRole("listitem", { name: "Ravi" }).getByRole("button", { name: "Get number" }).click();
    await expect(found.getByRole("link", { name: "Call +919000000001" })).toHaveAttribute("href", "tel:+919000000001");
    await found.getByRole("listitem", { name: "Imran" }).getByRole("button", { name: "Get number" }).click();
    await expect(page.getByText("You have had today's donor numbers. Please ask the hospital.")).toBeVisible();
    expect(backend.donors.map((d) => d.timesShared)).toEqual([1, 0, 0]);
    expect(await page.evaluate(() => document.documentElement.scrollWidth)).toBeLessThanOrEqual(360);
  });

  test("a patient becomes a donor only with consent, changes their mind about sharing, and stops", async ({ page, context }) => {
    const backend = new FakeBackend("RECEPTIONIST");
    await backend.attach(context, false);
    await page.goto("/care/city-general/my-care");
    await verify(page);
    await page.getByRole("navigation", { name: "Main" }).getByRole("link", { name: "Home" }).click();
    await page.getByRole("link", { name: "Blood Finder" }).click();
    await expect(page.getByText("The hospital has not added a list of blood banks yet.")).toBeVisible();

    await page.getByLabel("Your name").fill("Asha Verma");
    await page.getByLabel("Your blood group").selectOption("B_NEGATIVE");
    await page.getByLabel("Your district").fill("Mysuru");
    await page.getByRole("button", { name: "Register as a donor" }).click();
    expect(backend.donors).toHaveLength(0); // the browser asks for the consent first
    await page.getByLabel("I agree to be asked to give blood. I can stop at any time.").check();
    await page.getByRole("button", { name: "Register as a donor" }).click();
    await expect(page.getByText("You are registered as a donor.")).toBeVisible();
    expect(backend.donors[0]).toMatchObject({ fullName: "Asha Verma", bloodGroup: "B_NEGATIVE", sharePhone: false, self: true });

    await page.getByLabel("People looking for blood may get my number").check();
    await page.getByLabel("I agree to be asked to give blood. I can stop at any time.").check();
    await page.getByRole("button", { name: "Save changes" }).click();
    await expect.poll(() => backend.donors[0]?.sharePhone).toBe(true);

    await page.getByRole("button", { name: "Stop being a donor" }).click();
    await expect(page.getByRole("button", { name: "Register as a donor" })).toBeVisible();
    expect(backend.donors[0]?.active).toBe(false);
  });
});

test("a receptionist sees donor numbers masked, registers a donor who consented and withdraws one; only admins import blood banks", async ({ page, context }) => {
  const backend = new FakeBackend("RECEPTIONIST");
  backend.donors = [donor("bd01", "Ravi Kumar", true)];
  await backend.attach(context);
  await page.goto("/blood");
  await expect(page.getByRole("heading", { name: "Blood Finder", level: 1 })).toBeVisible();
  await expect(page.getByText("Import blood banks")).toHaveCount(0);
  await expect(page.getByText("No blood banks yet. An admin imports the list.")).toBeVisible();

  // Numbers are masked until the receptionist says why; the access log keeps the reason.
  const ravi = page.getByRole("row", { name: /Ravi Kumar/ });
  await expect(ravi).toContainText("+••••••••0001");
  await expect(ravi).not.toContainText("+919000000001");
  await ravi.getByRole("button", { name: "Show the number of Ravi Kumar" }).click();
  await ravi.getByRole("form", { name: "Show the number of Ravi Kumar" }).getByRole("button", { name: "Show" }).click();
  await expect(ravi.getByRole("link", { name: "+919000000001" })).toBeVisible();
  expect(backend.reveals).toEqual([{ id: "bd01", reason: "CALLING_PATIENT" }]);

  await page.getByLabel("Full name").fill("Meena Shetty");
  await page.getByLabel("Phone number").fill("+919811112222");
  await page.getByLabel("Blood group", { exact: true }).last().selectOption("A_POSITIVE");
  await page.getByLabel("District").fill("Udupi");
  await page.getByLabel("The donor agrees to be asked for blood, and knows they can stop at any time.").check();
  await page.getByRole("button", { name: "Register donor" }).click();
  await expect(page.getByRole("cell", { name: "Meena Shetty", exact: true })).toBeVisible();
  expect(backend.donors[0]).toMatchObject({ fullName: "Meena Shetty", sharePhone: false, self: false });
  await expect(page.getByRole("row", { name: /Meena Shetty/ })).toContainText("No, the hospital calls");

  await page.getByRole("row", { name: /Ravi Kumar/ }).getByRole("button", { name: "Withdraw" }).click();
  await expect(page.getByRole("row", { name: /Ravi Kumar/ })).toContainText("Withdrawn");

  await page.getByLabel("Blood group", { exact: true }).first().selectOption("A_POSITIVE");
  await expect(page.getByRole("row", { name: /Ravi Kumar/ })).toHaveCount(0);
});

test("an admin imports the blood banks from a verified CSV file", async ({ page, context }) => {
  const backend = new FakeBackend("HOSPITAL_ADMIN");
  await backend.attach(context);
  await page.goto("/blood");

  await page.getByLabel("CSV file").setInputFiles({ name: "banks.csv", mimeType: "text/csv", buffer: Buffer.from("name,address,district\nBad Bank,MG Road,Mysuru\n") });
  await expect(page.getByText("The file has no column open_all_day, verified_on.")).toBeVisible();
  await page.getByLabel("CSV file").setInputFiles({ name: "banks.csv", mimeType: "text/csv", buffer: Buffer.from("name,address,district,open_all_day,verified_on\nBad Bank,,Mysuru,no,2026-12-01\n") });
  await expect(page.getByText("Line 2 needs a name, address, district and a verified_on date as YYYY-MM-DD.")).toBeVisible();

  const csv = 'name,address,district,phone,open_all_day,verified_on\n"District Blood Centre","MG Road, Mysuru",Mysuru,0821 244 0000,yes,2026-12-01\nRed Cross,Lake Road,Mandya,,no,2026-11-20\n';
  await page.getByLabel("CSV file").setInputFiles({ name: "banks.csv", mimeType: "text/csv", buffer: Buffer.from(csv) });
  await page.getByLabel("Source").fill("State blood bank directory");
  await page.getByRole("button", { name: "Import 2 blood banks" }).click();
  await expect(page.getByRole("cell", { name: /District Blood Centre/ })).toBeVisible();
  await expect(page.getByText("From State blood bank directory.")).toBeVisible();
  expect(backend.banks).toMatchObject([
    { name: "District Blood Centre", address: "MG Road, Mysuru", phone: "0821 244 0000", openAllDay: true },
    { name: "Red Cross", phone: null, openAllDay: false, verifiedOn: "2026-11-20" },
  ]);
});
