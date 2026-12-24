"use client";

import { PageHeader } from "@/components/ui";
import { ResponseTimes } from "@/features/response-times";
import { CareQueue } from "@/features/urgent";
import { useSession } from "@/lib/auth/use-session";

export default function UrgentPage() {
  const role = useSession().user?.role;
  return (
    <>
      <PageHeader title="Care queue" />
      <p className="mb-4 max-w-prose text-ink-soft">
        The AI receptionist stops at a possible emergency and tells the caller to call 112. Take the case, call the caller back, and resolve it. A case nobody takes in time is escalated to everyone.
      </p>
      <CareQueue />
      {(role === "RECEPTIONIST" || role === "HOSPITAL_ADMIN") && <ResponseTimes />}
    </>
  );
}
