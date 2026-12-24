import type { Language } from "@/lib/api/types";

export type BloodTexts = {
  banks: string;
  noBanks: string;
  allDay: string;
  verified: (source: string, day: string) => string;
  call: string;
  donors: string;
  signIn: string;
  group: string;
  district: string;
  search: string;
  respect: string;
  noDonors: string;
  others: (count: number) => string;
  getNumber: string;
  limit: string;
  failed: string;
  become: string;
  registered: string;
  name: string;
  yourGroup: string;
  yourDistrict: string;
  share: string;
  shareHint: string;
  consent: string;
  register: string;
  save: string;
  withdraw: string;
};

export const BLOOD_TEXTS: Record<Language, BloodTexts> = {
  ENGLISH: {
    banks: "Blood banks",
    noBanks: "The hospital has not added a list of blood banks yet.",
    allDay: "Open 24 hours",
    verified: (source, day) => `From ${source}, checked on ${day}`,
    call: "Call",
    donors: "Volunteer donors",
    signIn: "To find volunteer donors or to become one, sign in with your number under",
    group: "Blood group the doctor asked for",
    district: "District (optional)",
    search: "Find donors",
    respect: "Donors help as volunteers. Call politely, say which hospital needs the blood, and accept a no.",
    noDonors: "No donor of this group has agreed to share their number.",
    others: (count) => (count === 1 ? "1 more donor of this group wants only the hospital to call them. Ask the hospital." : `${count} more donors of this group want only the hospital to call them. Ask the hospital.`),
    getNumber: "Get number",
    limit: "You have had today's donor numbers. Please ask the hospital.",
    failed: "That didn't work. Please try again.",
    become: "Become a donor",
    registered: "You are registered as a donor.",
    name: "Your name",
    yourGroup: "Your blood group",
    yourDistrict: "Your district",
    share: "People looking for blood may get my number",
    shareHint: "Otherwise only the hospital calls you. People see only your first name until they ask for your number, and only a few a day get it.",
    consent: "I agree to be asked to give blood. I can stop at any time.",
    register: "Register as a donor",
    save: "Save changes",
    withdraw: "Stop being a donor",
  },
  HINDI: {
    banks: "ब्लड बैंक",
    noBanks: "अस्पताल ने अभी ब्लड बैंकों की सूची नहीं जोड़ी है।",
    allDay: "24 घंटे खुला",
    verified: (source, day) => `${source} से, ${day} को जाँचा गया`,
    call: "कॉल करें",
    donors: "स्वैच्छिक रक्तदाता",
    signIn: "स्वैच्छिक रक्तदाता खोजने या खुद रक्तदाता बनने के लिए अपने नंबर से यहाँ साइन इन करें:",
    group: "डॉक्टर ने जो ब्लड ग्रुप बताया",
    district: "ज़िला (वैकल्पिक)",
    search: "रक्तदाता खोजें",
    respect: "रक्तदाता स्वेच्छा से मदद करते हैं। विनम्रता से कॉल करें, बताएँ कि किस अस्पताल में रक्त चाहिए, और मना करने का सम्मान करें।",
    noDonors: "इस ग्रुप के किसी रक्तदाता ने अपना नंबर साझा करने की सहमति नहीं दी है।",
    others: (count) => `इस ग्रुप के ${count} और रक्तदाता चाहते हैं कि सिर्फ़ अस्पताल उन्हें कॉल करे। अस्पताल से पूछें।`,
    getNumber: "नंबर देखें",
    limit: "आज के लिए रक्तदाताओं के नंबर की सीमा पूरी हो गई है। कृपया अस्पताल से पूछें।",
    failed: "यह नहीं हो पाया। कृपया फिर से कोशिश करें।",
    become: "रक्तदाता बनें",
    registered: "आप रक्तदाता के रूप में दर्ज हैं।",
    name: "आपका नाम",
    yourGroup: "आपका ब्लड ग्रुप",
    yourDistrict: "आपका ज़िला",
    share: "रक्त खोजने वाले लोग मेरा नंबर पा सकते हैं",
    shareHint: "वरना सिर्फ़ अस्पताल आपको कॉल करेगा। नंबर माँगने से पहले लोगों को सिर्फ़ आपका पहला नाम दिखता है, और दिन में कुछ ही लोगों को नंबर मिलता है।",
    consent: "मैं रक्तदान के लिए पूछे जाने पर सहमत हूँ। इसे कभी भी बंद किया जा सकता है।",
    register: "रक्तदाता के रूप में दर्ज करें",
    save: "बदलाव सहेजें",
    withdraw: "रक्तदाता न रहें",
  },
  KANNADA: {
    banks: "ರಕ್ತನಿಧಿಗಳು",
    noBanks: "ಆಸ್ಪತ್ರೆ ಇನ್ನೂ ರಕ್ತನಿಧಿಗಳ ಪಟ್ಟಿಯನ್ನು ಸೇರಿಸಿಲ್ಲ.",
    allDay: "24 ಗಂಟೆ ತೆರೆದಿರುತ್ತದೆ",
    verified: (source, day) => `${source} ಇಂದ, ${day} ರಂದು ಪರಿಶೀಲಿಸಲಾಗಿದೆ`,
    call: "ಕರೆ ಮಾಡಿ",
    donors: "ಸ್ವಯಂಸೇವಕ ರಕ್ತದಾನಿಗಳು",
    signIn: "ಸ್ವಯಂಸೇವಕ ರಕ್ತದಾನಿಗಳನ್ನು ಹುಡುಕಲು ಅಥವಾ ನೀವೇ ದಾನಿಯಾಗಲು ನಿಮ್ಮ ಸಂಖ್ಯೆಯೊಂದಿಗೆ ಇಲ್ಲಿ ಸೈನ್ ಇನ್ ಮಾಡಿ:",
    group: "ವೈದ್ಯರು ಕೇಳಿದ ರಕ್ತದ ಗುಂಪು",
    district: "ಜಿಲ್ಲೆ (ಐಚ್ಛಿಕ)",
    search: "ದಾನಿಗಳನ್ನು ಹುಡುಕಿ",
    respect: "ದಾನಿಗಳು ಸ್ವಯಂಸೇವಕರಾಗಿ ಸಹಾಯ ಮಾಡುತ್ತಾರೆ. ಸೌಜನ್ಯದಿಂದ ಕರೆ ಮಾಡಿ, ಯಾವ ಆಸ್ಪತ್ರೆಗೆ ರಕ್ತ ಬೇಕು ಎಂದು ಹೇಳಿ, ಮತ್ತು ಇಲ್ಲ ಎಂದರೆ ಒಪ್ಪಿಕೊಳ್ಳಿ.",
    noDonors: "ಈ ಗುಂಪಿನ ಯಾವ ದಾನಿಯೂ ತಮ್ಮ ಸಂಖ್ಯೆಯನ್ನು ಹಂಚಿಕೊಳ್ಳಲು ಒಪ್ಪಿಲ್ಲ.",
    others: (count) => `ಈ ಗುಂಪಿನ ಇನ್ನೂ ${count} ದಾನಿಗಳು ಆಸ್ಪತ್ರೆ ಮಾತ್ರ ಕರೆ ಮಾಡಬೇಕೆಂದು ಬಯಸುತ್ತಾರೆ. ಆಸ್ಪತ್ರೆಯನ್ನು ಕೇಳಿ.`,
    getNumber: "ಸಂಖ್ಯೆ ಪಡೆಯಿರಿ",
    limit: "ಇಂದಿನ ದಾನಿಗಳ ಸಂಖ್ಯೆಗಳ ಮಿತಿ ತಲುಪಿದೆ. ದಯವಿಟ್ಟು ಆಸ್ಪತ್ರೆಯನ್ನು ಕೇಳಿ.",
    failed: "ಅದು ಆಗಲಿಲ್ಲ. ದಯವಿಟ್ಟು ಮತ್ತೆ ಪ್ರಯತ್ನಿಸಿ.",
    become: "ದಾನಿಯಾಗಿ",
    registered: "ನೀವು ದಾನಿಯಾಗಿ ನೋಂದಾಯಿಸಿದ್ದೀರಿ.",
    name: "ನಿಮ್ಮ ಹೆಸರು",
    yourGroup: "ನಿಮ್ಮ ರಕ್ತದ ಗುಂಪು",
    yourDistrict: "ನಿಮ್ಮ ಜಿಲ್ಲೆ",
    share: "ರಕ್ತ ಹುಡುಕುವವರು ನನ್ನ ಸಂಖ್ಯೆಯನ್ನು ಪಡೆಯಬಹುದು",
    shareHint: "ಇಲ್ಲದಿದ್ದರೆ ಆಸ್ಪತ್ರೆ ಮಾತ್ರ ನಿಮಗೆ ಕರೆ ಮಾಡುತ್ತದೆ. ಸಂಖ್ಯೆ ಕೇಳುವವರೆಗೆ ಜನರಿಗೆ ನಿಮ್ಮ ಮೊದಲ ಹೆಸರು ಮಾತ್ರ ಕಾಣುತ್ತದೆ, ಮತ್ತು ದಿನಕ್ಕೆ ಕೆಲವರಿಗೆ ಮಾತ್ರ ಸಂಖ್ಯೆ ಸಿಗುತ್ತದೆ.",
    consent: "ರಕ್ತದಾನಕ್ಕೆ ಕೇಳಲು ನಾನು ಒಪ್ಪುತ್ತೇನೆ. ಇದನ್ನು ಯಾವಾಗ ಬೇಕಾದರೂ ನಿಲ್ಲಿಸಬಹುದು.",
    register: "ದಾನಿಯಾಗಿ ನೋಂದಾಯಿಸಿ",
    save: "ಬದಲಾವಣೆಗಳನ್ನು ಉಳಿಸಿ",
    withdraw: "ದಾನಿಯಾಗಿರುವುದನ್ನು ನಿಲ್ಲಿಸಿ",
  },
};

export const BLOOD_GROUPS = {
  A_POSITIVE: "A+",
  A_NEGATIVE: "A−",
  B_POSITIVE: "B+",
  B_NEGATIVE: "B−",
  AB_POSITIVE: "AB+",
  AB_NEGATIVE: "AB−",
  O_POSITIVE: "O+",
  O_NEGATIVE: "O−",
} as const;

export type BloodGroup = keyof typeof BLOOD_GROUPS;
