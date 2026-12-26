import "./globals.css";

import type { Metadata } from "next";
import { connection } from "next/server";
import type { ReactNode } from "react";

import { bricolage, notoDevanagari, notoKannada, onest } from "@/app/fonts";
import { Providers } from "@/components/providers";

export const metadata: Metadata = {
  title: { default: "Niva", template: "%s | Niva" },
  description: "Hospital front desk",
  icons: "/icon.svg",
  robots: { index: false, follow: false },
};

export default async function RootLayout({ children }: { children: ReactNode }) {
  await connection(); // rendered per request: prepared pages could not contain the nonce, see proxy.ts
  return (
    <html lang="en" className={`${onest.variable} ${bricolage.variable} ${notoDevanagari.variable} ${notoKannada.variable}`}>
      <body>
        <Providers>{children}</Providers>
      </body>
    </html>
  );
}
