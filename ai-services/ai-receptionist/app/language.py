"""Everything that depends on the caller's language: fixed texts and keyword recognition.

Recognition of requests for a person, and yes or no is deliberately not left to the model: these decide
whether something irreversible happens. Emergencies are recognised in app/urgency.py.
"""

import re
import unicodedata
from datetime import datetime
from enum import StrEnum


class Language(StrEnum):
    ENGLISH = "en"
    HINDI = "hi"
    KANNADA = "kn"


LANGUAGE_NAMES = {Language.ENGLISH: "English", Language.HINDI: "Hindi", Language.KANNADA: "Kannada"}


class Intent(StrEnum):
    BOOK = "BOOK"
    RESCHEDULE = "RESCHEDULE"
    CANCEL = "CANCEL"
    HUMAN = "HUMAN"
    EMERGENCY = "EMERGENCY"
    INFORMATION = "INFORMATION"


class Answer(StrEnum):
    YES = "YES"
    NO = "NO"
    OTHER = "OTHER"


# Order matters: the first match wins.
_KEYWORDS: dict[Intent, tuple[str, ...]] = {
    Intent.HUMAN: (
        "human", "real person", "speak to someone", "talk to someone", "speak to a person",
        "talk to a person", "speak to staff", "talk to staff", "receptionist", "operator",
        "insaan se", "staff se", "kisi se baat", "sibbandi",
        "किसी व्यक्ति से", "इंसान से", "स्टाफ से", "किसी से बात",
        "ವ್ಯಕ್ತಿಯೊಂದಿಗೆ", "ಸಿಬ್ಬಂದಿ", "ಯಾರೊಂದಿಗಾದರೂ",
    ),
    Intent.RESCHEDULE: (
        "reschedule", "change my appointment", "move my appointment", "postpone", "another time",
        "samay badal", "time badal", "appointment badal", "samaya badal", "mundood",
        "समय बदल", "अपॉइंटमेंट बदल", "ಸಮಯ ಬದಲ", "ಮುಂದೂಡ",
    ),
    Intent.CANCEL: ("cancel", "cancellation", "radd", "raddu", "रद्द", "कैंसिल", "ರದ್ದು", "ಕ್ಯಾನ್ಸಲ್"),
    Intent.INFORMATION: (
        "fee", "fees", "cost", "costs", "price", "prices", "charge", "charges", "how much", "payment", "pay",
        "refund", "insurance", "cashless", "visiting", "visitor", "visitors", "parking", "address",
        "directions", "canteen", "cafeteria", "wifi", "wi-fi", "pharmacy", "wheelchair",
        "shulk", "kharcha", "kitne paise", "bima", "milne ka samay", "shulka", "vime", "vilasa",
        "शुल्क", "फीस", "फ़ीस", "खर्च", "ख़र्च", "कीमत", "क़ीमत", "कितने पैसे", "कितना पैसा", "भुगतान", "बीमा",
        "मिलने का समय", "मुलाकात का समय", "मुलाक़ात का समय", "पार्किंग", "का पता", "कैंटीन", "फार्मेसी", "व्हीलचेयर",
        "ಶುಲ್ಕ", "ಫೀಸ್", "ವೆಚ್ಚ", "ಬೆಲೆ", "ಎಷ್ಟು ಹಣ", "ಪಾವತಿ", "ವಿಮೆ", "ಭೇಟಿ ಸಮಯ", "ಭೇಟಿಯ ಸಮಯ", "ಭೇಟಿ ನೀಡುವ ಸಮಯ",
        "ಸಂದರ್ಶಕ", "ಪಾರ್ಕಿಂಗ್", "ವಾಹನ ನಿಲುಗಡೆ", "ವಿಳಾಸ", "ಕ್ಯಾಂಟೀನ್", "ಔಷಧಾಲಯ", "ಗಾಲಿಕುರ್ಚಿ",
    ),
    Intent.BOOK: (
        "book", "booking", "appointment", "see a doctor", "consult", "consultation", "dikhana", "bheti",
        "अपॉइंटमेंट", "अपॉइन्टमेंट", "बुक", "दिखाना", "ಅಪಾಯಿಂಟ್ಮೆಂಟ್", "ಅಪಾಯಿಂಟ್‌ಮೆಂಟ್", "ಬುಕ್", "ಭೇಟಿ",
    ),
}  # fmt: skip


