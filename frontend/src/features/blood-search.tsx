"use client";

import { type ReactNode, useId, useState } from "react";

import { LANGUAGES } from "@/components/languages";
import { Button, TextField } from "@/components/ui";
import { type BloodRequest, directionsTo, MAX_UNITS, type Position, rankBanks, redCellsFrom } from "@/features/blood-match";
import { BLOOD_GROUPS, BLOOD_TEXTS, type BloodGroup } from "@/features/blood-texts";
import type { BloodBank, Language } from "@/lib/api/types";

/** The directory of the health ministry: official stock, and blood banks beyond the hospital's list. */
export const OFFICIAL_DIRECTORY = "https://eraktkosh.mohfw.gov.in/";

const CARD = "grid gap-4 rounded-card border border-white/90 bg-[#d3f6ff] p-5 shadow-card md:p-6";
export const LINK = "font-medium text-accent underline underline-offset-4 hover:decoration-2";
const LINK_BUTTON = "inline-flex min-h-11 items-center gap-2 rounded-xl px-4 font-semibold transition-colors duration-200";

/** What comes before any search: the ambulance, what this page can't do, and where the official stock is. */
export function EmergencyNote({ language }: { language: Language }) {
  const texts = BLOOD_TEXTS[language];
  return (
    <section aria-label={texts.emergency} className="grid gap-3 rounded-[1.25rem] border border-iodine/35 bg-iodine-tint p-4 md:p-5">
      <p>
        <strong className="font-semibold text-iodine">{texts.emergency}</strong> {texts.notInstead}
      </p>
      <div className="flex flex-wrap items-center gap-x-5 gap-y-2">
        <a href="tel:108" className={`${LINK_BUTTON} bg-iodine text-white hover:bg-[#7a340a]`}>
          <Icon path="M22 16.9v3a2 2 0 0 1-2.2 2 19.8 19.8 0 0 1-8.6-3.1 19.5 19.5 0 0 1-6-6A19.8 19.8 0 0 1 2.1 4.2 2 2 0 0 1 4.1 2h3a2 2 0 0 1 2 1.7c.1.9.4 1.8.7 2.7a2 2 0 0 1-.5 2.1L8 9.8a16 16 0 0 0 6 6l1.3-1.3a2 2 0 0 1 2.1-.4c.9.3 1.8.6 2.7.7a2 2 0 0 1 1.7 2Z" />
          {texts.call108}
        </a>
        <a href={OFFICIAL_DIRECTORY} target="_blank" rel="noreferrer" className={`${LINK} inline-flex min-h-11 items-center gap-1.5`}>
          {texts.official}
          <Icon path="M14 4h6v6M20 4l-9 9M18 14v6H4V6h6" />
        </a>
      </div>
    </section>
  );
}

type FormProps = {
  language: Language;
  /** Filled in at the hospital's own desk. */
  hospital?: string;
  /** Offers to sort by distance. Not at the hospital's desk, which doesn't move. */
  locate?: boolean;
  onSearch: (request: BloodRequest) => void;
  /** Beside the search button. */
  children?: ReactNode;
};

type Locating = "no" | "asking" | "found" | "failed";

