import localFont from "next/font/local";

/*
 * The Anek fonts, from the fontsource packages, served by Next.js from this site (font-src 'self').
 *
 * Through next/font rather than the packages' CSS: the Latin file is preloaded, so it is usually there for the
 * first paint, and until it is, Arial or a font with Arial's measurements stands in, sized to Anek's ("Anek Latin
 * Fallback" in globals.css). Text then keeps its place when the font arrives, instead of every line moving (a
 * layout shift CI measured on the entrance's large heading). Devanagari and Kannada are only fetched for text in
 * those scripts, as before. The values are written out in each call: Next.js reads them while building.
 */

/** Weight and width axes: headings use font-stretch. */
export const anekLatin = localFont({
  src: "../../node_modules/@fontsource-variable/anek-latin/files/anek-latin-latin-standard-normal.woff2",
  variable: "--font-anek-latin",
  weight: "100 800",
  display: "swap",
  adjustFontFallback: false, // "Anek Latin Fallback" in globals.css: Next's own names only Arial, which Linux lacks
  declarations: [
    { prop: "font-stretch", value: "75% 125%" },
    { prop: "unicode-range", value: "U+0000-00FF,U+0131,U+0152-0153,U+02BB-02BC,U+02C6,U+02DA,U+02DC,U+0304,U+0308,U+0329,U+2000-206F,U+20AC,U+2122,U+2191,U+2193,U+2212,U+2215,U+FEFF,U+FFFD" },
  ],
});

export const anekDevanagari = localFont({
  src: "../../node_modules/@fontsource-variable/anek-devanagari/files/anek-devanagari-devanagari-wght-normal.woff2",
  variable: "--font-anek-devanagari",
  weight: "100 800",
  display: "swap",
  preload: false, // only for Hindi
  adjustFontFallback: false, // Arial has no Devanagari letters to size
  declarations: [{ prop: "unicode-range", value: "U+0900-097F,U+1CD0-1CF9,U+200C-200D,U+20A8,U+20B9,U+20F0,U+25CC,U+A830-A839,U+A8E0-A8FF,U+11B00-11B09" }],
});

export const anekKannada = localFont({
  src: "../../node_modules/@fontsource-variable/anek-kannada/files/anek-kannada-kannada-wght-normal.woff2",
  variable: "--font-anek-kannada",
  weight: "100 800",
  display: "swap",
  preload: false, // only for Kannada
  adjustFontFallback: false, // Arial has no Kannada letters to size
  declarations: [{ prop: "unicode-range", value: "U+0951-0952,U+0964-0965,U+0C80-0CF3,U+1CD0,U+1CD2-1CD3,U+1CDA,U+1CF2,U+1CF4,U+200C-200D,U+20B9,U+25CC,U+A830-A835" }],
});
