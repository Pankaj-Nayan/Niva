import type { Language } from "@/lib/api/types";

const ENGLISH = {
  language: "Language",
  patient: "I'm a patient",
  patientHint: "Book, move or cancel an appointment",
  staff: "I'm hospital staff",
  staffHint: "Log in to your workspace",
  emergency: "In an emergency, call 112.",
  whichHospital: "Which hospital?",
  hospital: "Hospital code or link",
  hospitalHint: "You find it on the hospital's website, in a message from the hospital or at its reception. Example: city-general",
  notACode: "This is not a hospital code. It has only small English letters, numbers and hyphens.",
  next: "Continue",
  back: "Back",
};

/** What people read before they have chosen a hospital. */
export const START_TEXTS: Record<Language, typeof ENGLISH> = {
  ENGLISH,
  HINDI: {
    language: "भाषा",
    patient: "मैं मरीज़ हूँ",
    patientHint: "अपॉइंटमेंट बुक करें, बदलें या रद्द करें",
    staff: "मैं अस्पताल का स्टाफ हूँ",
    staffHint: "अपने काम के पेज में लॉग इन करें",
    emergency: "आपातकाल में 112 पर कॉल करें।",
    whichHospital: "कौन सा अस्पताल?",
    hospital: "अस्पताल का कोड या लिंक",
    hospitalHint: "यह अस्पताल की वेबसाइट पर, अस्पताल के संदेश में या रिसेप्शन पर मिलेगा। उदाहरण: city-general",
    notACode: "यह अस्पताल का कोड नहीं है। इसमें केवल अंग्रेज़ी के छोटे अक्षर, अंक और हाइफ़न होते हैं।",
    next: "आगे बढ़ें",
    back: "वापस",
  },
  KANNADA: {
    language: "ಭಾಷೆ",
    patient: "ನಾನು ರೋಗಿ",
    patientHint: "ಅಪಾಯಿಂಟ್‌ಮೆಂಟ್ ಬುಕ್ ಮಾಡಿ, ಬದಲಾಯಿಸಿ ಅಥವಾ ರದ್ದು ಮಾಡಿ",
    staff: "ನಾನು ಆಸ್ಪತ್ರೆ ಸಿಬ್ಬಂದಿ",
    staffHint: "ನಿಮ್ಮ ಕೆಲಸದ ಪುಟಕ್ಕೆ ಲಾಗ್ ಇನ್ ಮಾಡಿ",
    emergency: "ತುರ್ತು ಸಂದರ್ಭದಲ್ಲಿ 112ಕ್ಕೆ ಕರೆ ಮಾಡಿ.",
    whichHospital: "ಯಾವ ಆಸ್ಪತ್ರೆ?",
    hospital: "ಆಸ್ಪತ್ರೆಯ ಕೋಡ್ ಅಥವಾ ಲಿಂಕ್",
    hospitalHint: "ಇದು ಆಸ್ಪತ್ರೆಯ ವೆಬ್‌ಸೈಟ್‌ನಲ್ಲಿ, ಆಸ್ಪತ್ರೆಯ ಸಂದೇಶದಲ್ಲಿ ಅಥವಾ ಸ್ವಾಗತ ಕೌಂಟರ್‌ನಲ್ಲಿ ಸಿಗುತ್ತದೆ. ಉದಾಹರಣೆ: city-general",
    notACode: "ಇದು ಆಸ್ಪತ್ರೆಯ ಕೋಡ್ ಅಲ್ಲ. ಅದರಲ್ಲಿ ಇಂಗ್ಲಿಷ್‌ನ ಸಣ್ಣ ಅಕ್ಷರಗಳು, ಅಂಕಿಗಳು ಮತ್ತು ಹೈಫನ್ ಮಾತ್ರ ಇರುತ್ತವೆ.",
    next: "ಮುಂದುವರಿಯಿರಿ",
    back: "ಹಿಂದೆ",
  },
};
