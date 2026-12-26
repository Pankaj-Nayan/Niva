import { describe, expect, it } from "vitest";

import { mayOpen, pagesFor } from "@/lib/auth/roles";
import { type Entry, isHere, menuFor, placeOf } from "@/lib/auth/staff-menu";
import type { Role } from "@/lib/api/types";

const ROLES: Role[] = ["PLATFORM_ADMIN", "HOSPITAL_ADMIN", "RECEPTIONIST", "DOCTOR", "NURSE"];
const flat = (role: Role): Entry[] => menuFor(role).flatMap((section) => section.entries.flatMap((entry) => entry.children ?? [entry]));
const path = (entry: Entry) => entry.href.replace(/[?#].*$/, "");

describe("the staff menu", () => {
  it.each(ROLES)("shows %s every page they may open, and no other", (role) => {
    const shown = new Set(flat(role).map(path));
    for (const page of shown) expect(mayOpen(role, page)).toBe(true);
    // The account is on the card with the user's name
    expect([...shown].sort()).toEqual([...new Set(pagesFor(role).map((page) => page.href))].filter((href) => href !== "/account").sort());
  });

  it("has the administration only for hospital admins", () => {
    for (const role of ROLES) {
      expect(menuFor(role).some((section) => section.name === "Administration")).toBe(role === "HOSPITAL_ADMIN");
      expect(flat(role).some((entry) => /Developer tools|Access log|Settings|WhatsApp/.test(entry.label))).toBe(role === "HOSPITAL_ADMIN");
    }
  });

  it("marks one entry for every page", () => {
    for (const role of ROLES) {
      for (const entry of flat(role).filter((one) => !one.href.includes("#"))) {
        const booking = entry.href.includes("?book");
        expect(flat(role).filter((one) => isHere(one, path(entry), booking))).toEqual([entry]);
      }
    }
  });

  it("names the place of a page and of the pages below it", () => {
    expect(placeOf("/blood")).toEqual({ section: "Services", page: "Blood Finder" });
    expect(placeOf("/doctors/d1")).toEqual({ section: "Administration", page: "Doctors" });
    expect(placeOf("/appointments", true)).toEqual({ section: "Reception", page: "Book a visit" });
    expect(placeOf("/appointments")).toEqual({ section: "Services", page: "Appointments" });
    expect(placeOf("/account")).toEqual({ page: "My account" });
  });
});
