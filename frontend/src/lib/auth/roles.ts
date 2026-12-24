import type { Role } from "@/lib/api/types";

type Page = { href: string; label: string; roles: readonly Role[] };

/** Every page behind the login, in menu order. The backend enforces the same rules on its data. */
export const PAGES: readonly Page[] = [
  { href: "/hospitals", label: "Hospitals", roles: ["PLATFORM_ADMIN"] },
  { href: "/urgent", label: "Care queue", roles: ["NURSE"] },
  { href: "/schedule", label: "My schedule", roles: ["DOCTOR"] },
  { href: "/medicines", label: "Medicines", roles: ["DOCTOR", "NURSE"] },
  { href: "/appointments", label: "Appointments", roles: ["RECEPTIONIST", "HOSPITAL_ADMIN"] },
  { href: "/patients", label: "Patients", roles: ["RECEPTIONIST", "HOSPITAL_ADMIN"] },
  { href: "/assistant", label: "AI receptionist", roles: ["RECEPTIONIST", "HOSPITAL_ADMIN"] },
  { href: "/live", label: "Live conversations", roles: ["RECEPTIONIST", "HOSPITAL_ADMIN"] },
  { href: "/urgent", label: "Care queue", roles: ["RECEPTIONIST", "HOSPITAL_ADMIN"] },
  { href: "/blood", label: "Blood Finder", roles: ["RECEPTIONIST", "HOSPITAL_ADMIN"] },
  { href: "/outbox", label: "Sent messages", roles: ["RECEPTIONIST", "HOSPITAL_ADMIN"] },
  { href: "/doctors", label: "Doctors", roles: ["HOSPITAL_ADMIN"] },
  { href: "/departments", label: "Departments", roles: ["HOSPITAL_ADMIN"] },
  { href: "/information", label: "Information", roles: ["HOSPITAL_ADMIN"] },
  { href: "/staff", label: "Staff", roles: ["HOSPITAL_ADMIN"] },
  { href: "/access-log", label: "Access log", roles: ["HOSPITAL_ADMIN"] },
  { href: "/settings", label: "Settings", roles: ["HOSPITAL_ADMIN"] },
  { href: "/dev-tools", label: "Developer tools", roles: ["HOSPITAL_ADMIN"] },
  { href: "/account", label: "My account", roles: ["PLATFORM_ADMIN", "HOSPITAL_ADMIN", "RECEPTIONIST", "DOCTOR", "NURSE"] },
];

export const ROLE_NAMES: Record<Role, string> = {
  PLATFORM_ADMIN: "Platform admin",
  HOSPITAL_ADMIN: "Hospital admin",
  RECEPTIONIST: "Receptionist",
  DOCTOR: "Doctor",
  NURSE: "Nurse",
};

export const pagesFor = (role: Role) => PAGES.filter((page) => page.roles.includes(role));

/** Those who are told at once when a conversation with the AI receptionist sounds urgent. */
export const URGENT_CARE: readonly Role[] = ["NURSE", "RECEPTIONIST", "HOSPITAL_ADMIN"];

export const homeOf = (role: Role) => pagesFor(role)[0]?.href ?? "/login";

/** Unknown paths are not allowed, so a page missing from the list can't be opened by accident. */
export function mayOpen(role: Role, path: string): boolean {
  return pagesFor(role).some(({ href }) => path === href || path.startsWith(`${href}/`));
}
