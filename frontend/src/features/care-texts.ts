import type { Language, MyMessages } from "@/lib/api/types";

/** Also the last part of the address. */
export type Service = "talk" | "messages" | "my-care" | "blood";
type Message = MyMessages["appointments"][number]["messages"][number];

export type CareTexts = {
  title: string;
  /** The bar at the bottom of every page. */
  nav: { label: string; home: string; chat: string; myCare: string };
  back: string;
  backTo: (place: string) => string;
  start: string;
  retry: string;
  withoutAssistant: string;
  askAgain: string;
  services: Record<Service, { name: string; hint: string }>;
  messages: { none: string; now: string; kind: Record<Message["kind"], string>; outcome: Record<Message["outcome"], string>; channel: Record<Message["channel"], string> };
  blood: { urgent: string; explain: string; open: string; confirm: string };
  whatsApp: { title: string; explain: string; start: string; on: string; stop: string; failed: string };
  devices: { title: string; none: string; current: string; lastUsed: string; signOut: string; signOutHere: string; signedOut: string };
  app: {
    install: string;
    installHint: string;
    iphoneHint: string;
    iphoneSignIn: string;
    today: string;
    tomorrow: string;
    token: string;
    ahead: string;
    next: string;
    yourTurn: string;
    open: string;
    notify: string;
    notifyOn: string;
    newMessages: (count: number) => string;
  };
};

