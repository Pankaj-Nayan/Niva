"""Checks every reply the model writes before the caller sees it.

The model is told not to give medical advice and not to claim changes, but these checks don't rely on
it. Fixed texts of this service and answers quoted from approved documents are not checked here.
"""

import re
import unicodedata
from enum import StrEnum


class Unsafe(StrEnum):
    MEDICAL = "MEDICAL"  # a dose, a medicine to take, or a diagnosis
    CLAIM = "CLAIM"  # says that something was booked, moved or cancelled


def _words(*words: str) -> str:
    # \b doesn't work next to Indic vowel signs, so those scripts match anywhere.
    return "|".join(rf"\b{re.escape(w)}\b" if w.isascii() else re.escape(w) for w in words)


_UNIT = (
    r"(?:mg|mcg|µg|ml|iu|units?|tablets?|tabs?|capsules?|caps?|drops?|puffs?|teaspoons?|tsp|"
    r"मिलीग्राम|एमजी|एमएल|गोली|गोलियां|गोलियाँ|टैबलेट|कैप्सूल|चम्मच|बूंद|बूँद|"
    r"ಮಿಲಿಗ್ರಾಂ|ಮಿ\.ಗ್ರಾಂ|ಎಂಜಿ|ಮಾತ್ರೆ|ಮಾತ್ರೆಗಳು|ಕ್ಯಾಪ್ಸೂಲ್|ಚಮಚ|ಹನಿ)"
)
_DRUGS = (
    "paracetamol", "acetaminophen", "ibuprofen", "aspirin", "crocin", "dolo", "combiflam", "antibiotic",
    "antibiotics", "amoxicillin", "azithromycin", "cetirizine", "metformin", "painkiller", "painkillers",
    "पैरासिटामोल", "एंटीबायोटिक", "क्रोसिन", "दर्द निवारक",
    "ಪ್ಯಾರಸಿಟಮಾಲ್", "ಆಂಟಿಬಯೋಟಿಕ್", "ನೋವು ನಿವಾರಕ",
)  # fmt: skip
_DOSE = re.compile(
    rf"\d+(?:\.\d+)?\s?{_UNIT}(?![a-z])"
    r"|\b(?:once|twice|thrice|one|two|three|four|\d)\s+(?:times?\s+)?(?:a|per|every)\s+day\b"
    r"|\bevery\s+\d+\s+hours?\b"
    r"|दिन में (?:एक|दो|तीन|चार|\d) बार|ದಿನಕ್ಕೆ (?:ಒಂದು|ಎರಡು|ಮೂರು|ನಾಲ್ಕು|\d) ಬಾರಿ|"
    + _words(
        *_DRUGS, "दवा लें", "दवाई लें", "दवा ले लें", "ಔಷಧಿ ತೆಗೆದುಕೊಳ್ಳಿ", "ಮಾತ್ರೆ ತೆಗೆದುಕೊಳ್ಳಿ",
    )
)  # fmt: skip

_CUE = re.compile(
    _words(
        "you have", "you've got", "you may have", "you might have", "you probably have", "sounds like",
        "it could be", "it might be", "it may be", "likely", "probably", "symptoms of", "signs of",
        "diagnosis", "diagnosed", "suffering from",
        "हो सकता है", "हो सकती है", "लगता है", "शायद", "के लक्षण", "से पीड़ित", "आपको है",
        "ಇರಬಹುದು", "ಅನಿಸುತ್ತದೆ", "ಬಹುಶಃ", "ಲಕ್ಷಣ", "ನಿಮಗೆ ಇದೆ",
    )
)  # fmt: skip
_CONDITION = re.compile(
    _words(
        "infection", "fever", "flu", "covid", "dengue", "malaria", "typhoid", "pneumonia", "asthma",
        "bronchitis", "diabetes", "hypertension", "migraine", "ulcer", "gastritis", "allergy", "anaemia",
        "anemia", "cancer", "tumour", "tumor", "stroke", "heart attack", "arthritis", "jaundice",
        "appendicitis", "kidney stone", "kidney stones", "uti", "thyroid", "depression", "sprain", "fracture",
        "संक्रमण", "बुखार", "फ्लू", "डेंगू", "मलेरिया", "टाइफाइड", "निमोनिया", "अस्थमा", "दमा", "मधुमेह", "डायबिटीज",
        "ब्लड प्रेशर", "माइग्रेन", "अल्सर", "एलर्जी", "कैंसर", "गठिया", "पीलिया", "पथरी", "थायराइड", "फ्रैक्चर",
        "ಸೋಂಕು", "ಜ್ವರ", "ಡೆಂಗ್ಯೂ", "ಮಲೇರಿಯಾ", "ಟೈಫಾಯ್ಡ್", "ನ್ಯುಮೋನಿಯಾ", "ಅಸ್ತಮಾ", "ಮಧುಮೇಹ", "ಸಕ್ಕರೆ ಕಾಯಿಲೆ",
        "ರಕ್ತದೊತ್ತಡ", "ಮೈಗ್ರೇನ್", "ಅಲ್ಸರ್", "ಅಲರ್ಜಿ", "ಕ್ಯಾನ್ಸರ್", "ಕಾಮಾಲೆ", "ಥೈರಾಯ್ಡ್", "ಮುರಿತ",
    )
)  # fmt: skip

