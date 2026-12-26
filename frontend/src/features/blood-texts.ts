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
  emergency: string;
  call108: string;
  notInstead: string;
  official: string;
  units: string;
  fewer: string;
  more: string;
  area: string;
  areaHint: string;
  useLocation: string;
  locating: string;
  located: string;
  noLocation: string;
  hospital: string;
  urgent: string;
  find: string;
  looking: (group: string, units: number, urgent: boolean) => string;
  nearest: string;
  distance: (km: string) => string;
  straightLine: string;
  inArea: string;
  stock: string;
  directions: string;
  say: string;
  sentence: (group: string, units: number, hospital: string, urgent: boolean) => string;
  copy: string;
  copied: string;
  matching: string;
  matches: (group: string, donors: string) => string;
  matchingNote: string;
  nobody: string;
  nobodyHint: string;
  onlyAgreed: string;
  otherAreas: string;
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
    emergency: "In an emergency, call 108 first.",
    call108: "Call 108",
    notInstead: "This page doesn't replace emergency care. The treating hospital or the blood bank confirms the group, the component, the crossmatch and whether blood is available.",
    official: "Official stock: e-RaktKosh, Ministry of Health",
    units: "Units",
    fewer: "One unit less",
    more: "One unit more",
    area: "City, area or PIN code",
    areaHint: "For example Mysuru or 570001",
    useLocation: "Use my location",
    locating: "Finding where you are…",
    located: "Nearest first. Your location stays on this device.",
    noLocation: "Your location could not be found. Type your city or PIN code instead.",
    hospital: "Treating hospital (optional)",
    urgent: "Urgent",
    find: "Search",
    looking: (group, units, urgent) => `${group}, ${units} ${units === 1 ? "unit" : "units"}${urgent ? ", urgent" : ""}`,
    nearest: "1. Call the blood banks",
    distance: (km) => `About ${km} km`,
    straightLine: "Distances are in a straight line. The way there is longer.",
    inArea: "In your area",
    stock: "Stock not known: call and ask",
    directions: "Directions",
    say: "What to say when you call",
    sentence: (group, units, hospital, urgent) => `We need ${units} ${units === 1 ? "unit" : "units"} of ${group} blood${hospital ? ` for a patient at ${hospital}` : " for a patient"}${urgent ? ", urgently" : ""}. Do you have it?`,
    copy: "Copy",
    copied: "Copied",
    matching: "Which groups go together",
    matches: (group, donors) => `Red cells for ${group} can in general come from ${donors}. O− can in general be given to everyone.`,
    matchingNote: "General information only. Confirm it with the hospital, which tests the blood before giving it.",
    nobody: "2. No blood bank has it? Ask volunteer donors",
    nobodyHint: "These people agreed that a family may call them.",
    onlyAgreed: "You see a first name only. The number appears only if the donor agreed to it before.",
    otherAreas: "No donor in this area. These are in other areas.",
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
    emergency: "आपातकाल में पहले 108 पर कॉल करें।",
    call108: "108 पर कॉल करें",
    notInstead: "यह पेज आपातकालीन इलाज की जगह नहीं लेता। ब्लड ग्रुप, रक्त का घटक, क्रॉसमैच और उपलब्धता की पुष्टि इलाज करने वाला अस्पताल या ब्लड बैंक करता है।",
    official: "आधिकारिक स्टॉक: e-RaktKosh, स्वास्थ्य मंत्रालय",
    units: "यूनिट",
    fewer: "एक यूनिट कम",
    more: "एक यूनिट ज़्यादा",
    area: "शहर, इलाका या पिन कोड",
    areaHint: "जैसे मैसूरु या 570001",
    useLocation: "मेरी जगह इस्तेमाल करें",
    locating: "आपकी जगह खोजी जा रही है…",
    located: "सबसे पास वाला पहले। आपकी जगह की जानकारी इसी डिवाइस पर रहती है।",
    noLocation: "आपकी जगह नहीं मिल पाई। इसके बजाय शहर या पिन कोड लिखें।",
    hospital: "इलाज करने वाला अस्पताल (वैकल्पिक)",
    urgent: "तुरंत चाहिए",
    find: "खोजें",
    looking: (group, units, urgent) => `${group}, ${units} यूनिट${urgent ? ", तुरंत" : ""}`,
    nearest: "1. ब्लड बैंकों को कॉल करें",
    distance: (km) => `लगभग ${km} किमी`,
    straightLine: "दूरी सीधी रेखा में है। रास्ता इससे लंबा होगा।",
    inArea: "आपके इलाके में",
    stock: "स्टॉक पता नहीं: कॉल करके पूछें",
    directions: "रास्ता देखें",
    say: "कॉल पर क्या कहें",
    sentence: (group, units, hospital, urgent) => `${hospital ? `${hospital} में भर्ती मरीज़ के लिए` : "एक मरीज़ के लिए"} ${group} रक्त की ${units} यूनिट ${urgent ? "तुरंत " : ""}चाहिए। क्या आपके पास है?`,
    copy: "कॉपी करें",
    copied: "कॉपी हो गया",
    matching: "कौन से ग्रुप साथ चलते हैं",
    matches: (group, donors) => `${group} मरीज़ को लाल रक्त कोशिकाएँ आम तौर पर इन ग्रुप से मिल सकती हैं: ${donors}। O− आम तौर पर सबको दिया जा सकता है।`,
    matchingNote: "यह सिर्फ़ सामान्य जानकारी है। अस्पताल से पुष्टि करें, जो रक्त चढ़ाने से पहले जाँच करता है।",
    nobody: "2. किसी ब्लड बैंक में नहीं है? स्वैच्छिक रक्तदाताओं से पूछें",
    nobodyHint: "इन लोगों ने सहमति दी है कि परिवार उन्हें कॉल कर सकता है।",
    onlyAgreed: "आपको सिर्फ़ पहला नाम दिखता है। नंबर तभी दिखता है जब रक्तदाता ने पहले से सहमति दी हो।",
    otherAreas: "इस इलाके में कोई रक्तदाता नहीं है। ये दूसरे इलाकों में हैं।",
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
    emergency: "ತುರ್ತು ಪರಿಸ್ಥಿತಿಯಲ್ಲಿ ಮೊದಲು 108ಕ್ಕೆ ಕರೆ ಮಾಡಿ.",
    call108: "108ಕ್ಕೆ ಕರೆ ಮಾಡಿ",
    notInstead: "ಈ ಪುಟ ತುರ್ತು ಚಿಕಿತ್ಸೆಗೆ ಬದಲಿಯಲ್ಲ. ರಕ್ತದ ಗುಂಪು, ರಕ್ತದ ಘಟಕ, ಕ್ರಾಸ್‌ಮ್ಯಾಚ್ ಮತ್ತು ಲಭ್ಯತೆಯನ್ನು ಚಿಕಿತ್ಸೆ ನೀಡುವ ಆಸ್ಪತ್ರೆ ಅಥವಾ ರಕ್ತನಿಧಿ ಖಚಿತಪಡಿಸುತ್ತದೆ.",
    official: "ಅಧಿಕೃತ ದಾಸ್ತಾನು: e-RaktKosh, ಆರೋಗ್ಯ ಸಚಿವಾಲಯ",
    units: "ಯೂನಿಟ್‌ಗಳು",
    fewer: "ಒಂದು ಯೂನಿಟ್ ಕಡಿಮೆ",
    more: "ಒಂದು ಯೂನಿಟ್ ಹೆಚ್ಚು",
    area: "ಊರು, ಪ್ರದೇಶ ಅಥವಾ ಪಿನ್ ಕೋಡ್",
    areaHint: "ಉದಾಹರಣೆಗೆ ಮೈಸೂರು ಅಥವಾ 570001",
    useLocation: "ನನ್ನ ಸ್ಥಳ ಬಳಸಿ",
    locating: "ನೀವು ಎಲ್ಲಿದ್ದೀರಿ ಎಂದು ಹುಡುಕಲಾಗುತ್ತಿದೆ…",
    located: "ಹತ್ತಿರದ್ದು ಮೊದಲು. ನಿಮ್ಮ ಸ್ಥಳದ ಮಾಹಿತಿ ಈ ಸಾಧನದಲ್ಲೇ ಉಳಿಯುತ್ತದೆ.",
    noLocation: "ನಿಮ್ಮ ಸ್ಥಳ ಸಿಗಲಿಲ್ಲ. ಬದಲಿಗೆ ಊರು ಅಥವಾ ಪಿನ್ ಕೋಡ್ ಬರೆಯಿರಿ.",
    hospital: "ಚಿಕಿತ್ಸೆ ನೀಡುವ ಆಸ್ಪತ್ರೆ (ಐಚ್ಛಿಕ)",
    urgent: "ತುರ್ತು",
    find: "ಹುಡುಕಿ",
    looking: (group, units, urgent) => `${group}, ${units} ಯೂನಿಟ್${urgent ? ", ತುರ್ತು" : ""}`,
    nearest: "1. ರಕ್ತನಿಧಿಗಳಿಗೆ ಕರೆ ಮಾಡಿ",
    distance: (km) => `ಸುಮಾರು ${km} ಕಿ.ಮೀ`,
    straightLine: "ದೂರ ನೇರ ರೇಖೆಯಲ್ಲಿದೆ. ದಾರಿ ಇದಕ್ಕಿಂತ ಉದ್ದವಿರುತ್ತದೆ.",
    inArea: "ನಿಮ್ಮ ಪ್ರದೇಶದಲ್ಲಿ",
    stock: "ದಾಸ್ತಾನು ತಿಳಿದಿಲ್ಲ: ಕರೆ ಮಾಡಿ ಕೇಳಿ",
    directions: "ದಾರಿ ನೋಡಿ",
    say: "ಕರೆಯಲ್ಲಿ ಏನು ಹೇಳಬೇಕು",
    sentence: (group, units, hospital, urgent) => `${hospital ? `${hospital} ನಲ್ಲಿರುವ ರೋಗಿಗೆ` : "ಒಬ್ಬ ರೋಗಿಗೆ"} ${group} ರಕ್ತದ ${units} ಯೂನಿಟ್ ${urgent ? "ತುರ್ತಾಗಿ " : ""}ಬೇಕು. ನಿಮ್ಮಲ್ಲಿ ಇದೆಯೇ?`,
    copy: "ನಕಲಿಸಿ",
    copied: "ನಕಲಿಸಲಾಗಿದೆ",
    matching: "ಯಾವ ಗುಂಪುಗಳು ಹೊಂದುತ್ತವೆ",
    matches: (group, donors) => `${group} ರೋಗಿಗೆ ಕೆಂಪು ರಕ್ತಕಣಗಳನ್ನು ಸಾಮಾನ್ಯವಾಗಿ ಈ ಗುಂಪುಗಳಿಂದ ನೀಡಬಹುದು: ${donors}. O− ಅನ್ನು ಸಾಮಾನ್ಯವಾಗಿ ಎಲ್ಲರಿಗೂ ನೀಡಬಹುದು.`,
    matchingNote: "ಇದು ಸಾಮಾನ್ಯ ಮಾಹಿತಿ ಮಾತ್ರ. ರಕ್ತ ನೀಡುವ ಮೊದಲು ಪರೀಕ್ಷಿಸುವ ಆಸ್ಪತ್ರೆಯಿಂದ ಖಚಿತಪಡಿಸಿಕೊಳ್ಳಿ.",
    nobody: "2. ಯಾವ ರಕ್ತನಿಧಿಯಲ್ಲೂ ಇಲ್ಲವೇ? ಸ್ವಯಂಸೇವಕ ದಾನಿಗಳನ್ನು ಕೇಳಿ",
    nobodyHint: "ಕುಟುಂಬದವರು ಕರೆ ಮಾಡಬಹುದು ಎಂದು ಇವರು ಒಪ್ಪಿದ್ದಾರೆ.",
    onlyAgreed: "ನಿಮಗೆ ಮೊದಲ ಹೆಸರು ಮಾತ್ರ ಕಾಣುತ್ತದೆ. ದಾನಿ ಮೊದಲೇ ಒಪ್ಪಿದ್ದರೆ ಮಾತ್ರ ಸಂಖ್ಯೆ ಕಾಣುತ್ತದೆ.",
    otherAreas: "ಈ ಪ್ರದೇಶದಲ್ಲಿ ಯಾವ ದಾನಿಯೂ ಇಲ್ಲ. ಇವರು ಬೇರೆ ಪ್ರದೇಶಗಳಲ್ಲಿದ್ದಾರೆ.",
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
