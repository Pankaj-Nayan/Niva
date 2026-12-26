import type { Role } from "@/lib/api/types";
import { mayOpen } from "@/lib/auth/roles";

/** The numbers shown beside an entry of the menu. */
export type Count = "live" | "waiting" | "cases";

export type Entry = {
  /** The page, and for "Book a visit" a query that opens it ready for booking. */
  href: string;
  label: string;
  icon: IconName;
  count?: Count;
  /** Entries that open below this one. It then only opens and closes, and has no page of its own. */
  children?: Entry[];
};

export type Section = { name: string; entries: Entry[] };

/** Drawn for Niva: outlines on a 24 by 24 grid. */
export const ICONS = {
  live: "M4 5h11v8H8.5L5 16v-3H4zM18 9h2v8h-1v3l-3.5-3H10v-1",
  callback: "M6 4h3l1.5 4-2 1.5a11 11 0 0 0 5 5L15 12.5l4 1.5v3a2 2 0 0 1-2.2 2A15 15 0 0 1 4 6.2 2 2 0 0 1 6 4zM14.5 4H20v5.5M20 4l-5.5 5.5",
  book: "M4 6h16v7M4 6v14h9M4 10h16M8 3.5V6M16 3.5V6M18 15.5v6M15 18.5h6",
  messages: "M3.5 6h17v12h-17zM3.5 6.5 12 13l8.5-6.5",
  sent: "M21 4 3 11l6.5 2.5L12 20zM21 4 9.5 13.5",
  channels: "M12 12h.01M8.5 8.5a5 5 0 0 0 0 7M15.5 8.5a5 5 0 0 1 0 7M5.5 5.5a9 9 0 0 0 0 13M18.5 5.5a9 9 0 0 1 0 13",
  blood: "M12 3.5c3 4 5.5 7 5.5 10.300a5.5 5.5 0 0 1-11 0C6.5 10.5 9 7.5 12 3.5z",
  patients: "M9 11a3.5 3.5 0 1 0 0-7 3.5 3.5 0 0 0 0 7zM2.5 20c0-3.5 3-5.5 6.5-5.5s6.5 2 6.5 5.5M16 4.5a3.5 3.5 0 0 1 0 6.300M18 14.800c2 .8 3.5 2.5 3.5 5.2",
  appointments: "M4 6h16v14H4zM4 10h16M8 3.5V6M16 3.5V6M8 14h2M14 14h2M8 17h2",
  care: "M12 20s-7.5-4.5-7.5-10A4.3 4.3 0 0 1 12 7.3 4.3 4.3 0 0 1 19.5 10c0 5.5-7.5 10-7.5 10zM7 12h3l1.5-2.5 2 4.5 1.2-2H17",
  medicines: "M10 20a4.2 4.2 0 0 1-6-6l8-8a4.2 4.2 0 0 1 6 6zM8 10l6 6",
  schedule: "M12 20.5a8.5 8.5 0 1 0 0-17 8.5 8.5 0 0 0 0 17zM12 7.5V12l3 2",
  doctors: "M7 4v4a4 4 0 0 0 8 0V4M11 12v3a4.5 4.5 0 0 0 9 0v-1.5M20 13.5a1.7 1.7 0 1 0 0-3.4 1.7 1.7 0 0 0 0 3.400z",
  departments: "M4 20.5V6l8-3v17.5M12 9l8 2.5v9M2.5 20.5h19M7.5 9v.01M7.5 13v.01M7.5 17v.01M16 14.5v.01M16 17.5v.01",
  information: "M12 6.5C10 5 7 4.5 3.5 5v13.5c3.5-.5 6.5 0 8.5 1.5 2-1.5 5-2 8.5-1.5V5C17 4.5 14 5 12 6.5zM12 6.5V20",
  staff: "M12 11.5a4 4 0 1 0 0-8 4 4 0 0 0 0 8zM4.5 20.5c0-4 3.5-6 7.5-6s7.5 2 7.5 6",
  log: "M6 3.5h9l3.5 3.5v13.5H6zM9 11h6M9 14.5h6M9 18h3.5",
  settings: "M4 7h9M17 7h3M4 17h3M11 17h9M15 9.300a2.3 2.3 0 1 0 0-4.6 2.3 2.3 0 0 0 0 4.600zM9 19.300a2.3 2.3 0 1 0 0-4.6 2.3 2.3 0 0 0 0 4.600z",
  tools: "M8 7l-5 5 5 5M16 7l5 5-5 5M13.5 5l-3 14",
  hospitals: "M4 20.5V5h16v15.5M2.5 20.5h19M12 8v5M9.5 10.5h5M10 20.5V17h4v3.5",
} as const;

