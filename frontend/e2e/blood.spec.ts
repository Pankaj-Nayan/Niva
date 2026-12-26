import { expect, test, type Page } from "@playwright/test";

import { FakeBackend } from "./fake-backend";

const BANK = { id: "bb0", name: "District Blood Centre", address: "MG Road", district: "Mysuru", phone: "0821 244 0000", openAllDay: true, latitude: 12.31, longitude: 76.65, source: "State blood bank directory", verifiedOn: "2026-12-01" };
const FAR = { ...BANK, id: "bb1", name: "City Blood Centre", address: "Station Road", district: "Mandya", phone: null, openAllDay: false, latitude: 12.52, longitude: 76.9 };
const NOWHERE = { ...FAR, id: "bb2", name: "Red Cross", address: "Lake Road, 570001", district: "Mysuru", latitude: null, longitude: null };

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
    await expect(bank).toContainText("MG Road, Mysuru");
    await expect(bank).toContainText("Open 24 hours");
    await expect(bank).toContainText("Stock not known: call and ask"); // never made up
    await expect(bank).toContainText("From State blood bank directory, checked on 1 December 2026");
    await expect(bank.getByRole("link", { name: "Call 0821 244 0000" })).toHaveAttribute("href", "tel:08212440000");
    await expect(page.getByRole("button", { name: "Find donors" })).toHaveCount(0); // not without a verified number

    await page.getByRole("link", { name: "My Care", exact: true }).click(); // not "My care" in the bar
    await verify(page);
    await page.getByRole("navigation", { name: "Main" }).getByRole("link", { name: "Home" }).click();
    await page.getByRole("link", { name: "Blood Finder" }).click();
    await page.getByRole("radio", { name: "O+" }).check();
    await expect(page.getByRole("button", { name: "Find donors" })).toHaveCount(0); // the blood banks come first
    await page.getByRole("button", { name: "Search" }).click();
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
  await expect(page.getByRole("heading", { name: "Import blood banks" })).toHaveCount(0);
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
  await page.getByLabel("Blood group", { exact: true }).selectOption("A_POSITIVE");
  await page.getByLabel("District").fill("Udupi");
  await page.getByLabel("The donor agrees to be asked for blood, and knows they can stop at any time.").check();
  await page.getByRole("button", { name: "Register donor" }).click();
  await expect(page.getByRole("cell", { name: "Meena Shetty", exact: true })).toBeVisible();
  expect(backend.donors[0]).toMatchObject({ fullName: "Meena Shetty", sharePhone: false, self: false });
  await expect(page.getByRole("row", { name: /Meena Shetty/ })).toContainText("No, the hospital calls");

  await page.getByRole("row", { name: /Ravi Kumar/ }).getByRole("button", { name: "Withdraw" }).click();
  await expect(page.getByRole("row", { name: /Ravi Kumar/ })).toContainText("Withdrawn");

  await page.getByLabel("Donors of group").selectOption("A_POSITIVE");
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

  await page.getByLabel("CSV file").setInputFiles({ name: "banks.csv", mimeType: "text/csv", buffer: Buffer.from("name,address,district,open_all_day,latitude,longitude,verified_on\nBad Bank,MG Road,Mysuru,no,12.3,,2026-12-01\n") });
  await expect(page.getByText("Line 2 needs a latitude from -90 to 90 and a longitude from -180 to 180, or neither.")).toBeVisible();

  const csv = 'name,address,district,phone,open_all_day,latitude,longitude,verified_on\n"District Blood Centre","MG Road, Mysuru",Mysuru,0821 244 0000,yes,12.31,76.65,2026-12-01\nRed Cross,Lake Road,Mandya,,no,,,2026-11-20\n';
  await page.getByLabel("CSV file").setInputFiles({ name: "banks.csv", mimeType: "text/csv", buffer: Buffer.from(csv) });
  await page.getByLabel("Source").fill("State blood bank directory");
  await page.getByRole("button", { name: "Import 2 blood banks" }).click();
  await expect(page.getByRole("listitem", { name: "District Blood Centre" })).toBeVisible();
  await expect(page.getByText("From State blood bank directory.")).toBeVisible();
  expect(backend.banks).toMatchObject([
    { name: "District Blood Centre", address: "MG Road, Mysuru", phone: "0821 244 0000", openAllDay: true, latitude: 12.31, longitude: 76.65 },
    { name: "Red Cross", phone: null, openAllDay: false, latitude: null, verifiedOn: "2026-11-20" },
  ]);
});