/** Group, units, where, for which hospital, and how soon. Only the group is needed. */
export function BloodSearchForm({ language, hospital = "", locate = false, onSearch, children }: FormProps) {
  const texts = BLOOD_TEXTS[language];
  const [units, setUnits] = useState(1);
  const [position, setPosition] = useState<Position>();
  const [locating, setLocating] = useState<Locating>("no");
  const id = useId();

  function findMe() {
    if (!navigator.geolocation) {
      setLocating("failed");
      return;
    }
    setLocating("asking");
    navigator.geolocation.getCurrentPosition(
      ({ coords }) => {
        setPosition({ latitude: coords.latitude, longitude: coords.longitude });
        setLocating("found");
      },
      () => {
        setPosition(undefined);
        setLocating("failed");
      },
      { timeout: 10_000, maximumAge: 5 * 60_000 },
    );
  }

  return (
    <form
      aria-label={texts.find}
      className={CARD}
      onSubmit={(event) => {
        event.preventDefault();
        const values = new FormData(event.currentTarget);
        const typed = (name: string) => String(values.get(name) ?? "").trim();
        onSearch({ group: values.get("bloodGroup") as BloodGroup, units, area: typed("area"), position, hospital: typed("hospital"), urgent: values.get("urgent") === "on" });
      }}
    >
      <GroupButtons legend={texts.group} />
      <div className="grid gap-4 md:grid-cols-[auto_minmax(0,1fr)]">
        <div role="group" aria-labelledby={`${id}-units`}>
          <p id={`${id}-units`} className="mb-1 font-medium">
            {texts.units}
          </p>
          <div className="flex items-center gap-1">
            <StepButton label={texts.fewer} path="M6 12h12" disabled={units <= 1} onClick={() => setUnits(units - 1)} />
            <output aria-live="polite" className="w-10 text-center text-lg font-semibold">
              {units}
            </output>
            <StepButton label={texts.more} path="M6 12h12M12 6v12" disabled={units >= MAX_UNITS} onClick={() => setUnits(units + 1)} />
          </div>
        </div>
        <div className="grid gap-x-3 gap-y-2 sm:grid-cols-[minmax(0,1fr)_auto]">
          <TextField label={texts.area} name="area" maxLength={100} autoComplete="address-level2" placeholder={texts.areaHint} />
          {locate && (
            <Button className="inline-flex items-center gap-2 self-end justify-self-start whitespace-nowrap" busy={locating === "asking"} onClick={findMe}>
              <Icon path="M12 3v3M12 18v3M3 12h3M18 12h3M12 8a4 4 0 1 0 0 8 4 4 0 0 0 0-8" />
              {texts.useLocation}
            </Button>
          )}
          {locating !== "no" && (
            <p role="status" className={`text-sm sm:col-span-2 ${locating === "failed" ? "text-iodine" : "text-ink-soft"}`}>
              {locating === "asking" ? texts.locating : locating === "found" ? texts.located : texts.noLocation}
            </p>
          )}
        </div>
      </div>
      <div className="grid items-end gap-x-6 gap-y-2 sm:grid-cols-[minmax(0,1fr)_auto]">
        <TextField label={texts.hospital} name="hospital" maxLength={100} defaultValue={hospital} key={hospital} />
        <label className="flex min-h-11 cursor-pointer items-center gap-3 font-medium">
          <input type="checkbox" name="urgent" className="size-5 shrink-0 accent-accent" />
          {texts.urgent}
        </label>
      </div>
      <div className="flex flex-wrap items-center gap-x-5 gap-y-2">
        <Button type="submit" look="primary" className="inline-flex min-h-12 items-center gap-2 px-6">
          <Icon path="M10.5 4a6.5 6.5 0 1 0 0 13 6.5 6.5 0 0 0 0-13M15.5 15.5 20 20" />
          {texts.find}
        </Button>
        {children}
      </div>
    </form>
  );
}

/** The eight groups as buttons. Radio buttons underneath: arrow keys, screen readers and "please choose" work by themselves. */
function GroupButtons({ legend }: { legend: string }) {
  return (
    <fieldset>
      <legend className="mb-1 font-medium">{legend}</legend>
      <div className="grid grid-cols-4 gap-2 md:grid-cols-8">
        {Object.entries(BLOOD_GROUPS).map(([value, shown]) => (
          <label
            key={value}
            className="relative grid min-h-12 cursor-pointer place-items-center rounded-xl border border-ink-soft/40 bg-white font-semibold text-navy transition duration-200 hover:border-accent hover:shadow-card has-checked:border-accent has-checked:bg-accent has-checked:text-white has-focus-visible:outline-3 has-focus-visible:outline-offset-2 has-focus-visible:outline-accent"
          >
            <input type="radio" name="bloodGroup" value={value} required className="absolute inset-0 size-full cursor-pointer opacity-0" />
            <span dir="ltr">{shown}</span>
          </label>
        ))}
      </div>
    </fieldset>
  );
}

function StepButton({ label, path, ...props }: { label: string; path: string; disabled: boolean; onClick: () => void }) {
  return (
    <button type="button" aria-label={label} {...props} className="grid size-11 place-items-center rounded-xl border border-ink-soft/40 bg-white text-navy transition duration-200 hover:border-accent hover:text-accent disabled:border-ink-soft/20 disabled:opacity-55">
      <Icon path={path} />
    </button>
  );
}

