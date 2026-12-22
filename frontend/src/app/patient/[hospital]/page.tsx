import type { Metadata } from "next";

import { PatientChat } from "@/features/patient-chat";

export const metadata: Metadata = { title: "Patients" };

/** The address a hospital gives to its patients. */
export default async function PatientPage({ params }: { params: Promise<{ hospital: string }> }) {
  return <PatientChat slug={(await params).hospital} />;
}
