"""Everything that depends on the caller's language: fixed texts and keyword recognition.

Recognition of emergencies, requests for a person, and yes or no is deliberately not left to the
model: these decide whether something irreversible happens.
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
    Intent.EMERGENCY: (
        "emergency", "ambulance", "chest pain", "heart attack", "stroke", "unconscious", "not breathing",
        "can't breathe", "cannot breathe", "difficulty breathing", "severe bleeding", "bleeding heavily",
        "suicide", "kill myself", "overdose", "poison", "poisoned", "seizure",
        "आपातकाल", "इमरजेंसी", "एम्बुलेंस", "एंबुलेंस", "सीने में दर्द", "दिल का दौरा", "बेहोश",
        "सांस नहीं", "साँस नहीं", "आत्महत्या", "ज़हर", "जहर",
        "ತುರ್ತು", "ಆಂಬ್ಯುಲೆನ್ಸ್", "ಎದೆ ನೋವು", "ಹೃದಯಾಘಾತ", "ಪ್ರಜ್ಞೆ", "ಉಸಿರಾಡಲು", "ಆತ್ಮಹತ್ಯೆ", "ವಿಷ ",
    ),
    Intent.HUMAN: (
        "human", "real person", "speak to someone", "talk to someone", "speak to a person",
        "talk to a person", "speak to staff", "talk to staff", "receptionist", "operator",
        "किसी व्यक्ति से", "इंसान से", "स्टाफ से", "किसी से बात",
        "ವ್ಯಕ್ತಿಯೊಂದಿಗೆ", "ಸಿಬ್ಬಂದಿ", "ಯಾರೊಂದಿಗಾದರೂ",
    ),
    Intent.RESCHEDULE: (
        "reschedule", "change my appointment", "move my appointment", "postpone", "another time",
        "समय बदल", "अपॉइंटमेंट बदल", "ಸಮಯ ಬದಲ", "ಮುಂದೂಡ",
    ),
    Intent.CANCEL: ("cancel", "cancellation", "रद्द", "कैंसिल", "ರದ್ದು", "ಕ್ಯಾನ್ಸಲ್"),
    Intent.BOOK: (
        "book", "booking", "appointment", "see a doctor", "consult", "consultation",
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
    "करें", "करो", "कर", "दो", "दीजिए", "ಮಾಡಿ", "ದಯವಿಟ್ಟು", "ಧನ್ಯವಾದ", "ಧನ್ಯವಾದಗಳು",
}  # fmt: skip
_ACTION_WORDS = {
    Intent.BOOK: {"book", "बुक", "ಬುಕ್"},
    Intent.CANCEL: {"cancel", "रद्द", "कैंसिल", "ರದ್ದು"},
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
    "emergency": {
        Language.ENGLISH: "This may be an emergency. Please call 112 or go to the nearest emergency "
        "department right now. I am also alerting our staff.",
        Language.HINDI: "यह आपातकालीन स्थिति हो सकती है। कृपया तुरंत 112 पर कॉल करें या नज़दीकी "
        "आपातकालीन विभाग जाएँ। मैं हमारे स्टाफ को भी सूचित कर रही हूँ।",
        Language.KANNADA: "ಇದು ತುರ್ತು ಪರಿಸ್ಥಿತಿ ಇರಬಹುದು. ದಯವಿಟ್ಟು ತಕ್ಷಣ 112ಕ್ಕೆ ಕರೆ ಮಾಡಿ ಅಥವಾ ಹತ್ತಿರದ "
        "ತುರ್ತು ವಿಭಾಗಕ್ಕೆ ಹೋಗಿ. ನಮ್ಮ ಸಿಬ್ಬಂದಿಗೂ ತಿಳಿಸುತ್ತಿದ್ದೇನೆ.",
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
    "try_again": {
        Language.ENGLISH: "I could not reach the appointment system. Please say yes to try again.",
        Language.HINDI: "मैं अपॉइंटमेंट सिस्टम से संपर्क नहीं कर पाई। फिर कोशिश करने के लिए हाँ कहें।",
        Language.KANNADA: "ಅಪಾಯಿಂಟ್‌ಮೆಂಟ್ ವ್ಯವಸ್ಥೆಯನ್ನು ಸಂಪರ್ಕಿಸಲಾಗಲಿಲ್ಲ. ಮತ್ತೆ ಪ್ರಯತ್ನಿಸಲು ಹೌದು ಎನ್ನಿ.",
    },
}  # fmt: skip


def say(key: str, language: Language, **values: str) -> str:
    return _TEXTS[key][language].format(**values)


def format_time(local: datetime, language: Language) -> str:
    if language is Language.ENGLISH:
        return f"{local:%A} {local.day} {local:%B %Y}, {local:%H:%M}"
    return f"{local:%d-%m-%Y, %H:%M}"
