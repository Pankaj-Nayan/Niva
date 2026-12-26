"use client";

import { useQuery } from "@tanstack/react-query";
import Link from "next/link";
import { usePathname, useSearchParams } from "next/navigation";
import { type ReactNode, useEffect, useId, useRef, useState } from "react";

import { NivaMark, NivaSign } from "@/components/brand";
import { useOpenCases } from "@/features/urgent";
import { api, call } from "@/lib/api/client";
import type { components } from "@/lib/api/schema";
import type { Role, User } from "@/lib/api/types";
import { homeOf, ROLE_NAMES } from "@/lib/auth/roles";
import { logout } from "@/lib/auth/session";
import { type Count, type Entry, ICONS, type IconName, isHere, menuFor, placeOf } from "@/lib/auth/staff-menu";
import { useHospital, useWorkload } from "@/lib/queries";
import { rememberCollapsed, useCollapsed } from "@/lib/sidebar-choice";

type Counts = Partial<Record<Count, number>>;

const COUNT_NAMES: Record<Count, string> = { live: "going on", waiting: "to do", cases: "waiting" };

/**
 * The frame of the staff workspace: the menu in a column on the left, which can shrink to icons, and a line at the
 * top that says where you are. On a phone the menu opens over the page from a button at the top.
 */
export function StaffShell({ user, children }: { user: User; children: ReactNode }) {
  const small = useCollapsed();
  const drawer = useRef<HTMLDialogElement>(null);
  const [over, setOver] = useState(false);
  useEffect(() => {
    if (over && !drawer.current?.open) {
      drawer.current?.showModal();
    }
  }, [over]);
  const frontDesk = user.role === "RECEPTIONIST" || user.role === "HOSPITAL_ADMIN";
  const workload = useWorkload(frontDesk).data;
  const cases = useOpenCases(frontDesk || user.role === "NURSE").data;
  const counts: Counts = {
    live: workload?.live,
    waiting: workload && workload.callbacks + workload.handovers,
    cases: cases?.filter((careCase) => careCase.state !== "TAKEN").length,
  };
  return (
    <div className={`aqua-wall min-h-dvh md:grid ${small ? "md:grid-cols-[4.75rem_minmax(0,1fr)]" : "md:grid-cols-[17rem_minmax(0,1fr)]"}`}>
      <a href="#content" className="absolute z-40 bg-sheet p-3 not-focus:sr-only">
        Skip to content
      </a>
      <div className="side-wall sticky top-0 z-20 hidden h-dvh md:block">
        <Menu user={user} counts={counts} small={small} />
      </div>
      <dialog
        ref={drawer}
        aria-label="Menu"
        onClose={() => setOver(false)}
        onClick={(event) => event.target === drawer.current && drawer.current.close()}
        className="side-wall m-0 h-dvh max-h-none w-72 max-w-[85vw] text-ink md:hidden"
      >
        {over && <Menu user={user} counts={counts} small={false} onLeave={() => drawer.current?.close()} />}
      </dialog>
      <div className="flex min-w-0 flex-col">
        <TopBar role={user.role} onMenu={() => setOver(true)} />
        <main id="content" className="w-full max-w-[96rem] min-w-0 px-4 py-6 md:px-10 md:py-8">
          {children}
        </main>
      </div>
    </div>
  );
}

function TopBar({ role, onMenu }: { role: Role; onMenu: () => void }) {
  const path = usePathname();
  const place = placeOf(path, useSearchParams().has("book"));
  return (
    <header className="sticky top-0 z-10 flex min-h-14 items-center gap-2 border-b border-white/80 bg-[#e6faff] px-2 shadow-[0_6px_20px_-14px_rgb(10_45_90/0.4)] md:px-10">
      <button type="button" aria-label="Open the menu" onClick={onMenu} className="grid size-11 shrink-0 place-items-center rounded-xl text-navy hover:bg-accent-tint md:hidden">
        <Icon path="M4 7h16M4 12h16M4 17h16" />
      </button>
      <NivaMark className="mr-1 size-7 shrink-0 md:hidden" />
      {place && (
        <nav aria-label="Where you are" className="min-w-0 truncate">
          {place.section && <span className="text-ink-soft max-md:hidden">{place.section} / </span>}
          <span aria-current="page" className="font-semibold text-navy">
            {place.page}
          </span>
        </nav>
      )}
      {role === "HOSPITAL_ADMIN" && <ModelBadge />}
    </header>
  );
}

type DevTools = components["schemas"]["DevToolsResponse"];

const MODELS = {
  LIVE: { text: "Real AI model", look: "bg-linen text-linen-deep" },
  SIMULATED: { text: "Mock AI model", look: "bg-iodine-tint text-iodine" },
  OFF: { text: "AI model off", look: "bg-iodine-tint text-iodine" },
  UNREACHABLE: { text: "AI not answering", look: "bg-iodine-tint text-iodine" },
};