for (const [size, viewport] of [["a phone", { width: 390, height: 844 }], ["a desktop", { width: 1440, height: 900 }]] as const) {
  test(`on ${size}, the nearest blood bank comes first, and the location stays on the device`, async ({ page, context }) => {
    await page.setViewportSize(viewport);
    await context.grantPermissions(["geolocation"]);
    await context.setGeolocation({ latitude: 12.5218, longitude: 76.8951 }); // Mandya
    const backend = new FakeBackend("RECEPTIONIST");
    backend.banks = [BANK, NOWHERE, FAR];
    await backend.attach(context, false);
    const sent: string[] = [];
    page.on("request", (request) => sent.push(request.url() + (request.postData() ?? "")));
    await page.goto("/care/city-general/blood");
    await expect(page.getByRole("link", { name: "Call 108" })).toHaveAttribute("href", "tel:108");
    await expect(page.getByRole("link", { name: /Official stock: e-RaktKosh/ })).toHaveAttribute("href", "https://eraktkosh.mohfw.gov.in/");

    // Without a group there is nothing to search for
    await page.getByRole("button", { name: "Search" }).click();
    await expect(page.getByRole("heading", { name: "What to say when you call" })).toHaveCount(0);

    await page.getByRole("radio", { name: "A−" }).check();
    await page.getByRole("button", { name: "One unit more" }).click();
    await expect(page.getByRole("button", { name: "One unit less" })).toBeEnabled();
    await page.getByRole("button", { name: "Use my location" }).click();
    await expect(page.getByText("Nearest first. Your location stays on this device.")).toBeVisible();
    await page.getByLabel("Treating hospital (optional)").fill("City General");
    await page.getByLabel("Urgent").check();
    await page.getByRole("button", { name: "Search" }).click();

    await expect(page.getByRole("heading", { name: "A−, 2 units, urgent" })).toBeFocused();
    await expect(page.getByText("We need 2 units of A− blood for a patient at City General, urgently. Do you have it?")).toBeVisible();
    await expect(page.getByText("Red cells for A− can in general come from A−, O−.")).toBeVisible();
    await expect(page.getByText("General information only. Confirm it with the hospital")).toBeVisible();
    const banks = page.getByRole("list", { name: "Blood banks" }).getByRole("listitem");
    await expect(banks).toHaveText([/City Blood Centre.*About 0\.\d km/, /District Blood Centre.*About 3\d km/, /Red Cross/]);
    await expect(banks.nth(2)).not.toContainText("km"); // its source doesn't say where it is
    await expect(banks.nth(0).getByRole("link", { name: "Directions: City Blood Centre" })).toHaveAttribute("href", /destination=12\.52%2C76\.9$/);
    await expect(page.getByRole("heading", { name: "2. No blood bank has it? Ask volunteer donors" })).toBeVisible();
    await expect(page.getByRole("button", { name: "Find donors" })).toHaveCount(0); // needs a verified number
    expect(sent.filter((request) => request.includes("12.52") || request.includes("76.89"))).toEqual([]);

    // Typed instead: the banks of that area first
    await page.getByLabel("City, area or PIN code").fill("570001");
    await page.reload();
    await page.getByRole("radio", { name: "A−" }).check();
    await page.getByLabel("City, area or PIN code").fill("570001");
    await page.getByRole("button", { name: "Search" }).click();
    await expect(banks.first()).toContainText("Red Cross");
    await expect(banks.first()).toContainText("In your area");

    expect(await page.evaluate(() => document.documentElement.scrollWidth)).toBeLessThanOrEqual(viewport.width);
    const small = await page.locator("main form button, main form label:has(input[type=radio]), main form input:not([type=radio], [type=checkbox])").evaluateAll((all) => all.filter((one) => one.getBoundingClientRect().height < 44).length);
    expect(small).toBe(0);
  });
}

test("a refused location is explained, and typing a place still works", async ({ page, context }) => {
  const backend = new FakeBackend("RECEPTIONIST");
  backend.banks = [BANK];
  await backend.attach(context, false);
  await page.addInitScript(() => {
    navigator.geolocation.getCurrentPosition = (_, refused) => refused?.({ code: 1 } as GeolocationPositionError);
  });
  await page.goto("/care/city-general/blood");
  await page.getByRole("button", { name: "Use my location" }).click();
  await expect(page.getByText("Your location could not be found. Type your city or PIN code instead.")).toBeVisible();
});

