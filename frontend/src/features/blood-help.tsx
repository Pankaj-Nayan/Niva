import { CARE_TEXTS } from "@/features/care-texts";
import { TEXTS } from "@/features/patient-chat-texts";
import type { Language } from "@/lib/api/types";

/** The directory of the health ministry. Niva has no search of its own yet, and doesn't copy theirs. */
const OFFICIAL_DIRECTORY = "https://eraktkosh.mohfw.gov.in/";

export function BloodHelp({ language }: { language: Language }) {
  const texts = CARE_TEXTS[language].blood;
  return (
    <div className="grid gap-5">
      <p className="border-l-4 border-iodine bg-iodine-tint px-4 py-3">
        {texts.urgent}{" "}
        <a href="tel:112" className="font-semibold text-iodine underline underline-offset-4">
          {TEXTS[language].call112}
        </a>
      </p>
      <p>{texts.explain}</p>
      <a href={OFFICIAL_DIRECTORY} target="_blank" rel="noreferrer" className="flex min-h-12 items-center justify-self-start rounded-sm bg-gentian px-4 font-medium text-white hover:bg-gentian-deep">
        {texts.open}
      </a>
      <p>{texts.confirm}</p>
    </div>
  );
}
