import { describe, expect, test } from "vitest";

import { directionsTo, distanceKm, rankBanks, redCellsFrom } from "@/features/blood-match";
import type { BloodBank } from "@/lib/api/types";

const bank = (name: string, more: Partial<BloodBank> = {}): BloodBank => ({ id: name, name, address: "MG Road", district: "Mysuru", phone: null, openAllDay: false, latitude: null, longitude: null, source: "Test", verifiedOn: "2026-12-01", ...more });
const names = (banks: { name: string }[]) => banks.map((one) => one.name);
const HERE = { latitude: 12.3, longitude: 76.65 };

describe("how near a blood bank is", () => {
  test("the distance is that on the globe", () => {
    expect(distanceKm({ latitude: 12.2958, longitude: 76.6394 }, { latitude: 12.9716, longitude: 77.5946 })).toBeCloseTo(128, -1); // Mysuru to Bengaluru
    expect(distanceKm(HERE, HERE)).toBe(0);
  });

  test("the nearest comes first, those without a position last", () => {
    const list = [bank("unknown"), bank("far", { latitude: 13, longitude: 77.6 }), bank("near", { latitude: 12.31, longitude: 76.65 }), bank("unknown too")];
    const ranked = rankBanks(list, { area: "", position: HERE, urgent: false });
    expect(names(ranked)).toEqual(["near", "far", "unknown", "unknown too"]);
    expect(ranked[0]?.km).toBeCloseTo(1.1, 1);
    expect(ranked[2]?.km).toBeUndefined();
    expect(names(list)).toEqual(["unknown", "far", "near", "unknown too"]); // the list itself stays
  });

  test("a typed city or PIN code brings the banks there to the top", () => {
    const list = [bank("a"), bank("b", { district: "Mandya" }), bank("c", { address: "Lake Road, 570001" })];
    expect(names(rankBanks(list, { area: "mandya", urgent: false }))).toEqual(["b", "a", "c"]);
    expect(names(rankBanks(list, { area: "Nazarbad, 570001", urgent: false }))).toEqual(["c", "a", "b"]);
    expect(rankBanks(list, { area: "", urgent: false }).some((one) => one.inArea)).toBe(false);
  });

  test("when it is urgent, one that is always open goes before one that is as near", () => {
    const list = [bank("day", { latitude: 12.301, longitude: 76.65 }), bank("always", { latitude: 12.303, longitude: 76.65, openAllDay: true }), bank("always, far", { latitude: 12.9, longitude: 76.65, openAllDay: true })];
    expect(names(rankBanks(list, { area: "", position: HERE, urgent: false }))).toEqual(["day", "always", "always, far"]);
    expect(names(rankBanks(list, { area: "", position: HERE, urgent: true }))).toEqual(["always", "day", "always, far"]);
  });

  test("before a search the order of the list stays", () => {
    expect(names(rankBanks([bank("z"), bank("a")]))).toEqual(["z", "a"]);
  });

  test("the way there goes to the position, or else to the address", () => {
    expect(directionsTo(bank("a", HERE))).toMatch(/destination=12\.3%2C76\.65$/);
    expect(directionsTo(bank("A & B"))).toMatch(/destination=A%20%26%20B%2C%20MG%20Road%2C%20Mysuru$/);
  });
});

test("which groups can in general give red cells to which", () => {
  expect(redCellsFrom("O_NEGATIVE")).toEqual(["O_NEGATIVE"]);
  expect(redCellsFrom("O_POSITIVE")).toEqual(["O_POSITIVE", "O_NEGATIVE"]);
  expect(redCellsFrom("A_NEGATIVE")).toEqual(["A_NEGATIVE", "O_NEGATIVE"]);
  expect(redCellsFrom("A_POSITIVE")).toEqual(["A_POSITIVE", "A_NEGATIVE", "O_POSITIVE", "O_NEGATIVE"]);
  expect(redCellsFrom("B_NEGATIVE")).toEqual(["B_NEGATIVE", "O_NEGATIVE"]);
  expect(redCellsFrom("B_POSITIVE")).toEqual(["B_POSITIVE", "B_NEGATIVE", "O_POSITIVE", "O_NEGATIVE"]);
  expect(redCellsFrom("AB_NEGATIVE")).toEqual(["A_NEGATIVE", "B_NEGATIVE", "AB_NEGATIVE", "O_NEGATIVE"]);
  expect(redCellsFrom("AB_POSITIVE")).toHaveLength(8);
});
