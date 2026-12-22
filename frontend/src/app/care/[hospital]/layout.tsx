import type { ReactNode } from "react";

import { CareHub } from "@/features/care-hub";
import { voiceEnabled } from "@/lib/voice-flag";

/** The address a hospital gives to its patients. The pages below only give a service its address and title. */
export default async function CareLayout({ params, children }: { params: Promise<{ hospital: string }>; children: ReactNode }) {
  return (
    <>
      <CareHub slug={(await params).hospital} voice={voiceEnabled()} />
      {children}
    </>
  );
}
