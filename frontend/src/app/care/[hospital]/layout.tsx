import type { Metadata, Viewport } from "next";
import type { ReactNode } from "react";

import { CareHub } from "@/features/care-hub";
import { voiceEnabled } from "@/lib/voice-flag";

/** Installable: the services of one hospital become an app on the patient's home screen. */
export async function generateMetadata({ params }: { params: Promise<{ hospital: string }> }): Promise<Metadata> {
  const slug = encodeURIComponent((await params).hospital);
  return {
    manifest: `/care/${slug}/manifest.webmanifest`,
    appleWebApp: { capable: true, title: "Care", statusBarStyle: "default" },
    icons: { icon: "/icon.svg", apple: "/app-icon/180" },
  };
}

export const viewport: Viewport = { themeColor: "#0a2350" };

/** The address a hospital gives to its patients. The pages below only give a service its address and title. */
export default async function CareLayout({ params, children }: { params: Promise<{ hospital: string }>; children: ReactNode }) {
  return (
    <>
      <CareHub slug={(await params).hospital} voice={voiceEnabled()} />
      {children}
    </>
  );
}