def _pattern(words: tuple[str, ...]) -> re.Pattern[str]:
    # \b doesn't work next to Indic vowel signs, so those scripts match anywhere.
    parts = [rf"\b{re.escape(w)}\b" if w.isascii() else re.escape(_normalize(w)) for w in words]
    return re.compile("|".join(parts))


def _normalize(text: str) -> str:
    return unicodedata.normalize("NFC", text).lower().replace("’", "'")


_PATTERNS = {intent: _pattern(words) for intent, words in _KEYWORDS.items()}


def detect_intent(text: str) -> Intent | None:
    normalized = _normalize(text)
    return next((intent for intent, p in _PATTERNS.items() if p.search(normalized)), None)


class InformationTopic(StrEnum):
    HOSPITAL = "HOSPITAL"
    TIMES = "TIMES"  # of the hospital, or of a doctor


# Opening hours and a doctor's hours are asked for with the same words.
_TIMES = _pattern((
    "timing", "timings", "hours", "open", "opens", "closed", "close", "closes",
    "kab khulta", "samay kya", "yavaga tereyuttade",
    "समय क्या", "खुलता", "खुला", "खुलती", "बंद होता", "बंद होती", "ಸಮಯ ಏನು", "ತೆರೆ", "ಮುಚ್ಚ",
))  # fmt: skip
_QUESTION = _pattern((
    "what", "when", "where", "which", "who", "how", "why", "is there", "are there", "do you", "does the",
    "can i", "can we", "may i", "is it", "are you",
    "kya", "kab", "kahan", "kitna", "kitne", "kaise", "yavaga", "elli", "eshtu", "hege", "ideya",
    "क्या", "कब", "कहाँ", "कहां", "कितन", "कैसे", "कौन",
    "ಏನು", "ಯಾವಾಗ", "ಎಲ್ಲಿ", "ಎಷ್ಟು", "ಹೇಗೆ", "ಯಾರು", "ಯಾವ", "ಇದೆಯಾ", "ಇದೆಯೇ", "ಬಹುದಾ", "ಬಹುದೇ",
))  # fmt: skip
_ABOUT_THE_ASSISTANT = _pattern((
    "how are you", "who are you", "what can you do", "help me", "you help", "kaise ho", "hegiddira",
    "आप कौन", "आप कैसे", "कैसे हैं", "मदद", "ನೀವು ಯಾರು", "ಹೇಗಿದ್ದೀರ", "ಸಹಾಯ",
))  # fmt: skip


def information_topic(text: str) -> InformationTopic | None:
    """Whether the caller asks for something only the hospital's approved documents may answer."""
    normalized = _normalize(text)
    if _PATTERNS[Intent.INFORMATION].search(normalized):
        return InformationTopic.HOSPITAL
    return InformationTopic.TIMES if _TIMES.search(normalized) else None


def is_question(text: str) -> bool:
    """Except small talk and questions about the assistant or an appointment, which need no source."""
    normalized = _normalize(text)
    if _ABOUT_THE_ASSISTANT.search(normalized) or detect_intent(text) is not None:
        return False
    return "?" in normalized or _QUESTION.search(normalized) is not None