/** For admins: whether a real language model answers patients, as the developer tools say. Never a key. */
function ModelBadge() {
  const tools = useQuery({ queryKey: ["dev-tools"], queryFn: () => call<DevTools>(api.GET("/api/v1/dev-tools/services")), staleTime: 5 * 60_000 });
  const mode = tools.data?.services.find((service) => service.name === "AI receptionist")?.mode;
  if (!mode) {
    return null;
  }
  const { text, look } = MODELS[mode];
  return (
    <Link href="/dev-tools" className="ml-auto flex min-h-11 shrink-0 items-center rounded-full px-1 underline-offset-4 hover:underline">
      <span className={`inline-flex items-center gap-1.5 rounded-full px-2.5 py-0.5 text-sm font-medium ${look}`}>
        <span aria-hidden="true" className="size-1.5 rounded-full bg-current" />
        {text}
      </span>
    </Link>
  );
}

type MenuProps = { user: User; counts: Counts; small: boolean; /** On a phone: closes the menu over the page. */ onLeave?: () => void };

function Menu({ user, counts, small, onLeave }: MenuProps) {
  const path = usePathname();
  const booking = useSearchParams().has("book");
  const [closed, setClosed] = useState<readonly string[]>([]);
  const id = useId();
  return (
    <div className={`flex h-full flex-col ${small ? "items-center px-2" : "px-3"} py-3`}>
      <div className={small ? "" : "flex items-start justify-between gap-2 px-1"}>
        {small ? (
          <Link href={homeOf(user.role)} aria-label="Niva, start page" className="grid size-11 place-items-center rounded-xl hover:bg-white/70">
            <NivaMark className="size-8" />
          </Link>
        ) : (
          <div className="min-w-0">
            <div className="flex items-center gap-2.5">
              <NivaSign href={homeOf(user.role)} />
              <span className="rounded-full bg-[#c4e6f6] px-2 py-0.5 text-xs font-bold tracking-wider text-accent-deep">STAFF</span>
            </div>
            {user.hospitalId && <HospitalName />}
          </div>
        )}
        {onLeave && (
          <button type="button" aria-label="Close the menu" onClick={onLeave} className="grid size-11 shrink-0 place-items-center rounded-xl hover:bg-white/50">
            <Icon path="M6 6l12 12M18 6 6 18" />
          </button>
        )}
      </div>
      <nav aria-label="Main" className="mt-3 -mx-1 min-h-0 grow overflow-y-auto px-1 pb-2">
        {menuFor(user.role).map((section, index) => {
          const open = small || !closed.includes(section.name);
          return (
            <div key={section.name} className={index > 0 ? (small ? "mt-2 border-t border-rule pt-2" : "mt-3") : ""}>
              {!small && (
                <button
                  type="button"
                  aria-expanded={open}
                  aria-controls={`${id}-${index}`}
                  onClick={() => setClosed(open ? [...closed, section.name] : closed.filter((name) => name !== section.name))}
                  className="eyebrow flex min-h-11 w-full items-center justify-between rounded-xl px-3 hover:bg-white/60"
                >
                  {section.name}
                  <Chevron open={open} />
                </button>
              )}
              <ul id={`${id}-${index}`} hidden={!open} className={LIST}>
                {section.entries.map((entry) => (
                  <li key={entry.label}>
                    {entry.children ? <Group entry={entry} small={small} path={path} booking={booking} onLeave={onLeave} /> : <Item entry={entry} here={isHere(entry, path, booking)} count={entry.count && counts[entry.count]} small={small} onLeave={onLeave} />}
                  </li>
                ))}
              </ul>
            </div>
          );
        })}
      </nav>
      <UserCard user={user} small={small} here={path === "/account"} onLeave={onLeave} />
      {!onLeave && (
        <button type="button" aria-expanded={!small} aria-label={small ? "Expand the menu" : undefined} title={small ? "Expand the menu" : undefined} onClick={() => rememberCollapsed(!small)} className={`mt-2 flex min-h-11 items-center gap-3 rounded-xl text-sm text-ink-soft hover:bg-white/70 ${small ? "w-11 justify-center" : "px-3"}`}>
          <Icon path={small ? "M4 4.5h16v15H4zM9 4.5v15M13 9l3 3-3 3" : "M4 4.5h16v15H4zM9 4.5v15M16 9l-3 3 3 3"} />
          {!small && "Collapse"}
        </button>
      )}
    </div>
  );
}

const LIST = "grid grid-cols-[minmax(0,1fr)] gap-0.5";
const ITEM = "flex min-h-11 items-center rounded-xl text-left text-[0.90625rem] font-medium outline-offset-[-3px]";

type ItemProps = { entry: Entry; here: boolean; count?: number; small: boolean; child?: boolean; onLeave?: () => void };