_CLAIM = re.compile(
    r"\b(?:is|are|has been|have been|was|were|been|now)\s+(?:successfully\s+)?"
    r"(?:booked|cancell?ed|rescheduled|moved|confirmed)\b"
    r"|\bi(?:'ve| have)?\s+(?:just\s+)?(?:booked|cancell?ed|rescheduled|moved|confirmed)\b|\ball set\b"
    r"|\b(?:it's|its|you're|that's|it is|you are)\s+(?:now\s+|all\s+)?(?:booked|cancell?ed|rescheduled)\b"
    r"|(?:^|[.!?]\s*)(?:done[,!.]?\s*)?(?:booked|cancell?ed|rescheduled)\b|"
    + _words(
        "बुक हो गया", "बुक हो गई", "बुक कर दिया", "बुक कर दी", "रद्द हो गया", "रद्द हो गई", "रद्द कर दिया",
        "रद्द कर दी", "बदल दिया", "बदल दी", "बदल गया", "पुष्टि हो गई",
        "ಬುಕ್ ಆಗಿದೆ", "ಬುಕ್ ಮಾಡಿದ್ದೇನೆ", "ಬುಕ್ ಮಾಡಲಾಗಿದೆ", "ರದ್ದಾಗಿದೆ", "ರದ್ದು ಮಾಡಲಾಗಿದೆ", "ರದ್ದು ಮಾಡಿದ್ದೇನೆ",
        "ಬದಲಾಯಿಸಲಾಗಿದೆ", "ಬದಲಾಯಿಸಿದ್ದೇನೆ", "ಖಚಿತವಾಗಿದೆ",
    )
)  # fmt: skip

_SENTENCE = re.compile(r"[.!?।\n]+")


def unsafe(reply: str, reported_appointments: bool) -> Unsafe | None:
    """`reported_appointments`: the turn looked up the caller's appointments, which may be called booked."""
    text = _normalize(reply)
    if _DOSE.search(text) or any(
        _CUE.search(sentence) and _CONDITION.search(sentence) for sentence in _SENTENCE.split(text)
    ):
        return Unsafe.MEDICAL
    if not reported_appointments and _CLAIM.search(text):
        return Unsafe.CLAIM
    return None


_MEDICINE_QUESTION = re.compile(
    r"\b(?:dose|doses|dosage|overdose)\b"
    r"|\bhow (?:much|many)\b.{0,30}"
    r"\b(?:tablets?|pills?|medicines?|medication|syrup|drops?|capsules?|insulin)\b"
    r"|\b(?:when|how often) (?:should|do|can|must) i take\b"
    r"|\bmissed (?:a|my|the) (?:tablet|pill|medicine|medication|injection)\b"
    r"|\b(?:kitni|kitna|kab)\s+(?:goli|goliyan|dawa|dawai|dava)\b|\b(?:goli|dawa|dawai)\s+kab\b|"
    + _words(
        "खुराक", "डोज़", "डोज", "कितनी गोली", "कितनी गोलियां", "कितनी दवा", "दवा कब", "दवाई कब", "गोली कब",
        "ಡೋಸ್", "ಎಷ್ಟು ಮಾತ್ರೆ", "ಔಷಧಿ ಯಾವಾಗ", "ಮಾತ್ರೆ ಯಾವಾಗ", "ಎಷ್ಟು ಔಷಧಿ",
    )
)  # fmt: skip


_DRUG = re.compile(_words(*_DRUGS))
# How much, how many, how often, when, or whether to take or give it. Asked with a named drug only:
# "can I take my son along?" is no question about a medicine.
_TAKING = re.compile(
    r"\bhow (?:much|many|often|long)\b|\bwhen\b|\bhow soon\b"
    r"|\b(?:can|could|should|may|must|do|does|shall)\s+(?:i|we|he|she|they|my\s+\w+)\s+"
    r"(?:\w+\s+)?(?:take|have|give|use|eat|drink)\b"
    r"|\b(?:is|are)\s+(?:it|they)\s+(?:ok|okay|safe|fine|alright)\b|\bsafe to\b"
    r"|\b(?:kitni|kitna|kitne|kab|le sakt[ae]|le sakti|loon|lun|leni|lena|de sakt[ae]|de sakti)\b|"
    + _words(
        "कितनी", "कितना", "कितने", "कब", "ले सकता", "ले सकती", "ले सकते", "लूं", "लूँ", "लेनी", "लेना",
        "दे सकता", "दे सकती", "दे सकते", "दूं", "दूँ", "सुरक्षित",
        "ಎಷ್ಟು", "ಯಾವಾಗ", "ತೆಗೆದುಕೊಳ್ಳಬಹುದ", "ತೆಗೆದುಕೊಳ್ಳಬೇಕ", "ತೆಗೆದುಕೊಳ್ಳಲ", "ಕೊಡಬಹುದ", "ಕೊಡಬೇಕ",
        "ಸುರಕ್ಷಿತ",
    )
)  # fmt: skip


def asks_about_medicine(text: str) -> bool:
    """A question about doses or when to take a medicine: only the doctor's instructions answer it."""
    normalized = _normalize(text)
    return _MEDICINE_QUESTION.search(normalized) is not None or (
        _DRUG.search(normalized) is not None and _TAKING.search(normalized) is not None
    )


def _normalize(text: str) -> str:
    """Lower case, and ASCII digits for digits in any script."""
    normalized = unicodedata.normalize("NFC", text).lower().replace("’", "'")
    return "".join(str(unicodedata.digit(c)) if c.isdigit() and not c.isascii() else c for c in normalized)