export const CARE_TEXTS: Record<Language, CareTexts> = {
  ENGLISH: {
    title: "Services",
    nav: { label: "Main", home: "Home", chat: "Chat", myCare: "My care" },
    back: "Back",
    backTo: (place) => `Back to ${place}`,
    start: "Continue",
    retry: "Try again",
    withoutAssistant: "You can manage your appointments yourself, without the assistant.",
    askAgain: "Use the assistant after all",
    services: {
      talk: { name: "Talk to Niva", hint: "Book, move or cancel an appointment, or ask about the hospital" },
      messages: { name: "Messages", hint: "Confirmations and reminders from the hospital" },
      "my-care": { name: "My Care", hint: "Your appointments and today's token" },
      blood: { name: "Blood Finder", hint: "Where to look for blood" },
    },
    messages: {
      none: "The hospital has not sent you any messages yet. You get one when you book, move or cancel an appointment, and before it.",
      now: "Appointment:",
      kind: { BOOKED: "Booking confirmed", RESCHEDULED: "Time changed", CANCELLED: "Appointment cancelled", REMINDER: "Reminder" },
      outcome: { WAITING: "Being sent", SENT: "Sent", NOT_SENT: "Could not be sent" },
      channel: { EMAIL: "by e-mail", SMS: "by SMS", WHATSAPP: "on WhatsApp" },
    },
    devices: {
      title: "Signed in on",
      none: "You don't stay signed in on any phone. Choose it the next time you confirm your number.",
      current: "This phone",
      lastUsed: "Last used",
      signOut: "Sign out",
      signOutHere: "Sign out on this phone",
      signedOut: "That phone is signed out.",
    },
    app: {
      install: "Install the app",
      installHint: "Open these services from your home screen, like an app.",
      iphoneHint: "To put it on your home screen: tap Share, then Add to Home Screen.",
      iphoneSignIn: "The first time you open it from the home screen, confirm your number once more.",
      today: "Today",
      tomorrow: "Tomorrow",
      token: "Token",
      ahead: "Patients before you:",
      next: "You are next. Please stay near the doctor's room.",
      yourTurn: "It is your turn. Please go to the doctor now.",
      open: "All my appointments",
      notify: "Tell me on this phone when it is my turn",
      notifyOn: "This phone tells you when it is your turn, while the app is open.",
      newMessages: (count: number) => (count === 1 ? "1 new" : `${count} new`),
    },
    whatsApp: {
      title: "Get these messages on WhatsApp",
      explain: "They come from the hospital's WhatsApp number. If WhatsApp can't deliver one, it comes by SMS. You can stop at any time.",
      start: "Send them on WhatsApp",
      on: "You get these messages on WhatsApp.",
      stop: "Stop WhatsApp messages",
      failed: "That didn't work. Please try again.",
    },
    blood: {
      urgent: "Heavy bleeding or an accident?",
      explain: "The Government of India's e-RaktKosh also lists blood banks across the country and what they have in stock.",
      open: "Open e-RaktKosh",
      confirm: "Call the blood bank before you go. The treating doctor and the blood bank decide which blood is suitable.",
    },
  },
  HINDI: {
    title: "सेवाएँ",
    nav: { label: "मुख्य", home: "होम", chat: "चैट", myCare: "मेरी देखभाल" },
    back: "वापस",
    backTo: (place) => `वापस: ${place}`,
    start: "आगे बढ़ें",
    retry: "फिर कोशिश करें",
    withoutAssistant: "आप सहायक के बिना भी अपने अपॉइंटमेंट खुद देख और बदल सकते हैं।",
    askAgain: "फिर भी सहायक का उपयोग करें",
    services: {
      talk: { name: "Niva से बात करें", hint: "अपॉइंटमेंट बुक करें, बदलें या रद्द करें, या अस्पताल के बारे में पूछें" },
      messages: { name: "संदेश", hint: "अस्पताल से मिली पुष्टि और याद दिलाने वाले संदेश" },
      "my-care": { name: "मेरी देखभाल", hint: "आपके अपॉइंटमेंट और आज का टोकन" },
      blood: { name: "रक्त खोजें", hint: "रक्त कहाँ खोजें" },
    },
    messages: {
      none: "अस्पताल ने अभी तक आपको कोई संदेश नहीं भेजा है। अपॉइंटमेंट बुक करने, बदलने या रद्द करने पर और अपॉइंटमेंट से पहले आपको संदेश मिलता है।",
      now: "अपॉइंटमेंट:",
      kind: { BOOKED: "बुकिंग की पुष्टि", RESCHEDULED: "समय बदला", CANCELLED: "अपॉइंटमेंट रद्द", REMINDER: "याद दिलाने का संदेश" },
      outcome: { WAITING: "भेजा जा रहा है", SENT: "भेजा गया", NOT_SENT: "नहीं भेजा जा सका" },
      channel: { EMAIL: "ई-मेल से", SMS: "SMS से", WHATSAPP: "WhatsApp पर" },
    },
    devices: {
      title: "इन पर साइन इन है",
      none: "आप किसी भी फ़ोन पर साइन इन नहीं रहते। अगली बार नंबर की पुष्टि करते समय इसे चुनें।",
      current: "यह फ़ोन",
      lastUsed: "पिछली बार इस्तेमाल",
      signOut: "साइन आउट करें",
      signOutHere: "इस फ़ोन पर साइन आउट करें",
      signedOut: "वह फ़ोन साइन आउट हो गया है।",
    },
    app: {
      install: "ऐप इंस्टॉल करें",
      installHint: "इन सेवाओं को ऐप की तरह अपनी होम स्क्रीन से खोलें।",
      iphoneHint: "होम स्क्रीन पर रखने के लिए: शेयर पर टैप करें, फिर Add to Home Screen चुनें।",
      iphoneSignIn: "होम स्क्रीन से पहली बार खोलने पर अपना नंबर एक बार फिर पुष्टि करें।",
      today: "आज",
      tomorrow: "कल",
      token: "टोकन",
      ahead: "आपसे पहले मरीज़:",
      next: "अगली बारी आपकी है। कृपया डॉक्टर के कमरे के पास रहें।",
      yourTurn: "आपकी बारी आ गई है। कृपया अभी डॉक्टर के पास जाएँ।",
      open: "मेरे सभी अपॉइंटमेंट",
      notify: "मेरी बारी आने पर इस फ़ोन पर बताएँ",
      notifyOn: "ऐप खुला रहने पर यह फ़ोन आपकी बारी आने पर बताएगा।",
      newMessages: (count: number) => `${count} नए`,
    },
    whatsApp: {
      title: "ये संदेश WhatsApp पर पाएँ",
      explain: "ये अस्पताल के WhatsApp नंबर से आते हैं। अगर WhatsApp पर कोई संदेश नहीं पहुँच पाता, तो वह SMS से आता है। आप कभी भी बंद कर सकते हैं।",
      start: "WhatsApp पर भेजें",
      on: "आपको ये संदेश WhatsApp पर मिलते हैं।",
      stop: "WhatsApp संदेश बंद करें",
      failed: "यह नहीं हो पाया। कृपया फिर से कोशिश करें।",
    },
    blood: {
      urgent: "बहुत खून बह रहा है या दुर्घटना हुई है?",
      explain: "भारत सरकार के e-RaktKosh पर देश भर के ब्लड बैंक और उनके पास उपलब्ध रक्त की जानकारी भी मिलती है।",
      open: "e-RaktKosh खोलें",
      confirm: "जाने से पहले ब्लड बैंक को कॉल करें। कौन सा रक्त सही है, यह इलाज करने वाले डॉक्टर और ब्लड बैंक तय करते हैं।",
    },
  },
  KANNADA: {
    title: "ಸೇವೆಗಳು",
    nav: { label: "ಮುಖ್ಯ", home: "ಮುಖಪುಟ", chat: "ಚಾಟ್", myCare: "ನನ್ನ ಆರೈಕೆ" },
    back: "ಹಿಂದೆ",
    backTo: (place) => `ಹಿಂದೆ: ${place}`,
    start: "ಮುಂದುವರಿಯಿರಿ",
    retry: "ಮತ್ತೆ ಪ್ರಯತ್ನಿಸಿ",
    withoutAssistant: "ಸಹಾಯಕವಿಲ್ಲದೆಯೂ ನಿಮ್ಮ ಅಪಾಯಿಂಟ್‌ಮೆಂಟ್‌ಗಳನ್ನು ನೀವೇ ನೋಡಬಹುದು ಮತ್ತು ಬದಲಾಯಿಸಬಹುದು.",
    askAgain: "ಆದರೂ ಸಹಾಯಕವನ್ನು ಬಳಸಿ",
    services: {
      talk: { name: "Niva ಜೊತೆ ಮಾತನಾಡಿ", hint: "ಅಪಾಯಿಂಟ್‌ಮೆಂಟ್ ಬುಕ್ ಮಾಡಿ, ಬದಲಾಯಿಸಿ ಅಥವಾ ರದ್ದು ಮಾಡಿ, ಅಥವಾ ಆಸ್ಪತ್ರೆಯ ಬಗ್ಗೆ ಕೇಳಿ" },
      messages: { name: "ಸಂದೇಶಗಳು", hint: "ಆಸ್ಪತ್ರೆಯ ದೃಢೀಕರಣ ಮತ್ತು ನೆನಪಿನ ಸಂದೇಶಗಳು" },
      "my-care": { name: "ನನ್ನ ಆರೈಕೆ", hint: "ನಿಮ್ಮ ಅಪಾಯಿಂಟ್‌ಮೆಂಟ್‌ಗಳು ಮತ್ತು ಇಂದಿನ ಟೋಕನ್" },
      blood: { name: "ರಕ್ತ ಹುಡುಕಿ", hint: "ರಕ್ತವನ್ನು ಎಲ್ಲಿ ಹುಡುಕಬೇಕು" },
    },
    messages: {
      none: "ಆಸ್ಪತ್ರೆ ಇನ್ನೂ ನಿಮಗೆ ಯಾವುದೇ ಸಂದೇಶ ಕಳುಹಿಸಿಲ್ಲ. ಅಪಾಯಿಂಟ್‌ಮೆಂಟ್ ಬುಕ್ ಮಾಡಿದಾಗ, ಬದಲಾಯಿಸಿದಾಗ ಅಥವಾ ರದ್ದು ಮಾಡಿದಾಗ ಮತ್ತು ಅದಕ್ಕೂ ಮೊದಲು ಸಂದೇಶ ಬರುತ್ತದೆ.",
      now: "ಅಪಾಯಿಂಟ್‌ಮೆಂಟ್:",
      kind: { BOOKED: "ಬುಕಿಂಗ್ ಖಚಿತವಾಗಿದೆ", RESCHEDULED: "ಸಮಯ ಬದಲಾಗಿದೆ", CANCELLED: "ಅಪಾಯಿಂಟ್‌ಮೆಂಟ್ ರದ್ದಾಗಿದೆ", REMINDER: "ನೆನಪಿನ ಸಂದೇಶ" },
      outcome: { WAITING: "ಕಳುಹಿಸಲಾಗುತ್ತಿದೆ", SENT: "ಕಳುಹಿಸಲಾಗಿದೆ", NOT_SENT: "ಕಳುಹಿಸಲು ಆಗಲಿಲ್ಲ" },
      channel: { EMAIL: "ಇ-ಮೇಲ್ ಮೂಲಕ", SMS: "SMS ಮೂಲಕ", WHATSAPP: "WhatsApp ನಲ್ಲಿ" },
    },
    devices: {
      title: "ಇವುಗಳಲ್ಲಿ ಸೈನ್ ಇನ್ ಆಗಿದೆ",
      none: "ನೀವು ಯಾವುದೇ ಫೋನ್‌ನಲ್ಲಿ ಸೈನ್ ಇನ್ ಆಗಿ ಉಳಿದಿಲ್ಲ. ಮುಂದಿನ ಬಾರಿ ಸಂಖ್ಯೆಯನ್ನು ದೃಢೀಕರಿಸುವಾಗ ಇದನ್ನು ಆಯ್ಕೆ ಮಾಡಿ.",
      current: "ಈ ಫೋನ್",
      lastUsed: "ಕೊನೆಯ ಬಳಕೆ",
      signOut: "ಸೈನ್ ಔಟ್ ಮಾಡಿ",
      signOutHere: "ಈ ಫೋನ್‌ನಲ್ಲಿ ಸೈನ್ ಔಟ್ ಮಾಡಿ",
      signedOut: "ಆ ಫೋನ್ ಸೈನ್ ಔಟ್ ಆಗಿದೆ.",
    },
    app: {
      install: "ಆ್ಯಪ್ ಇನ್‌ಸ್ಟಾಲ್ ಮಾಡಿ",
      installHint: "ಈ ಸೇವೆಗಳನ್ನು ಆ್ಯಪ್‌ನಂತೆ ನಿಮ್ಮ ಹೋಮ್ ಸ್ಕ್ರೀನ್‌ನಿಂದ ತೆರೆಯಿರಿ.",
      iphoneHint: "ಹೋಮ್ ಸ್ಕ್ರೀನ್‌ಗೆ ಸೇರಿಸಲು: ಶೇರ್ ಒತ್ತಿ, ನಂತರ Add to Home Screen ಆಯ್ಕೆಮಾಡಿ.",
      iphoneSignIn: "ಹೋಮ್ ಸ್ಕ್ರೀನ್‌ನಿಂದ ಮೊದಲ ಬಾರಿ ತೆರೆದಾಗ ನಿಮ್ಮ ಸಂಖ್ಯೆಯನ್ನು ಮತ್ತೊಮ್ಮೆ ಖಚಿತಪಡಿಸಿ.",
      today: "ಇಂದು",
      tomorrow: "ನಾಳೆ",
      token: "ಟೋಕನ್",
      ahead: "ನಿಮಗಿಂತ ಮೊದಲು ಇರುವ ರೋಗಿಗಳು:",
      next: "ಮುಂದಿನ ಸರದಿ ನಿಮ್ಮದು. ದಯವಿಟ್ಟು ವೈದ್ಯರ ಕೊಠಡಿಯ ಬಳಿ ಇರಿ.",
      yourTurn: "ಈಗ ನಿಮ್ಮ ಸರದಿ. ದಯವಿಟ್ಟು ಈಗ ವೈದ್ಯರ ಬಳಿ ಹೋಗಿ.",
      open: "ನನ್ನ ಎಲ್ಲಾ ಅಪಾಯಿಂಟ್‌ಮೆಂಟ್‌ಗಳು",
      notify: "ನನ್ನ ಸರದಿ ಬಂದಾಗ ಈ ಫೋನ್‌ನಲ್ಲಿ ತಿಳಿಸಿ",
      notifyOn: "ಆ್ಯಪ್ ತೆರೆದಿರುವಾಗ ನಿಮ್ಮ ಸರದಿ ಬಂದರೆ ಈ ಫೋನ್ ತಿಳಿಸುತ್ತದೆ.",
      newMessages: (count: number) => `${count} ಹೊಸದು`,
    },
    whatsApp: {
      title: "ಈ ಸಂದೇಶಗಳನ್ನು WhatsApp ನಲ್ಲಿ ಪಡೆಯಿರಿ",
      explain: "ಇವು ಆಸ್ಪತ್ರೆಯ WhatsApp ಸಂಖ್ಯೆಯಿಂದ ಬರುತ್ತವೆ. WhatsApp ನಲ್ಲಿ ಸಂದೇಶ ತಲುಪದಿದ್ದರೆ, ಅದು SMS ಮೂಲಕ ಬರುತ್ತದೆ. ನೀವು ಯಾವಾಗ ಬೇಕಾದರೂ ನಿಲ್ಲಿಸಬಹುದು.",
      start: "WhatsApp ನಲ್ಲಿ ಕಳುಹಿಸಿ",
      on: "ನೀವು ಈ ಸಂದೇಶಗಳನ್ನು WhatsApp ನಲ್ಲಿ ಪಡೆಯುತ್ತೀರಿ.",
      stop: "WhatsApp ಸಂದೇಶಗಳನ್ನು ನಿಲ್ಲಿಸಿ",
      failed: "ಅದು ಆಗಲಿಲ್ಲ. ದಯವಿಟ್ಟು ಮತ್ತೆ ಪ್ರಯತ್ನಿಸಿ.",
    },
    blood: {
      urgent: "ತೀವ್ರ ರಕ್ತಸ್ರಾವ ಅಥವಾ ಅಪಘಾತವೇ?",
      explain: "ಭಾರತ ಸರ್ಕಾರದ e-RaktKosh ನಲ್ಲಿ ದೇಶದಾದ್ಯಂತದ ರಕ್ತನಿಧಿಗಳು ಮತ್ತು ಅವುಗಳಲ್ಲಿ ಲಭ್ಯವಿರುವ ರಕ್ತದ ಮಾಹಿತಿಯೂ ಇದೆ.",
      open: "e-RaktKosh ತೆರೆಯಿರಿ",
      confirm: "ಹೋಗುವ ಮೊದಲು ರಕ್ತನಿಧಿಗೆ ಕರೆ ಮಾಡಿ. ಯಾವ ರಕ್ತ ಸೂಕ್ತ ಎಂಬುದನ್ನು ಚಿಕಿತ್ಸೆ ನೀಡುವ ವೈದ್ಯರು ಮತ್ತು ರಕ್ತನಿಧಿ ನಿರ್ಧರಿಸುತ್ತಾರೆ.",
    },
  },
};
