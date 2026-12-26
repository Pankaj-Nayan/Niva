import localFont from "next/font/local";

/*
 * Bricolage Grotesque for headings, Onest for text, Noto Sans for Kannada and Hindi: open fonts (SIL OFL) from the
 * fontsource packages, served by Next.js from this site (font-src 'self').
 *
 * Through next/font rather than the packages' CSS: the Latin files are preloaded, so they are usually there for the
 * first paint, and until they are, Arial or a font with Arial's measurements stands in, sized to them (the
 * "Fallback" faces in globals.css). Text then keeps its place when the font arrives, instead of every line moving (a
 * layout shift CI measured on the entrance's large heading). Devanagari and Kannada are only fetched for text in
 * those scripts. The values are written out in each call: Next.js reads them while building.
 */

export const onest = localFont({
  src: "../../node_modules/@fontsource-variable/onest/files/onest-latin-wght-normal.woff2",
  variable: "--font-onest",
  weight: "100 900",
  display: "swap",
  adjustFontFallback: false, // "Onest Fallback" in globals.css: Next's own names only Arial, which Linux lacks
  declarations: [
    { prop: "unicode-range", value: "U+0000-00FF,U+0131,U+0152-0153,U+02BB-02BC,U+02C6,U+02DA,U+02DC,U+0304,U+0308,U+0329,U+2000-206F,U+20AC,U+2122,U+2191,U+2193,U+2212,U+2215,U+FEFF,U+FFFD" },
  ],
});

/** With the optical size axis: large headings are drawn a little tighter than small ones, by the browser itself. */
export const bricolage = localFont({
  src: "../../node_modules/@fontsource-variable/bricolage-grotesque/files/bricolage-grotesque-latin-opsz-normal.woff2",
  variable: "--font-bricolage",
  weight: "200 800",
  display: "swap",
  adjustFontFallback: false, // "Bricolage Fallback" in globals.css
  declarations: [
    { prop: "unicode-range", value: "U+0000-00FF,U+0131,U+0152-0153,U+02BB-02BC,U+02C6,U+02DA,U+02DC,U+0304,U+0308,U+0329,U+2000-206F,U+20AC,U+2122,U+2191,U+2193,U+2212,U+2215,U+FEFF,U+FFFD" },
  ],
});

export const notoDevanagari = localFont({
  src: "../../node_modules/@fontsource-variable/noto-sans-devanagari/files/noto-sans-devanagari-devanagari-wght-normal.woff2",
  variable: "--font-noto-devanagari",
  weight: "100 900",
  display: "swap",
  preload: false, // only for Hindi
  adjustFontFallback: false, // Arial has no Devanagari letters to size
  declarations: [{ prop: "unicode-range", value: "U+0900-097F,U+1CD0-1CF9,U+200C-200D,U+20A8,U+20B9,U+20F0,U+25CC,U+A830-A839,U+A8E0-A8FF,U+11B00-11B09" }],
});

export const notoKannada = localFont({
  src: "../../node_modules/@fontsource-variable/noto-sans-kannada/files/noto-sans-kannada-kannada-wght-normal.woff2",
  variable: "--font-noto-kannada",
  weight: "100 900",
  display: "swap",
  preload: false, // only for Kannada
  adjustFontFallback: false, // Arial has no Kannada letters to size
  declarations: [{ prop: "unicode-range", value: "U+0951-0952,U+0964-0965,U+0C80-0CF3,U+1CD0,U+1CD2-1CD3,U+1CDA,U+1CF2,U+1CF4,U+200C-200D,U+20B9,U+25CC,U+A830-A835" }],
});
