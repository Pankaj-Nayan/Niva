import type { Language } from "@/lib/api/types";

export const LANGUAGES = {
  ENGLISH: { label: "English", tag: "en", yes: "Yes", no: "No" },
  HINDI: { label: "हिन्दी", tag: "hi", yes: "हाँ", no: "नहीं" },
  KANNADA: { label: "ಕನ್ನಡ", tag: "kn", yes: "ಹೌದು", no: "ಇಲ್ಲ" },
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
}: {
  label: string;
  value: Language;
  onChange: (language: Language) => void;
  order?: readonly Language[];
  /** Smaller, for the top of a page; still a 44px target. */
  compact?: boolean;
}) {
  return (
    <div role="group" aria-label={label} className={`flex flex-wrap ${compact ? "gap-1" : "gap-2"}`}>
      {order.map((key) => (
        <button
          key={key}
          type="button"
          lang={LANGUAGES[key].tag}
          aria-pressed={key === value}
          onClick={() => onChange(key)}
          className={`rounded-sm border border-ink-soft/50 bg-sheet px-3 aria-pressed:border-gentian aria-pressed:bg-gentian-tint aria-pressed:font-medium ${compact ? "min-h-11 min-w-11 text-sm" : "min-h-12"}`}
        >
          {LANGUAGES[key].label}
        </button>
      ))}
    </div>
  );
}