test("with nobody in the typed area, donors of other areas are shown as such", async ({ page, context }) => {
  const backend = new FakeBackend("RECEPTIONIST");
  backend.donors = [donor("bd01", "Ravi Kumar", true, "Udupi")];
  await backend.attach(context, false);
  await page.goto("/care/city-general/my-care");
  await verify(page);
  await expect(page.getByRole("heading", { name: "Upcoming" }).or(page.getByText("no upcoming", { exact: false })).first()).toBeVisible();
  await page.getByRole("navigation", { name: "Main" }).getByRole("link", { name: "Blood Finder" }).click();
  await page.getByRole("radio", { name: "O+" }).check();
  await page.getByLabel("City, area or PIN code").fill("Mysuru");
  await page.getByRole("button", { name: "Search" }).click();
  await page.getByRole("button", { name: "Find donors" }).click();
  await expect(page.getByText("No donor in this area. These are in other areas.")).toBeVisible();
  await expect(page.getByRole("listitem", { name: "Ravi" })).toContainText("Udupi");
});

for (const [language, group, note] of [["HINDI", "डॉक्टर ने जो ब्लड ग्रुप बताया", "आपातकाल में पहले 108 पर कॉल करें।"], ["KANNADA", "ವೈದ್ಯರು ಕೇಳಿದ ರಕ್ತದ ಗುಂಪು", "ತುರ್ತು ಪರಿಸ್ಥಿತಿಯಲ್ಲಿ ಮೊದಲು 108ಕ್ಕೆ ಕರೆ ಮಾಡಿ."]] as const) {
  test(`the search works in ${language} on a phone, with the arrow keys`, async ({ page, context }) => {
    await page.setViewportSize({ width: 390, height: 844 });
    await context.addInitScript((chosen) => localStorage.setItem("niva-language", chosen), language);
    const backend = new FakeBackend("RECEPTIONIST");
    backend.banks = [BANK, FAR];
    await backend.attach(context, false);
    await page.goto("/care/city-general/blood");
    await expect(page.getByText(note)).toBeVisible();
    const groups = page.getByRole("group", { name: group });
    await groups.getByRole("radio", { name: "A+" }).focus();
    await page.keyboard.press("ArrowRight");
    await expect(groups.getByRole("radio", { name: "A−" })).toBeChecked();
    await page.keyboard.press("Enter"); // sends the form
    await expect(page.getByRole("heading", { name: /^A−, 1/ })).toBeFocused();
    expect(await page.evaluate(() => document.documentElement.scrollWidth)).toBeLessThanOrEqual(390);
  });
}

test("staff search with the same form, and get the donors of the group", async ({ page, context }) => {
  const backend = new FakeBackend("RECEPTIONIST");
  backend.banks = [BANK, FAR];
  backend.donors = [donor("bd01", "Ravi Kumar", true), { ...donor("bd02", "Sunita Rao", false), bloodGroup: "A_POSITIVE" }];
  await backend.attach(context);
  await page.goto("/blood");
  await expect(page.getByRole("button", { name: "Use my location" })).toHaveCount(0); // the desk doesn't move
  await expect(page.getByLabel("Treating hospital (optional)")).toHaveValue("City General");
  await expect(page.getByRole("row", { name: /Sunita Rao/ })).toBeVisible();
  await page.getByRole("radio", { name: "O+" }).check();
  await page.getByLabel("City, area or PIN code").fill("Mandya");
  await page.getByRole("button", { name: "Search" }).click();
  await expect(page.getByText("We need 1 unit of O+ blood for a patient at City General. Do you have it?")).toBeVisible();
  await expect(page.getByRole("list", { name: "Blood banks" }).getByRole("listitem").first()).toContainText("City Blood Centre");
  await expect(page.getByRole("row", { name: /Ravi Kumar/ })).toContainText("+••••••••0001"); // still masked
  await expect(page.getByRole("row", { name: /Sunita Rao/ })).toHaveCount(0);
});

test("only the patient pages may ask for the location", async ({ page, context }) => {
  await new FakeBackend("RECEPTIONIST").attach(context, false);
  const policy = async (address: string) => (await page.request.get(address)).headers()["permissions-policy"];
  expect(await policy("/care/city-general/blood")).toContain("geolocation=(self)");
  expect(await policy("/login")).toContain("geolocation=()");
  expect(await policy("/chat/city-general")).toContain("geolocation=()");
});
