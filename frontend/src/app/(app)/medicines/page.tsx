"use client";

import { PageHeader } from "@/components/ui";
import { Medicines } from "@/features/medicines";

export default function MedicinesPage() {
  return (
    <>
      <PageHeader title="Medicines" />
      <p className="mb-4 max-w-prose text-ink-soft">
        Reminders of what a patient was told to take and when. Patients see them in the hospital&apos;s app, with their family, and mark each dose as taken. Nothing here comes from the AI receptionist.
      </p>
      <Medicines />
    </>
  );
}