/** What was searched for, the words for the call, and which groups go together: ready to read out on the phone. */
export function RequestSummary({ request, language }: { request: BloodRequest; language: Language }) {
  const texts = BLOOD_TEXTS[language];
  const [copied, setCopied] = useState(false);
  const group = BLOOD_GROUPS[request.group];
  const sentence = texts.sentence(group, request.units, request.hospital, request.urgent);
  return (
    <section aria-labelledby="request" className={CARD}>
      <h2 id="request" tabIndex={-1} className="text-xl font-bold text-navy">
        {texts.looking(group, request.units, request.urgent)}
      </h2>
      <div className="grid gap-1">
        <h3 className="font-semibold">{texts.say}</h3>
        <p className="border-l-4 border-accent/50 pl-3">{sentence}</p>
        <Button
          look="quiet"
          className="justify-self-start"
          onClick={() =>
            void navigator.clipboard
              ?.writeText(sentence)
              .then(() => setCopied(true))
              .catch(() => undefined)
          }
        >
          <span aria-live="polite">{copied ? texts.copied : texts.copy}</span>
        </Button>
      </div>
      <div className="grid gap-1 border-t border-rule pt-3">
        <h3 className="font-semibold">{texts.matching}</h3>
        <p>{texts.matches(group, redCellsFrom(request.group).map((donor) => BLOOD_GROUPS[donor]).join(", "))}</p>
        <p className="text-sm font-medium text-iodine">{texts.matchingNote}</p>
      </div>
    </section>
  );
}

/** The hospital's list of blood banks: in its order, or after a search the nearest first. */
export function BankList({ banks, request, language }: { banks: BloodBank[]; request?: BloodRequest; language: Language }) {
  const texts = BLOOD_TEXTS[language];
  const tag = `${LANGUAGES[language].tag}-IN`;
  const ranked = rankBanks(banks, request);
  return (
    <>
      <ul aria-label={texts.banks} className="grid gap-4 md:grid-cols-2">
        {ranked.map((bank) => (
          <li key={bank.id} aria-label={bank.name} className="flex flex-col gap-2 rounded-[1.25rem] border border-white/90 bg-[#d3f6ff] p-4 shadow-card transition duration-200 hover:-translate-y-0.5 hover:border-accent/40 hover:shadow-lg motion-reduce:hover:translate-y-0">
            <h3 className="font-semibold text-navy">{bank.name}</h3>
            <p className="flex flex-wrap gap-2 text-sm font-medium">
              {bank.km !== undefined && <Badge look="bg-accent-tint text-accent-deep">{texts.distance(new Intl.NumberFormat(tag, { maximumFractionDigits: bank.km < 10 ? 1 : 0 }).format(bank.km))}</Badge>}
              {bank.inArea && <Badge look="bg-accent-tint text-accent-deep">{texts.inArea}</Badge>}
              {bank.openAllDay && <Badge look="bg-linen text-linen-deep">{texts.allDay}</Badge>}
              <Badge look="bg-iodine-tint text-iodine">{texts.stock}</Badge>
            </p>
            <p>
              {bank.address}, {bank.district}
            </p>
            <div className="mt-auto flex flex-wrap gap-2 pt-1">
              {bank.phone && (
                <a href={`tel:${bank.phone.replace(/[^\d+]/g, "")}`} className={`${LINK_BUTTON} bg-accent text-white hover:bg-accent-deep`}>
                  {texts.call} {bank.phone}
                </a>
              )}
              <a href={directionsTo(bank)} target="_blank" rel="noreferrer" aria-label={`${texts.directions}: ${bank.name}`} className={`${LINK_BUTTON} border border-ink-soft/50 bg-white text-accent hover:border-accent hover:bg-accent-tint`}>
                {texts.directions}
              </a>
            </div>
            <p className="text-sm text-ink-soft">{texts.verified(bank.source, formatDay(bank.verifiedOn, tag))}</p>
          </li>
        ))}
      </ul>
      {ranked.some((bank) => bank.km !== undefined) && <p className="text-sm text-ink-soft">{texts.straightLine}</p>}
    </>
  );
}

function Badge({ look, children }: { look: string; children: ReactNode }) {
  return <span className={`rounded-full px-2.5 py-0.5 ${look}`}>{children}</span>;
}

function Icon({ path }: { path: string }) {
  return (
    <svg aria-hidden="true" viewBox="0 0 24 24" className="size-5 shrink-0 fill-none stroke-current stroke-2 [stroke-linecap:round] [stroke-linejoin:round]">
      <path d={path} />
    </svg>
  );
}

function formatDay(day: string, tag: string): string {
  return new Intl.DateTimeFormat(tag, { timeZone: "UTC", day: "numeric", month: "long", year: "numeric" }).format(new Date(`${day}T00:00:00Z`));
}
