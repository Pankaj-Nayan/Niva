"use client";

import { PageHeader } from "@/components/ui";
import { UrgentConversations } from "@/features/urgent";

export default function UrgentPage() {
  return (
    <>
      <PageHeader title="Urgent conversations" />
      <p className="mb-4 max-w-prose text-ink-soft">
        The AI receptionist stops at a possible emergency and tells the caller to call 112. Take the conversation over, call the caller back, and mark it as dealt with.
      </p>
      <UrgentConversations />
    </>
  );
}
