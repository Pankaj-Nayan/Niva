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