export type IconName = keyof typeof ICONS;

/**
 * The menu of the workspace. It only arranges the pages of roles.ts: a page a role may not open never shows, and
 * the backend checks every request on its own.
 */
const MENU: Section[] = [
  { name: "Platform", entries: [{ href: "/hospitals", label: "Hospitals", icon: "hospitals" }] },
  {
    name: "Reception",
    entries: [
      { href: "/live", label: "Live conversations", icon: "live", count: "live" },
      { href: "/assistant", label: "Callbacks & handovers", icon: "callback", count: "waiting" },
      { href: "/appointments?book", label: "Book a visit", icon: "book" },
      {
        href: "",
        label: "Messages",
        icon: "messages",
        children: [
          { href: "/outbox", label: "Sent messages", icon: "sent" },
          { href: "/settings#channels", label: "WhatsApp and Telegram", icon: "channels" },
        ],
      },
    ],
  },
  {
    name: "Services",
    entries: [
      { href: "/schedule", label: "My schedule", icon: "schedule" },
      { href: "/blood", label: "Blood Finder", icon: "blood" },
      { href: "/patients", label: "Patients", icon: "patients" },
      { href: "/appointments", label: "Appointments", icon: "appointments" },
      { href: "/urgent", label: "Care queue", icon: "care", count: "cases" },
      { href: "/medicines", label: "Medicines", icon: "medicines" },
    ],
  },
  {
    name: "Administration",
    entries: [
      { href: "/doctors", label: "Doctors", icon: "doctors" },
      { href: "/departments", label: "Departments", icon: "departments" },
      { href: "/information", label: "Information", icon: "information" },
      { href: "/staff", label: "Staff", icon: "staff" },
      { href: "/access-log", label: "Access log", icon: "log" },
      { href: "/settings", label: "Settings", icon: "settings" },
      { href: "/dev-tools", label: "Developer tools", icon: "tools" },
    ],
  },
];

const pathOf = (href: string) => href.replace(/[?#].*$/, "");

export function menuFor(role: Role): Section[] {
  const open = (entries: Entry[]): Entry[] =>
    entries.flatMap((entry) => {
      if (!entry.children) {
        return mayOpen(role, pathOf(entry.href)) ? [entry] : [];
      }
      const children = open(entry.children);
      return children.length > 0 ? [{ ...entry, children }] : [];
    });
  return MENU.map((section) => ({ ...section, entries: open(section.entries) })).filter((section) => section.entries.length > 0);
}

/** Whether an entry is the page being shown. "Book a visit" and "Appointments" are the same page, told apart by the query. */
export function isHere(entry: Entry, path: string, booking: boolean): boolean {
  if (entry.href.includes("#")) {
    return false; // a part of a page that has an entry of its own
  }
  const page = pathOf(entry.href);
  return (path === page || path.startsWith(`${page}/`)) && (page !== "/appointments" || entry.href.includes("?") === booking);
}

const entriesOf = (section: Section) => section.entries.flatMap((entry) => entry.children ?? [entry]);

/** The section and name of a page, for the line at the top. */
export function placeOf(path: string, booking = false): { section?: string; page: string } | undefined {
  for (const section of MENU) {
    const entry = entriesOf(section).find((one) => isHere(one, path, booking));
    if (entry) {
      return { section: section.name, page: entry.label };
    }
  }
  return path === "/account" ? { page: "My account" } : undefined;
}

export const sectionOf = (path: string) => placeOf(path)?.section;
