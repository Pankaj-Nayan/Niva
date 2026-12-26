"use client";

import { useState } from "react";

import { PageHeader } from "@/components/ui";
import { BloodBanks, BloodDonors, ImportBanks, RegisterDonor } from "@/features/blood-admin";
import type { BloodRequest } from "@/features/blood-match";
import { BloodSearchForm, EmergencyNote, LINK, RequestSummary } from "@/features/blood-search";
import { useSession } from "@/lib/auth/use-session";
import { useHospital } from "@/lib/queries";

/** The same search as patients have, then what only the hospital does: donors' numbers, new donors, the list itself. */
export default function BloodPage() {
  const admin = useSession().user?.role === "HOSPITAL_ADMIN";
  const hospital = useHospital().data?.name;
  const [request, setRequest] = useState<BloodRequest>();
  return (
    <>
      <PageHeader
        title="Blood Finder"
        lead="Patients see the blood banks below, and the first names of donors who agreed to be asked. A caller with a verified number gets a donor's number only if the donor agreed to share it, and only a few a day."
      />
      <div className="grid max-w-5xl gap-8">
        <EmergencyNote language="ENGLISH" />
        <BloodSearchForm language="ENGLISH" hospital={hospital} onSearch={setRequest}>
          <a href="#become-donor" className={`${LINK} inline-flex min-h-11 items-center`}>
            Register a donor
          </a>
        </BloodSearchForm>
        <div role="status" className="empty:hidden">
          {request && <RequestSummary request={request} language="ENGLISH" />}
        </div>
        <BloodBanks admin={admin} request={request} />
        <BloodDonors key={request?.group} needed={request?.group} />
        <RegisterDonor />
        {admin && <ImportBanks />}
      </div>
    </>
  );
}
