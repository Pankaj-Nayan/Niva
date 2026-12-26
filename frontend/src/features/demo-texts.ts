import type { DemoPatient, Language } from "@/lib/api/types";

type DemoTexts = {
  /** The badge on the panel. */
  badge: string;
  signedInAs: string;
  /** On Talk to Niva, where the patient is about to call. */
  callingAs: string;
  /** What there is to see for each patient. Medicines are on Home, not on the pages with the panel, so theirs says where. */
  story: Record<DemoPatient["story"], string>;
  /** For screen readers, before the language the hospital writes in. */
  writesIn: string;
  note: string;
  switching: string;
  failed: string;
};

export const DEMO_TEXTS: Record<Language, DemoTexts> = {
  ENGLISH: {
    badge: "Demo",
    signedInAs: "Signed in as",
    callingAs: "Calling as",
    story: { VISIT: "Has a visit to change", MEDICINES: "Medicines, on Home", FAMILY: "Books for her daughter", NEW: "First visit to book" },
    writesIn: "The hospital writes in",
    note: "These patients are made up. Choosing one stands in for the code by SMS, and is recorded in the access log.",
    switching: "Signing in…",
    failed: "Signing in as this patient did not work. Try again.",
  },
  HINDI: {
    badge: "डेमो",
    signedInAs: "इस नाम से साइन इन",
    callingAs: "इस नाम से कॉल",
    story: { VISIT: "विज़िट बदल सकती हैं", MEDICINES: "दवाएँ, होम पर", FAMILY: "बेटी के लिए बुक करती हैं", NEW: "पहली विज़िट बुक करनी है" },
    writesIn: "अस्पताल इस भाषा में लिखता है:",
    note: "ये मरीज़ काल्पनिक हैं। किसी को चुनना SMS कोड की जगह लेता है, और एक्सेस लॉग में दर्ज होता है।",
    switching: "साइन इन हो रहा है…",
    failed: "इस मरीज़ के नाम से साइन इन नहीं हो सका। फिर कोशिश करें।",
  },
  KANNADA: {
    badge: "ಡೆಮೊ",
    signedInAs: "ಈ ಹೆಸರಿನಲ್ಲಿ ಸೈನ್ ಇನ್",
    callingAs: "ಈ ಹೆಸರಿನಲ್ಲಿ ಕರೆ",
    story: { VISIT: "ಭೇಟಿಯನ್ನು ಬದಲಾಯಿಸಬಹುದು", MEDICINES: "ಔಷಧಿಗಳು, ಮುಖಪುಟದಲ್ಲಿ", FAMILY: "ಮಗಳಿಗಾಗಿ ಬುಕ್ ಮಾಡುತ್ತಾರೆ", NEW: "ಮೊದಲ ಭೇಟಿ ಬುಕ್ ಮಾಡಬೇಕು" },
    writesIn: "ಆಸ್ಪತ್ರೆ ಬರೆಯುವ ಭಾಷೆ:",
    note: "ಈ ರೋಗಿಗಳು ಕಾಲ್ಪನಿಕ. ಒಬ್ಬರನ್ನು ಆರಿಸುವುದು SMS ಕೋಡ್‌ನ ಬದಲು, ಮತ್ತು ಅದು ಪ್ರವೇಶ ದಾಖಲೆಯಲ್ಲಿ ಸೇರುತ್ತದೆ.",
    switching: "ಸೈನ್ ಇನ್ ಆಗುತ್ತಿದೆ…",
    failed: "ಈ ರೋಗಿಯ ಹೆಸರಿನಲ್ಲಿ ಸೈನ್ ಇನ್ ಆಗಲಿಲ್ಲ. ಮತ್ತೆ ಪ್ರಯತ್ನಿಸಿ.",
  },
};
