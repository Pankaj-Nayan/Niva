"use client";

import Link from "next/link";

import { StartPage } from "@/features/start-page";

const CHOICE = "block rounded-md px-6 py-5";

export default function Landing() {
  return (
    <StartPage>
      {(texts) => (
        <div className="grid gap-4">
          <h1 className="sr-only">Niva</h1>
          <Link href="/patient" className={`${CHOICE} bg-gentian text-white hover:bg-gentian-deep`}>
            <span className="block text-2xl font-semibold">{texts.patient}</span>
            {texts.patientHint}
          </Link>
          <Link href="/login" className={`${CHOICE} border border-ink-soft/50 bg-sheet hover:border-gentian hover:text-gentian`}>
            <span className="block text-2xl font-semibold">{texts.staff}</span>
            {texts.staffHint}
          </Link>
        </div>
      )}
    </StartPage>
  );
}
