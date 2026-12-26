"use client";

import { usePathname, useRouter } from "next/navigation";
import { useEffect, type ReactNode } from "react";

import { Button, Loading } from "@/components/ui";
import { StaffShell } from "@/features/staff-shell";
import { UrgentAlerts } from "@/features/urgent";
import { homeOf, mayOpen, URGENT_CARE } from "@/lib/auth/roles";
import { refresh } from "@/lib/auth/session";
import { useSession } from "@/lib/auth/use-session";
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
    <StaffShell user={session.user}>
      {URGENT_CARE.includes(session.user.role) && <UrgentAlerts onUrgentPage={path === "/urgent"} />}
      {children}
    </StaffShell>
  );
}
