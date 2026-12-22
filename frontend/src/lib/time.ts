/**
 * Appointments are shown in the hospital's time zone, whatever the computer is set to. Days are
 * "YYYY-MM-DD" strings, as in the API.
 */
export function formatTime(instant: string, zone: string): string {
  return new Intl.DateTimeFormat("en-GB", { timeZone: zone, hour: "2-digit", minute: "2-digit" }).format(
    new Date(instant),
  );
}

export function dayOf(instant: string | number, zone: string): string {
  return new Intl.DateTimeFormat("en-CA", { timeZone: zone, dateStyle: "short" }).format(new Date(instant));
}

/** Minutes since midnight. */
export function minuteOf(instant: string | number, zone: string): number {
  const [hours, minutes] = formatTime(new Date(instant).toISOString(), zone).split(":").map(Number);
  return (hours ?? 0) * 60 + (minutes ?? 0);
}

export function addDays(day: string, days: number): string {
  const date = new Date(`${day}T00:00:00Z`);
  date.setUTCDate(date.getUTCDate() + days);
  return date.toISOString().slice(0, 10);
}

export function formatDay(day: string, style: "long" | "short" = "long"): string {
  return new Intl.DateTimeFormat("en-GB", {
    timeZone: "UTC",
    weekday: style,
    day: "numeric",
    month: style,
    ...(style === "long" ? { year: "numeric" } : {}),
  }).format(new Date(`${day}T00:00:00Z`));
}

export function formatMoment(instant: string, zone: string): string {
  return `${formatDay(dayOf(instant, zone), "short")}, ${formatTime(instant, zone)}`;
}

export function formatMinute(minute: number): string {
  return `${String(Math.floor(minute / 60)).padStart(2, "0")}:${String(minute % 60).padStart(2, "0")}`;
}
