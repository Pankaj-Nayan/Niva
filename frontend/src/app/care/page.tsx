"use client";

import Link from "next/link";
import { useState } from "react";

import { Button, TextField } from "@/components/ui";
import { StartPage } from "@/features/start-page";
import { hospitalCode } from "@/lib/hospital-code";

/** There is no list of hospitals to choose from: which ones use Niva is not public. */
export default function ChooseHospital() {
  const [wrong, setWrong] = useState(false);
  return (
    <StartPage>
      {(texts) => (
        <form
          onSubmit={(event) => {
            event.preventDefault();
            const code = hospitalCode(String(new FormData(event.currentTarget).get("hospital")));
            setWrong(!code);
            if (code) {
              // Not the router: whether a page may use the microphone is decided when it is loaded, see proxy.ts.
              // eslint-disable-next-line @next/next/no-location-assign-relative-destination
              window.location.assign(`/care/${code}`);
            }
          }}
          className="grid gap-4"
        >
          <title>Patients | Niva</title>
          <h1>{texts.whichHospital}</h1>
          <TextField label={texts.hospital} hint={texts.hospitalHint} name="hospital" autoComplete="off" autoCapitalize="none" spellCheck={false} required maxLength={300} />
          {wrong && (
            <p role="alert" className="border-l-4 border-iodine bg-iodine-tint px-4 py-2">
              {texts.notACode}
            </p>
          )}
          <div className="flex items-center gap-5">
            <Button type="submit" look="primary">
              {texts.next}
            </Button>
            <Link href="/" className="py-2 font-medium text-gentian underline underline-offset-4">
              {texts.back}
            </Link>
          </div>
        </form>
      )}
    </StartPage>
  );
}
