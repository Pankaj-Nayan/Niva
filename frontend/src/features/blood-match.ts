import { BLOOD_GROUPS, type BloodGroup } from "@/features/blood-texts";
import type { BloodBank } from "@/lib/api/types";

export type Position = { latitude: number; longitude: number };

/** What a family or a member of staff is looking for. It stays in the browser: only the group and the area go to the server. */
export type BloodRequest = {
  group: BloodGroup;
  units: number;
  /** City, area or PIN code, as typed. */
  area: string;
  position?: Position;
  hospital: string;
  urgent: boolean;
};

export const MAX_UNITS = 10;

/** Kilometres in a straight line. The way there is longer. */
export function distanceKm(from: Position, to: Position): number {
  const radians = (degrees: number) => (degrees * Math.PI) / 180;
  const across = Math.sin(radians(to.latitude - from.latitude) / 2) ** 2 + Math.cos(radians(from.latitude)) * Math.cos(radians(to.latitude)) * Math.sin(radians(to.longitude - from.longitude) / 2) ** 2;
  return 2 * 6371 * Math.asin(Math.min(1, Math.sqrt(across)));
}

export type RankedBank = BloodBank & { km?: number; inArea: boolean };

/** Whether a word of the typed city, area or PIN code is in the bank's address. */
function isIn(area: string, bank: BloodBank): boolean {
  const place = `${bank.name} ${bank.address} ${bank.district}`.toLowerCase();
  return area
    .toLowerCase()
    .split(/[\s,.·;/-]+/)
    .some((word) => word.length > 2 && place.includes(word));
}

/**
 * The nearest first. Banks whose source gives no position come after those with one, the ones in the typed area
 * first. When it's urgent, a bank that is open day and night goes before others that are as near. Otherwise the
 * order of the list stays.
 */
export function rankBanks(banks: BloodBank[], request?: Pick<BloodRequest, "area" | "position" | "urgent">): RankedBank[] {
  const ranked = banks.map((bank) => ({
    ...bank,
    km: request?.position && bank.latitude !== null && bank.longitude !== null ? distanceKm(request.position, { latitude: bank.latitude, longitude: bank.longitude }) : undefined,
    inArea: request ? isIn(request.area, bank) : false,
  }));
  if (!request) {
    return ranked;
  }
  // Whole kilometres: a bank that is always open isn't pushed down by a few hundred metres
  const near = (bank: RankedBank) => (bank.km === undefined ? Infinity : Math.round(bank.km));
  return ranked.sort(
    (a, b) =>
      (near(a) === near(b) ? 0 : near(a) - near(b)) || // Infinity - Infinity isn't a number
      Number(b.inArea) - Number(a.inArea) ||
      (request.urgent ? Number(b.openAllDay) - Number(a.openAllDay) : 0) ||
      (a.km ?? 0) - (b.km ?? 0),
  );
}

const antigens = (group: BloodGroup) => [...(group.split("_")[0] ?? "").replace("O", ""), ...(group.endsWith("POSITIVE") ? ["+"] : [])];

/**
 * From which groups red cells can in general be given to `group`: those without an antigen the patient lacks. For
 * information only. Niva never searches for another group than the one the doctor asked for.
 */
export function redCellsFrom(group: BloodGroup): BloodGroup[] {
  const known = antigens(group);
  return (Object.keys(BLOOD_GROUPS) as BloodGroup[]).filter((donor) => antigens(donor).every((antigen) => known.includes(antigen)));
}

/** The way to a bank, in the maps app or on the web. Only the bank's own public address is in the link. */
export function directionsTo(bank: BloodBank): string {
  const place = bank.latitude !== null && bank.longitude !== null ? `${bank.latitude},${bank.longitude}` : `${bank.name}, ${bank.address}, ${bank.district}`;
  return `https://www.google.com/maps/dir/?api=1&destination=${encodeURIComponent(place)}`;
}