_YES = {
    "yes", "y", "yeah", "yep", "ok", "okay", "sure", "confirm", "confirmed", "correct", "right",
    "haan", "haa", "han", "ji", "theek", "haudu", "houdu", "sari",
    "हाँ", "हां", "हा", "जी", "ठीक", "सही", "पक्का", "ಹೌದು", "ಸರಿ", "ಖಚಿತ",
}  # fmt: skip
_NO = {
    "no", "nope", "n", "not", "don't", "dont", "never", "stop", "wait", "wrong",
    "nahi", "nahin", "mat", "beda", "illa",
    "नहीं", "नही", "मत", "ना", "ಬೇಡ", "ಇಲ್ಲ",
}  # fmt: skip
_FILLER = {
    "please", "it", "that", "that's", "thats", "is", "this", "do", "go", "ahead", "the", "my", "i",
    "thanks", "thank", "you", "appointment", "fine", "good", "all", "hai", "है", "कृपया", "धन्यवाद",
    "karo", "karein", "karen", "kar", "dijiye", "maadi", "madi",
    "करें", "करो", "कर", "दो", "दीजिए", "ಮಾಡಿ", "ದಯವಿಟ್ಟು", "ಧನ್ಯವಾದ", "ಧನ್ಯವಾದಗಳು",
}  # fmt: skip
_ACTION_WORDS = {
    Intent.BOOK: {"book", "बुक", "ಬುಕ್"},
    Intent.CANCEL: {"cancel", "radd", "raddu", "रद्द", "कैंसिल", "ರದ್ದು"},
    Intent.RESCHEDULE: {"reschedule", "move", "change"},
}


def classify_answer(text: str, action: Intent) -> Answer:
    """YES only if nothing in the message could mean anything else ("yes, but at 11" is OTHER)."""
    words = [w for w in (part.strip(".,!?।\"'()") for part in _normalize(text).split()) if w]
    yes, no = (any(w in known for w in words) for known in (_YES, _NO))
    if no and not yes and len(words) <= 4:
        return Answer.NO
    allowed = _YES | _FILLER | _ACTION_WORDS[action]
    if yes and not no and all(w in allowed for w in words):
        return Answer.YES
    return Answer.OTHER


