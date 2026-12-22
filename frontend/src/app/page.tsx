"use client";

import { useRouter } from "next/navigation";
import { useEffect } from "react";

import { Loading } from "@/components/ui";
import { homeOf } from "@/lib/auth/roles";
import { useSession } from "@/lib/auth/use-session";

export default function Start() {
  const session = useSession();
  const router = useRouter();
  useEffect(() => {
    if (session.status !== "loading") {
      router.replace(session.user ? homeOf(session.user.role) : "/login");
    }
  }, [session, router]);
  return (
    <main className="p-6">
      <Loading what="your workspace" />
    </main>
  );
}
