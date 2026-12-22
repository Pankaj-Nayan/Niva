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

export function LanguageChoice({ label, value, onChange }: { label: string; value: Language; onChange: (language: Language) => void }) {
  return (
    <div role="group" aria-label={label} className="flex flex-wrap gap-2">
      {Object.entries(LANGUAGES).map(([key, language]) => (
        <button key={key} type="button" lang={language.tag} aria-pressed={key === value} onClick={() => onChange(key as Language)} className="min-h-12 rounded-sm border border-ink-soft/50 bg-sheet px-3 aria-pressed:border-gentian aria-pressed:bg-gentian-tint aria-pressed:font-medium">
          {language.label}
        </button>
      ))}
    </div>
  );
}
