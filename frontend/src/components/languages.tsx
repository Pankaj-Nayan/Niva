import type { Language } from "@/lib/api/types";

export const LANGUAGES = {
  ENGLISH: { label: "English", short: "EN", tag: "en", yes: "Yes", no: "No" },
  HINDI: { label: "हिन्दी", short: "हि", tag: "hi", yes: "हाँ", no: "नहीं" },
  KANNADA: { label: "ಕನ್ನಡ", short: "ಕ", tag: "kn", yes: "ಹೌದು", no: "ಇಲ್ಲ" },
} as const;

/** For a select field. */
export const LANGUAGE_OPTIONS = Object.entries(LANGUAGES).map(([value, { label, tag }]) => (
  <option key={value} value={value} lang={tag}>
    {label}
  </option>
));

const IN_ORDER = Object.keys(LANGUAGES) as Language[];

export function LanguageChoice({
  label,
  value,
  onChange,
  order = IN_ORDER,
  compact = false,
  short = false,
}: {
  label: string;
  value: Language;
  onChange: (language: Language) => void;
  order?: readonly Language[];
  /** Smaller, for the top of a page; still a 44px target. */
  compact?: boolean;
  /** One letter or two per language (ಕ, हि, EN), for the sidebar. Screen readers still hear the whole name. */
  short?: boolean;
}) {
  return (
    <div role="group" aria-label={label} className="inline-flex w-fit flex-wrap gap-1 rounded-full border border-white/80 bg-white/70 p-1 shadow-card backdrop-blur">
      {order.map((key) => (
        <button
          key={key}
          type="button"
          lang={LANGUAGES[key].tag}
          aria-pressed={key === value}
          aria-label={short ? LANGUAGES[key].label : undefined}
          onClick={() => onChange(key)}
          className={`min-w-11 rounded-full px-3 text-ink transition-colors hover:bg-accent-tint aria-pressed:bg-accent aria-pressed:font-semibold aria-pressed:text-white ${compact || short ? "min-h-11 text-sm" : "min-h-12"}`}
        >
          {short ? LANGUAGES[key].short : LANGUAGES[key].label}
        </button>
      ))}
    </div>
  );
}
