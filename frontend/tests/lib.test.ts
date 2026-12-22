import { describe, expect, test } from "vitest";

import { toApiError } from "@/lib/api/errors";
import { homeOf, mayOpen, PAGES } from "@/lib/auth/roles";
import { hospitalCode } from "@/lib/hospital-code";
import { addDays, dayOf, formatMoment, minuteOf } from "@/lib/time";

describe("problem details", () => {
  test("validation errors are kept per field", () => {
    const error = toApiError(400, { detail: "Request validation failed", errors: { phone: "is invalid" } });
    expect(error.fields).toEqual({ phone: "is invalid" });
    expect(error.message).toBe("Check the highlighted fields.");
  });
  test("the backend's explanation is shown", () => {
    expect(toApiError(409, { detail: "The slot was just taken" }).message).toBe("The slot was just taken");
  });
  test.each([undefined, "<html>", null, { detail: 5 }])("an unexpected body %j still gives a message", (body) => {
    expect(toApiError(502, body).message).toMatch(/Try again/);
  });
});

describe("roles", () => {
  test("each role opens only its own pages", () => {
    expect(mayOpen("DOCTOR", "/schedule")).toBe(true);
    expect(mayOpen("DOCTOR", "/patients")).toBe(false);
    expect(mayOpen("RECEPTIONIST", "/staff")).toBe(false);
    expect(mayOpen("HOSPITAL_ADMIN", "/doctors/123")).toBe(true);
    expect(mayOpen("HOSPITAL_ADMIN", "/doctors-export")).toBe(false);
    expect(mayOpen("PLATFORM_ADMIN", "/appointments")).toBe(false);
    expect(mayOpen("HOSPITAL_ADMIN", "/not-listed")).toBe(false);
  });
  test("every role has a start page it may open", () => {
    for (const role of new Set(PAGES.flatMap((page) => page.roles))) {
      expect(mayOpen(role, homeOf(role))).toBe(true);
    }
  });
});

describe("time in the hospital's zone", () => {
  test("late evening UTC is already the next day in India", () => {
    expect(dayOf("2027-01-05T20:00:00Z", "Asia/Kolkata")).toBe("2027-01-06");
    expect(minuteOf("2027-01-05T20:00:00Z", "Asia/Kolkata")).toBe(90);
    expect(formatMoment("2027-01-05T03:30:00Z", "Asia/Kolkata")).toMatch(/Tue,? 5 Jan, 09:00/);
  });
  test("days cross months and years", () => {
    expect(addDays("2026-12-31", 1)).toBe("2027-01-01");
    expect(addDays("2028-03-01", -1)).toBe("2028-02-29");
  });
});

describe("hospital code", () => {
  test.each([
    ["city-general", "city-general"],
    [" City-General ", "city-general"],
    ["https://niva.example/patient/city-general", "city-general"],
    ["https://niva.example/care/city-general/talk", "city-general"],
    ["niva.example/chat/city-general/?a=b#c", "city-general"],
  ])("%s is understood", (input, code) => expect(hospitalCode(input)).toBe(code));
  test.each(["", "City General", "https://other.example/", "../login", "/patient/%2e%2e", "a--b"])("%j is not a code", (input) => expect(hospitalCode(input)).toBeUndefined());
});
