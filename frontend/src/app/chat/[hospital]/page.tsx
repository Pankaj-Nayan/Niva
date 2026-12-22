import type { Metadata } from "next";

import { PatientChat } from "@/features/patient-chat";
import { voiceEnabled } from "@/lib/voice-flag";

export const metadata: Metadata = { title: "Chat" };

/** Shown in a frame on the hospital's website by public/widget.js. Also works on its own. */
export default async function PatientChatPage({ params }: { params: Promise<{ hospital: string }> }) {
  return <PatientChat slug={(await params).hospital} voice={voiceEnabled()} />;
}