_TEXTS: dict[str, dict[Language, str]] = {
    # Only the mock provider says these; a real model finds its own words.
    "mock_hello": {
        Language.ENGLISH: "Hello! I can book, move or cancel an appointment. What would you like to do?",
        Language.HINDI: "नमस्ते! मैं अपॉइंटमेंट बुक कर सकती हूँ, बदल सकती हूँ या रद्द कर सकती हूँ। आप क्या चाहेंगे?",
        Language.KANNADA: "ನಮಸ್ಕಾರ! ನಾನು ಅಪಾಯಿಂಟ್‌ಮೆಂಟ್ ಬುಕ್ ಮಾಡಬಹುದು, ಬದಲಾಯಿಸಬಹುದು ಅಥವಾ ರದ್ದು ಮಾಡಬಹುದು. ಏನು ಬೇಕು?",
    },
    "mock_failed": {
        Language.ENGLISH: "Sorry, that did not work: {problem}. Would you like to try something else?",
        Language.HINDI: "क्षमा करें, यह नहीं हो पाया: {problem}. क्या आप कुछ और आज़माना चाहेंगे?",
        Language.KANNADA: "ಕ್ಷಮಿಸಿ, ಇದು ಸಾಧ್ಯವಾಗಲಿಲ್ಲ: {problem}. ಬೇರೆ ಏನಾದರೂ ಪ್ರಯತ್ನಿಸುತ್ತೀರಾ?",
    },
    "mock_no_doctor": {
        Language.ENGLISH: "I could not find any doctor.",
        Language.HINDI: "मुझे कोई डॉक्टर नहीं मिला।",
        Language.KANNADA: "ಯಾವ ವೈದ್ಯರೂ ಸಿಗಲಿಲ್ಲ.",
    },
    "mock_which_doctor": {
        Language.ENGLISH: "Which doctor would you like to see? We have {names}.",
        Language.HINDI: "आप किस डॉक्टर से मिलना चाहेंगे? हमारे यहाँ हैं: {names}।",
        Language.KANNADA: "ಯಾವ ವೈದ್ಯರನ್ನು ನೋಡಲು ಬಯಸುತ್ತೀರಿ? ನಮ್ಮಲ್ಲಿ ಇರುವವರು: {names}.",
    },
    "mock_who": {
        Language.ENGLISH: "May I have the patient's full name and phone number?",
        Language.HINDI: "कृपया मरीज़ का पूरा नाम और फ़ोन नंबर बताएँ। (जैसे: मेरा नाम ...)",
        Language.KANNADA: "ದಯವಿಟ್ಟು ರೋಗಿಯ ಪೂರ್ಣ ಹೆಸರು ಮತ್ತು ಫೋನ್ ಸಂಖ್ಯೆ ತಿಳಿಸಿ. (ಉದಾ: ನನ್ನ ಹೆಸರು ...)",
    },
    "mock_name": {
        Language.ENGLISH: "What is the patient's full name? (For example: my name is ...)",
        Language.HINDI: "कृपया मरीज़ का पूरा नाम बताएँ। (जैसे: मेरा नाम ...)",
        Language.KANNADA: "ದಯವಿಟ್ಟು ರೋಗಿಯ ಪೂರ್ಣ ಹೆಸರು ತಿಳಿಸಿ. (ಉದಾ: ನನ್ನ ಹೆಸರು ...)",
    },
    "mock_which_phone": {
        Language.ENGLISH: "Which phone number was the appointment booked with?",
        Language.HINDI: "अपॉइंटमेंट किस फ़ोन नंबर से बुक किया गया था?",
        Language.KANNADA: "ಅಪಾಯಿಂಟ್‌ಮೆಂಟ್ ಅನ್ನು ಯಾವ ಫೋನ್ ಸಂಖ್ಯೆಯಿಂದ ಬುಕ್ ಮಾಡಲಾಗಿತ್ತು?",
    },
    "mock_none_found": {
        Language.ENGLISH: "I could not find an upcoming appointment for this phone number.",
        Language.HINDI: "इस फ़ोन नंबर का कोई आगामी अपॉइंटमेंट नहीं मिला।",
        Language.KANNADA: "ಈ ಫೋನ್ ಸಂಖ್ಯೆಗೆ ಮುಂಬರುವ ಯಾವುದೇ ಅಪಾಯಿಂಟ್‌ಮೆಂಟ್ ಸಿಗಲಿಲ್ಲ.",
    },
    "mock_no_time": {
        Language.ENGLISH: "{doctor} has no free time in the next week.",
        Language.HINDI: "अगले सप्ताह {doctor} के पास कोई समय खाली नहीं है।",
        Language.KANNADA: "ಮುಂದಿನ ವಾರ {doctor} ಅವರ ಬಳಿ ಬಿಡುವಿನ ಸಮಯವಿಲ್ಲ.",
    },
    "mock_offer": {
        Language.ENGLISH: "{doctor} is free at: {times}. Which one suits you (1, 2 or 3)?",
        Language.HINDI: "{doctor} इन समयों पर उपलब्ध हैं: {times}. आपको कौन सा ठीक रहेगा (1, 2 या 3)?",
        Language.KANNADA: "{doctor} ಈ ಸಮಯಗಳಲ್ಲಿ ಲಭ್ಯ: {times}. ನಿಮಗೆ ಯಾವುದು ಸರಿ (1, 2 ಅಥವಾ 3)?",
    },
    "emergency": {
        Language.ENGLISH: "This may be an emergency. Please call 112 or go to the nearest emergency "
        "department right now. I am also alerting our staff.",
        Language.HINDI: "यह आपातकालीन स्थिति हो सकती है। कृपया तुरंत 112 पर कॉल करें या नज़दीकी "
        "आपातकालीन विभाग जाएँ। मैं हमारे स्टाफ को भी सूचित कर रही हूँ।",
        Language.KANNADA: "ಇದು ತುರ್ತು ಪರಿಸ್ಥಿತಿ ಇರಬಹುದು. ದಯವಿಟ್ಟು ತಕ್ಷಣ 112ಕ್ಕೆ ಕರೆ ಮಾಡಿ ಅಥವಾ ಹತ್ತಿರದ "
        "ತುರ್ತು ವಿಭಾಗಕ್ಕೆ ಹೋಗಿ. ನಮ್ಮ ಸಿಬ್ಬಂದಿಗೂ ತಿಳಿಸುತ್ತಿದ್ದೇನೆ.",
    },
    "urgent_notice": {
        Language.ENGLISH: "If it gets worse, or there is chest pain, trouble breathing or fainting, call 112 "
        "at once. I have let our staff know.",
        Language.HINDI: "अगर हालत बिगड़े, या सीने में दर्द, सांस लेने में तकलीफ़ या बेहोशी हो, तो तुरंत 112 पर कॉल करें। "
        "मैंने हमारे स्टाफ को बता दिया है।",
        Language.KANNADA: "ಸ್ಥಿತಿ ಹದಗೆಟ್ಟರೆ, ಅಥವಾ ಎದೆ ನೋವು, ಉಸಿರಾಟದ ತೊಂದರೆ ಅಥವಾ ಪ್ರಜ್ಞೆ ತಪ್ಪಿದರೆ, ತಕ್ಷಣ 112ಕ್ಕೆ ಕರೆ ಮಾಡಿ. "
        "ನಮ್ಮ ಸಿಬ್ಬಂದಿಗೆ ತಿಳಿಸಿದ್ದೇನೆ.",
    },
    "callback": {
        Language.ENGLISH: "I have no approved information about that, so I don't want to guess. A member "
        "of our staff will call you back about your question. Can I help with an appointment?",
        Language.HINDI: "इस बारे में मेरे पास स्वीकृत जानकारी नहीं है, इसलिए मैं अनुमान नहीं लगाऊँगी। हमारे स्टाफ का "
        "कोई सदस्य आपके प्रश्न के लिए आपको वापस कॉल करेगा। क्या मैं अपॉइंटमेंट में मदद करूँ?",
        Language.KANNADA: "ಇದರ ಬಗ್ಗೆ ನನ್ನ ಬಳಿ ಅನುಮೋದಿತ ಮಾಹಿತಿ ಇಲ್ಲ, ಆದ್ದರಿಂದ ಊಹಿಸಿ ಹೇಳುವುದಿಲ್ಲ. ನಿಮ್ಮ ಪ್ರಶ್ನೆಯ ಬಗ್ಗೆ ನಮ್ಮ "
        "ಸಿಬ್ಬಂದಿ ನಿಮಗೆ ಮರಳಿ ಕರೆ ಮಾಡುತ್ತಾರೆ. ಅಪಾಯಿಂಟ್‌ಮೆಂಟ್ ಬಗ್ಗೆ ಸಹಾಯ ಬೇಕೇ?",
    },
    "handoff": {
        Language.ENGLISH: "I am passing this conversation to our staff. They will take over from here.",
        Language.HINDI: "मैं यह बातचीत हमारे स्टाफ को सौंप रही हूँ। वे आगे आपकी मदद करेंगे।",
        Language.KANNADA: "ಈ ಸಂಭಾಷಣೆಯನ್ನು ನಮ್ಮ ಸಿಬ್ಬಂದಿಗೆ ವರ್ಗಾಯಿಸುತ್ತಿದ್ದೇನೆ. ಅವರು ಮುಂದೆ ಸಹಾಯ ಮಾಡುತ್ತಾರೆ.",
    },
    "confirm_book": {
        Language.ENGLISH: "Please confirm: book {doctor} on {time} for {name}, phone {phone}? (yes/no)",
        Language.HINDI: "कृपया पुष्टि करें: {name} (फ़ोन {phone}) के लिए {doctor} के साथ {time} का "
        "अपॉइंटमेंट बुक करूँ? (हाँ/नहीं)",
        Language.KANNADA: "ದಯವಿಟ್ಟು ಖಚಿತಪಡಿಸಿ: {name} (ಫೋನ್ {phone}) ಅವರಿಗೆ {doctor} ಜೊತೆ {time} "
        "ಅಪಾಯಿಂಟ್‌ಮೆಂಟ್ ಬುಕ್ ಮಾಡಲೇ? (ಹೌದು/ಇಲ್ಲ)",
    },
    "family_consent": {
        Language.ENGLISH: "{name} will be registered as your family member, and the hospital will reach them "
        "through your number {phone}.",
        Language.HINDI: "{name} को आपके परिवार के सदस्य के रूप में दर्ज किया जाएगा, और अस्पताल उनसे आपके नंबर "
        "{phone} पर संपर्क करेगा।",
        Language.KANNADA: "{name} ಅವರನ್ನು ನಿಮ್ಮ ಕುಟುಂಬದ ಸದಸ್ಯರಾಗಿ ನೋಂದಾಯಿಸಲಾಗುತ್ತದೆ, ಮತ್ತು ಆಸ್ಪತ್ರೆ ಅವರನ್ನು "
        "ನಿಮ್ಮ ಸಂಖ್ಯೆ {phone} ಮೂಲಕ ಸಂಪರ್ಕಿಸುತ್ತದೆ.",
    },
    "confirm_reschedule": {
        Language.ENGLISH: "Please confirm: move the appointment with {doctor} from {old_time} "
        "to {time}? (yes/no)",
        Language.HINDI: "कृपया पुष्टि करें: {doctor} के साथ अपॉइंटमेंट {old_time} से बदलकर {time} करूँ? (हाँ/नहीं)",
        Language.KANNADA: "ದಯವಿಟ್ಟು ಖಚಿತಪಡಿಸಿ: {doctor} ಜೊತೆಗಿನ ಅಪಾಯಿಂಟ್‌ಮೆಂಟ್ ಅನ್ನು {old_time} ಇಂದ {time} "
        "ಗೆ ಬದಲಾಯಿಸಲೇ? (ಹೌದು/ಇಲ್ಲ)",
    },
    "confirm_cancel": {
        Language.ENGLISH: "Please confirm: cancel the appointment with {doctor} on {time}? (yes/no)",
        Language.HINDI: "कृपया पुष्टि करें: {doctor} के साथ {time} का अपॉइंटमेंट रद्द करूँ? (हाँ/नहीं)",
        Language.KANNADA: "ದಯವಿಟ್ಟು ಖಚಿತಪಡಿಸಿ: {doctor} ಜೊತೆ {time} ಅಪಾಯಿಂಟ್‌ಮೆಂಟ್ ರದ್ದು ಮಾಡಲೇ? (ಹೌದು/ಇಲ್ಲ)",
    },
    "done_book": {
        Language.ENGLISH: "Your appointment with {doctor} on {time} is booked. Anything else?",
        Language.HINDI: "{doctor} के साथ {time} का आपका अपॉइंटमेंट बुक हो गया है। और कुछ?",
        Language.KANNADA: "{doctor} ಜೊತೆ {time} ನಿಮ್ಮ ಅಪಾಯಿಂಟ್‌ಮೆಂಟ್ ಬುಕ್ ಆಗಿದೆ. ಬೇರೆ ಏನಾದರೂ?",
    },
    "done_reschedule": {
        Language.ENGLISH: "Your appointment with {doctor} is now on {time}. Anything else?",
        Language.HINDI: "{doctor} के साथ आपका अपॉइंटमेंट अब {time} पर है। और कुछ?",
        Language.KANNADA: "{doctor} ಜೊತೆಗಿನ ನಿಮ್ಮ ಅಪಾಯಿಂಟ್‌ಮೆಂಟ್ ಈಗ {time} ಕ್ಕೆ ಇದೆ. ಬೇರೆ ಏನಾದರೂ?",
    },
    "done_cancel": {
        Language.ENGLISH: "Your appointment with {doctor} on {time} is cancelled. Anything else?",
        Language.HINDI: "{doctor} के साथ {time} का आपका अपॉइंटमेंट रद्द हो गया है। और कुछ?",
        Language.KANNADA: "{doctor} ಜೊತೆ {time} ನಿಮ್ಮ ಅಪಾಯಿಂಟ್‌ಮೆಂಟ್ ರದ್ದಾಗಿದೆ. ಬೇರೆ ಏನಾದರೂ?",
    },
    "declined": {
        Language.ENGLISH: "All right, I have not changed anything. What would you like to do instead?",
        Language.HINDI: "ठीक है, मैंने कुछ नहीं बदला। आप इसके बजाय क्या करना चाहेंगे?",
        Language.KANNADA: "ಸರಿ, ನಾನು ಏನನ್ನೂ ಬದಲಾಯಿಸಿಲ್ಲ. ಬದಲಿಗೆ ಏನು ಮಾಡಲು ಬಯಸುತ್ತೀರಿ?",
    },
    "no_medical_advice": {
        Language.ENGLISH: "I can't give medical advice, name illnesses or suggest medicines. A doctor can "
        "help with that: shall I book you an appointment? In an emergency, call 112.",
        Language.HINDI: "मैं चिकित्सा सलाह नहीं दे सकती, बीमारी नहीं बता सकती और दवा नहीं सुझा सकती। इसमें डॉक्टर मदद "
        "कर सकते हैं: क्या मैं आपके लिए अपॉइंटमेंट बुक करूँ? आपातकाल में 112 पर कॉल करें।",
        Language.KANNADA: "ನಾನು ವೈದ್ಯಕೀಯ ಸಲಹೆ ನೀಡಲು, ಕಾಯಿಲೆಯನ್ನು ಹೇಳಲು ಅಥವಾ ಔಷಧಿ ಸೂಚಿಸಲು ಸಾಧ್ಯವಿಲ್ಲ. ವೈದ್ಯರು ಇದರಲ್ಲಿ ಸಹಾಯ "
        "ಮಾಡುತ್ತಾರೆ: ನಿಮಗೆ ಅಪಾಯಿಂಟ್‌ಮೆಂಟ್ ಬುಕ್ ಮಾಡಲೇ? ತುರ್ತು ಸಂದರ್ಭದಲ್ಲಿ 112ಕ್ಕೆ ಕರೆ ಮಾಡಿ.",
    },
    "medicine_question": {
        Language.ENGLISH: "I can't advise on medicines or doses. Please follow what your doctor told you: "
        "reminders the hospital entered for you are under My Care. For a question about them, ask your "
        "doctor or the hospital. In an emergency, call 112.",
        Language.HINDI: "मैं दवा या खुराक के बारे में सलाह नहीं दे सकती। कृपया वही करें जो आपके डॉक्टर ने बताया है: "
        "अस्पताल ने आपके लिए जो रिमाइंडर दर्ज किए हैं, वे मेरी देखभाल में हैं। उनके बारे में सवाल हो तो अपने डॉक्टर "
        "या अस्पताल से पूछें। आपातकाल में 112 पर कॉल करें।",
        Language.KANNADA: "ನಾನು ಔಷಧಿ ಅಥವಾ ಡೋಸ್ ಬಗ್ಗೆ ಸಲಹೆ ನೀಡಲು ಸಾಧ್ಯವಿಲ್ಲ. ದಯವಿಟ್ಟು ನಿಮ್ಮ ವೈದ್ಯರು ಹೇಳಿದಂತೆ ಮಾಡಿ: "
        "ಆಸ್ಪತ್ರೆ ನಿಮಗಾಗಿ ನಮೂದಿಸಿದ ಜ್ಞಾಪನೆಗಳು ನನ್ನ ಆರೈಕೆಯಲ್ಲಿ ಇವೆ. ಅವುಗಳ ಬಗ್ಗೆ ಪ್ರಶ್ನೆ ಇದ್ದರೆ ನಿಮ್ಮ ವೈದ್ಯರನ್ನು "
        "ಅಥವಾ ಆಸ್ಪತ್ರೆಯನ್ನು ಕೇಳಿ. ತುರ್ತು ಸಂದರ್ಭದಲ್ಲಿ 112ಕ್ಕೆ ಕರೆ ಮಾಡಿ.",
    },
    "nothing_changed": {
        Language.ENGLISH: "Nothing has been booked, moved or cancelled yet. Tell me what you would like, "
        "and I will ask you to confirm before I change anything.",
        Language.HINDI: "अभी तक कुछ भी बुक, बदला या रद्द नहीं किया गया है। बताइए आप क्या चाहते हैं, कुछ भी बदलने से "
        "पहले मैं आपसे पुष्टि लूँगी।",
        Language.KANNADA: "ಇನ್ನೂ ಏನನ್ನೂ ಬುಕ್ ಮಾಡಿಲ್ಲ, ಬದಲಾಯಿಸಿಲ್ಲ ಅಥವಾ ರದ್ದು ಮಾಡಿಲ್ಲ. ನಿಮಗೆ ಏನು ಬೇಕು ಎಂದು ತಿಳಿಸಿ, ಏನನ್ನಾದರೂ "
        "ಬದಲಾಯಿಸುವ ಮೊದಲು ನಿಮ್ಮಿಂದ ಖಚಿತಪಡಿಸಿಕೊಳ್ಳುತ್ತೇನೆ.",
    },
    "try_again": {
        Language.ENGLISH: "I could not reach the appointment system. Please say yes to try again.",
        Language.HINDI: "मैं अपॉइंटमेंट सिस्टम से संपर्क नहीं कर पाई। फिर कोशिश करने के लिए हाँ कहें।",
        Language.KANNADA: "ಅಪಾಯಿಂಟ್‌ಮೆಂಟ್ ವ್ಯವಸ್ಥೆಯನ್ನು ಸಂಪರ್ಕಿಸಲಾಗಲಿಲ್ಲ. ಮತ್ತೆ ಪ್ರಯತ್ನಿಸಲು ಹೌದು ಎನ್ನಿ.",
    },
}  # fmt: skip


