"use client";

import { PageHeader } from "@/components/ui";
import { BloodBanks, BloodDonors } from "@/features/blood-admin";
import { useSession } from "@/lib/auth/use-session";

export default function BloodPage() {
  const admin = useSession().user?.role === "HOSPITAL_ADMIN";
  return (
    <>
      <PageHeader
        title="Blood Finder"
        lead="Patients see the blood banks below, and the first names of donors who agreed to be asked. A caller with a verified number gets a donor's number only if the donor agreed to share it, and only a few a day."
      />
      <div className="grid gap-10">
        <BloodDonors />
        <BloodBanks admin={admin} />
      </div>
    </>
  );
}