function Item({ entry, here, count, small, child = false, onLeave }: ItemProps) {
  const badge = count !== undefined && count > 0 && entry.count !== undefined;
  return (
    <Link
      href={entry.href}
      onClick={onLeave}
      aria-current={here ? "page" : undefined}
      title={small ? entry.label : undefined}
      className={`${ITEM} relative ${small ? "w-11 justify-center" : `w-full gap-2.5 ${child ? "pr-2.5 pl-10" : "px-2.5"}`} ${here ? "here" : "border border-transparent text-ink hover:bg-white/70 hover:text-navy"}`}
    >
      <Icon name={entry.icon} className={here ? "text-accent" : "text-ink-soft"} />
      <span className={small ? "sr-only" : "min-w-0 grow truncate"}>{entry.label}</span>
      {badge && (
        <span className={`grid h-5 min-w-5 place-items-center rounded-full bg-[#c5e4f6] px-1.5 text-xs font-bold text-accent-deep ${small ? "absolute -top-0.5 -right-0.5" : ""}`}>
          {count}
          <span className="sr-only"> {COUNT_NAMES[entry.count!]}</span>
        </span>
      )}
    </Link>
  );
}

/** An entry that opens others below it. In the small menu, which has no room for that, they stand on their own. */
function Group({ entry, small, path, booking, onLeave }: { entry: Entry; small: boolean; path: string; booking: boolean; onLeave?: () => void }) {
  const id = useId();
  const inside = entry.children!.some((child) => isHere(child, path, booking));
  const [choice, setChoice] = useState<boolean>();
  const open = choice ?? inside;
  const items = entry.children!.map((child) => (
    <li key={child.href}>
      <Item entry={child} here={isHere(child, path, booking)} small={small} child={!small} onLeave={onLeave} />
    </li>
  ));
  if (small) {
    return <ul className={LIST}>{items}</ul>;
  }
  return (
    <>
      <button type="button" aria-expanded={open} aria-controls={id} onClick={() => setChoice(!open)} className={`${ITEM} w-full gap-2.5 border border-transparent px-2.5 text-ink hover:bg-white/70 hover:text-navy`}>
        <Icon name={entry.icon} className="text-ink-soft" />
        <span className="grow">{entry.label}</span>
        <Chevron open={open} />
      </button>
      <ul id={id} hidden={!open} className={LIST}>
        {items}
      </ul>
    </>
  );
}

function UserCard({ user, small, here, onLeave }: { user: User; small: boolean; here: boolean; onLeave?: () => void }) {
  const initials = user.displayName
    .replace(/^(dr|mr|mrs|ms)\.?\s+/i, "")
    .split(/\s+/)
    .slice(0, 2)
    .map((word) => word[0]?.toUpperCase())
    .join("");
  const account = (
    <Link href="/account" onClick={onLeave} aria-current={here ? "page" : undefined} title={small ? "My account" : undefined} className="flex min-h-11 min-w-0 grow items-center gap-2.5 rounded-xl hover:bg-accent-tint">
      <span aria-hidden="true" className="grid size-9 shrink-0 place-items-center rounded-full bg-accent-deep text-sm font-bold text-white">
        {initials}
      </span>
      <span className={small ? "sr-only" : "min-w-0 leading-tight"}>
        <span className="block truncate font-semibold text-navy">{user.displayName}</span>
        <span className="flex items-center gap-1.5 text-[0.8125rem] whitespace-nowrap text-ink-soft">
          {ROLE_NAMES[user.role]}
          {user.hospitalId && <DemoTag />}
        </span>
        <span className="sr-only">My account</span>
      </span>
    </Link>
  );
  const leave = (
    <button type="button" aria-label="Log out" title="Log out" onClick={() => void logout().catch(() => undefined)} className="grid size-11 shrink-0 place-items-center rounded-xl text-ink hover:bg-accent-tint">
      <Icon path="M10 4.5H5v15h5M14.5 8l4 4-4 4M18 12H9.5" />
    </button>
  );
  return small ? (
    <div className="mt-2 grid justify-items-center gap-1 border-t border-rule pt-2">
      {account}
      {leave}
    </div>
  ) : (
    <div className="mt-2 flex items-center rounded-2xl border border-white bg-[#eafbff] py-2 pr-0.5 pl-2.5 shadow-card">
      {account}
      {leave}
    </div>
  );
}

function HospitalName() {
  return <p className="min-h-6 truncate text-sm text-ink-soft">{useHospital().data?.name}</p>;
}

/** Shown where the backend runs with the demo profile, so nobody takes its invented patients for real ones. */
function DemoTag() {
  return useHospital().data?.demo ? <span className="rounded-full bg-accent-tint px-1.5 text-[0.6875rem] font-bold tracking-wide text-accent-deep">DEMO</span> : null;
}

function Chevron({ open }: { open: boolean }) {
  return <Icon path="m7 10 5 5 5-5" className={`size-4 text-ink-soft transition-transform ${open ? "rotate-180" : ""}`} />;
}

function Icon({ name, path, className = "" }: { name?: IconName; path?: string; className?: string }) {
  return (
    <svg aria-hidden="true" viewBox="0 0 24 24" className={`shrink-0 fill-none stroke-current stroke-[1.7] [stroke-linecap:round] [stroke-linejoin:round] ${className.includes("size-") ? "" : "size-5"} ${className}`}>
      <path d={path ?? ICONS[name!]} />
    </svg>
  );
}