def say(key: str, language: Language, **values: str) -> str:
    return _TEXTS[key][language].format(**values)


_WEEKDAYS = {
    Language.ENGLISH: ("Monday", "Tuesday", "Wednesday", "Thursday", "Friday", "Saturday", "Sunday"),
    Language.HINDI: ("सोमवार", "मंगलवार", "बुधवार", "गुरुवार", "शुक्रवार", "शनिवार", "रविवार"),
    Language.KANNADA: ("ಸೋಮವಾರ", "ಮಂಗಳವಾರ", "ಬುಧವಾರ", "ಗುರುವಾರ", "ಶುಕ್ರವಾರ", "ಶನಿವಾರ", "ಭಾನುವಾರ"),
}
_MONTHS = {
    Language.ENGLISH: ("January", "February", "March", "April", "May", "June", "July", "August", "September",
                       "October", "November", "December"),
    Language.HINDI: ("जनवरी", "फ़रवरी", "मार्च", "अप्रैल", "मई", "जून", "जुलाई", "अगस्त", "सितंबर", "अक्टूबर", "नवंबर",
                     "दिसंबर"),
    Language.KANNADA: ("ಜನವರಿ", "ಫೆಬ್ರವರಿ", "ಮಾರ್ಚ್", "ಏಪ್ರಿಲ್", "ಮೇ", "ಜೂನ್", "ಜುಲೈ", "ಆಗಸ್ಟ್", "ಸೆಪ್ಟೆಂಬರ್",
                       "ಅಕ್ಟೋಬರ್", "ನವೆಂಬರ್", "ಡಿಸೆಂಬರ್"),
}  # fmt: skip


def format_time(local: datetime, language: Language) -> str:
    weekday, month = _WEEKDAYS[language][local.weekday()], _MONTHS[language][local.month - 1]
    return f"{weekday} {local.day} {month} {local.year}, {local:%H:%M}"
