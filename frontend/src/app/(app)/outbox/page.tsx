"use client";

import { PageHeader } from "@/components/ui";
import { OutboxList } from "@/features/messaging-admin";

export default function OutboxPage() {
  return (
    <>
      <title>Sent messages | Niva</title>
      <PageHeader title="Sent messages" />
      <p className="mb-4 max-w-prose text-ink-soft">
        Confirmations and reminders to patients, and whether they arrived.
        Numbers are shortened: check the last digits with the patient. When
        WhatsApp can&apos;t deliver, the same message goes by SMS.
      </p>
      <OutboxList />
    </>
  );
}
