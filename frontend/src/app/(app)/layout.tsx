"use client";

import Link from "next/link";
import { usePathname, useRouter } from "next/navigation";
import { useEffect, type ReactNode } from "react";

import { Button, Loading } from "@/components/ui";
import { UrgentAlerts } from "@/features/urgent";
import { homeOf, mayOpen, pagesFor, ROLE_NAMES, URGENT_CARE } from "@/lib/auth/roles";
import { logout, refresh } from "@/lib/auth/session";
import { useSession } from "@/lib/auth/use-session";
import { useHospital } from "@/lib/queries";
import type { User } from "@/lib/api/types";
import { useMutation } from "@tanstack/react-query";

/** Lets in only logged-in users whose role may open the page. */
export default function AppLayout({ children }: { children: ReactNode }) {
  const session = useSession();
  const path = usePathname();
  const router = useRouter();
  const retry = useMutation({ mutationFn: () => refresh() });
  const allowed = session.user !== undefined && mayOpen(session.user.role, path);

  useEffect(() => {
    if (session.status === "anonymous") {
      router.replace("/login");
    } else if (session.user && !allowed) {
      router.replace(homeOf(session.user.role));
    }
  }, [session, allowed, router]);

  if (!session.user || !allowed) {
    return (
      <main className="p-6">
        <Loading what="your workspace" />
        {session.status === "loading" && (
          <Button look="quiet" busy={retry.isPending} onClick={() => retry.mutate()}>
            Taking long? Try again
          </Button>
        )}
      </main>
    );
  }
  return (
    <div className="md:grid md:min-h-dvh md:grid-cols-[14rem_minmax(0,1fr)]">
      <a href="#content" className="absolute z-10 bg-sheet p-3 not-focus:sr-only">
        Skip to content
      </a>
      <Sidebar user={session.user} path={path} />
      <main id="content" className="min-w-0 px-4 py-6 md:px-8">
        {URGENT_CARE.includes(session.user.role) && <UrgentAlerts onUrgentPage={path === "/urgent"} />}
        {children}
      </main>
    </div>
  );
}

function Sidebar({ user, path }: { user: User; path: string }) {
  return (
    <div className="flex flex-col bg-gentian text-white md:sticky md:top-0 md:h-dvh">
      <div className="px-4 pt-4 md:px-5 md:pt-6">
        <p className="text-3xl font-semibold [font-stretch:80%]">Niva</p>
        {user.hospitalId && <HospitalName />}
      </div>
      <nav aria-label="Main" className="overflow-x-auto md:mt-6">
        <ul className="flex md:block">
          {pagesFor(user.role).map(({ href, label }) => {
            const current = path === href || path.startsWith(`${href}/`);
            return (
              <li key={href}>
                <Link
                  href={href}
                  aria-current={current ? "page" : undefined}
                  className="block whitespace-nowrap px-4 py-2.5 -outline-offset-4 outline-white hover:bg-gentian-deep aria-[current]:bg-paper aria-[current]:font-medium aria-[current]:text-gentian aria-[current]:outline-gentian md:px-5"
                >
                  {label}
                </Link>
              </li>
            );
          })}
        </ul>
      </nav>
      <div className="flex items-center justify-between gap-3 border-t border-white/25 px-4 py-2 md:mt-auto md:block md:px-5 md:py-4">
        <p className="min-w-0 truncate">
          {user.displayName} <span className="block text-sm text-white/80">{ROLE_NAMES[user.role]}</span>
        </p>
        <button type="button" onClick={() => void logout().catch(() => undefined)} className="min-h-10 underline underline-offset-4 outline-white">
          Log out
        </button>
      </div>
    </div>
  );
}

function HospitalName() {
  const hospital = useHospital();
  return <p className="min-h-6 text-white/85">{hospital.data?.name}</p>;
}
