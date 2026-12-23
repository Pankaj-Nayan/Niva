"use client";

import { PageHeader } from "@/components/ui";
import { CareQueue } from "@/features/urgent";

export default function UrgentPage() {
  return (
    <>
      <PageHeader title="Care queue" />
      <p className="mb-4 max-w-prose text-ink-soft">
        The AI receptionist stops at a possible emergency and tells the caller to call 112. Take the case, call the caller back, and resolve it. A case nobody takes in time is escalated to everyone.
      </p>
      <CareQueue />
    </>
  );
}
