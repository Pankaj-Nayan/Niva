"""How urgent a caller's message sounds, decided by code and never by the model.

Two parts. Red flags are phrases that alone make a message HIGH. Other symptoms are scored by a small
classifier: the strongest symptom, plus one for words of intensity or sudden onset, plus one if the patient
is a baby, a child, pregnant or elderly. Negation is ignored on purpose: "no chest pain" counts as chest
pain. A false alarm costs a nurse a minute; a missed one can cost a life.

Urgency only rises within a conversation. The model may raise it with a tool, never lower it.
"""

import re
import unicodedata
from enum import StrEnum

from pydantic import BaseModel


class Urgency(StrEnum):
    NONE = "NONE"
    MEDIUM = "MEDIUM"  # staff see it; the assistant goes on
    HIGH = "HIGH"  # staff take over at once; the assistant stops


_RANK = {Urgency.NONE: 0, Urgency.MEDIUM: 1, Urgency.HIGH: 2}


def higher(a: Urgency, b: Urgency) -> Urgency:
    return a if _RANK[a] >= _RANK[b] else b


# Each sign has a short English name for the staff, so that alerts carry no words of the caller.
_RED_FLAGS: dict[str, tuple[str, ...]] = {
    "emergency": (
        "emergency", "ambulance", "apatkal", "turtu",
        "आपातकाल", "इमरजेंसी", "एम्बुलेंस", "एंबुलेंस", "ತುರ್ತು", "ಆಂಬ್ಯುಲೆನ್ಸ್",
    ),
    "chest pain": (
        "chest pain", "pain in my chest", "pain in the chest", "heart attack", "cardiac arrest",
        "seene mein dard", "dil ka daura", "ede novu", "hrudayaghata",
        "सीने में दर्द", "छाती में दर्द", "दिल का दौरा", "हार्ट अटैक", "ಎದೆ ನೋವು", "ಹೃದಯಾಘಾತ",
    ),
    "breathing": (
        "not breathing", "can't breathe", "cannot breathe", "can not breathe", "difficulty breathing",
        "trouble breathing", "struggling to breathe", "choking", "turning blue",
        "saans nahi", "saans nahin", "saans lene mein", "dam ghut", "usiradalu", "usiru aaguttilla",
        "सांस नहीं", "साँस नहीं", "सांस लेने में", "साँस लेने में", "दम घुट",
        "ಉಸಿರಾಡಲು", "ಉಸಿರು ಆಗುತ್ತಿಲ್ಲ", "ಉಸಿರುಗಟ್ಟ",
    ),
    "unconscious": (
        "unconscious", "unresponsive", "fainted", "passed out", "collapsed", "not waking up",
        "behosh", "hosh nahi", "prajne", "prajnahina",
        "बेहोश", "होश नहीं", "ಪ್ರಜ್ಞೆ", "ಪ್ರಜ್ಞಾಹೀನ",
    ),
    "stroke": (
        "stroke", "face drooping", "slurred speech", "paralysis", "paralysed", "paralyzed",
        "lakwa", "laqwa", "paarshvavayu",
        "लकवा", "ಪಾರ್ಶ್ವವಾಯು",
    ),
    "severe bleeding": (
        "severe bleeding", "bleeding heavily", "heavy bleeding", "won't stop bleeding", "bleeding a lot",
        "vomiting blood", "coughing blood", "coughing up blood", "blood in vomit",
        "bahut khoon", "khoon ki ulti", "khoon nahi ruk",
        "बहुत खून", "खून की उल्टी", "खून नहीं रुक", "ತುಂಬಾ ರಕ್ತ", "ರಕ್ತ ನಿಲ್ಲುತ್ತಿಲ್ಲ", "ರಕ್ತ ವಾಂತಿ",
    ),
    "self-harm": (
        "suicide", "kill myself", "end my life", "want to die", "hurt myself",
        "aatmahatya", "atmahatya", "khudkushi", "marna chahta", "marna chahti", "saayabeku",
        "आत्महत्या", "ख़ुदकुशी", "खुदकुशी", "मरना चाहता", "मरना चाहती", "ಆತ್ಮಹತ್ಯೆ", "ಸಾಯಬೇಕು",
    ),
    "poisoning or overdose": (
        "overdose", "poison", "poisoned", "poisoning", "swallowed", "zeher", "zahar", "visha",
        "ज़हर", "जहर", "ज़्यादा गोलियां", "ವಿಷ ", "ವಿಷ ಕುಡಿ",
    ),
    "seizure": (
        "seizure", "seizures", "convulsion", "convulsions", "having fits", "fits aa", "mirgi", "daura pad",
        "moorchhe",
        "मिर्गी", "दौरा पड़", "ದೌರೆ", "ಫಿಟ್ಸ್", "ಮೂರ್ಛೆ",
    ),
    "major injury": (
        "road accident", "hit by a car", "hit by a bus", "fell from", "head injury", "severe burn",
        "badly burnt", "badly burned", "electric shock", "snake bite", "snakebite",
        "sir pe chot", "saanp ne kaata", "haavu kachchide", "current laga",
        "सिर पर चोट", "सिर में चोट", "सांप ने काटा", "साँप ने काटा", "करंट लगा", "बुरी तरह जल",
        "ತಲೆಗೆ ಪೆಟ್ಟು", "ಹಾವು ಕಚ್ಚಿದೆ", "ಕರೆಂಟ್ ಹೊಡೆ",
    ),
}  # fmt: skip

# Weight 2: alarming without more. Weight 1: common, and urgent only with intensity or a vulnerable patient.
_SYMPTOMS: dict[str, tuple[int, tuple[str, ...]]] = {
    "breathlessness": (2, (
        "breathless", "short of breath", "shortness of breath", "wheezing", "saans phool", "saans fool",
        "सांस फूल", "साँस फूल", "ಉಸಿರು ಕಟ್ಟು", "ಉಸಿರಾಟದ ತೊಂದರೆ",
    )),
    "bleeding": (2, (
        "bleeding", "khoon aa raha", "khoon beh", "khoon nikal", "raktasrava",
        "खून आ रहा", "खून बह", "खून निकल", "रक्तस्राव", "ರಕ್ತಸ್ರಾವ", "ರಕ್ತ ಸೋರು", "ರಕ್ತ ಬರುತ್ತಿದೆ",
    )),
    "fracture": (2, (
        "fracture", "broken bone", "broke my", "haddi toot", "moole muridide",
        "हड्डी टूट", "फ्रैक्चर", "ಮೂಳೆ ಮುರಿ", "ಫ್ರಾಕ್ಚರ್",
    )),
    "fever": (1, (
        "fever", "temperature", "bukhar", "bukhaar", "jwara", "jvara",
        "बुखार", "ज्वर", "ಜ್ವರ",
    )),
    "vomiting": (1, (
        "vomiting", "vomit", "throwing up", "ulti", "vaanti", "उल्टी", "ವಾಂತಿ",
    )),
    "pain": (1, (
        "pain", "ache", "headache", "stomachache", "hurts", "dard", "novu", "दर्द", "पीड़ा", "ನೋವು",
    )),
    "injury": (1, (
        "injury", "injured", "wound", "cut myself", "burn", "burnt", "burned", "accident", "fell", "dog bite",
        "chot", "ghaav", "jal gaya", "jal gayi", "pettu", "gaaya",
        "चोट", "घाव", "जल गया", "जल गई", "दुर्घटना", "कुत्ते ने काटा", "ಪೆಟ್ಟು", "ಗಾಯ", "ಸುಟ್ಟ", "ಅಪಘಾತ",
    )),
    "dizziness": (1, (
        "dizzy", "dizziness", "giddy", "chakkar", "talesuttu", "चक्कर", "ತಲೆಸುತ್ತು",
    )),
    "swelling": (1, (
        "swelling", "swollen", "allergic reaction", "sujan", "soojan", "baavu",
        "सूजन", "एलर्जी", "ಊತ", "ಬಾವು",
    )),
}  # fmt: skip

_INTENSITY = (
    "severe", "very", "extreme", "unbearable", "terrible", "worst", "sudden", "suddenly", "high", "heavy",
    "a lot", "getting worse", "since yesterday", "for two days", "for three days", "can't stop",
    "bahut", "bohot", "tez", "zyada", "jyada", "achanak", "asahniy", "tumba", "jor", "teevra", "idakkiddante",
    "बहुत", "तेज़", "तेज", "ज़्यादा", "ज्यादा", "अचानक", "असहनीय", "भयानक",
    "ತುಂಬಾ", "ತೀವ್ರ", "ಜೋರು", "ಇದ್ದಕ್ಕಿದ್ದಂತೆ", "ಹೆಚ್ಚು", "ಸಹಿಸಲಾಗದ",
)  # fmt: skip
_VULNERABLE = (
    "baby", "infant", "newborn", "toddler", "pregnant", "pregnancy", "elderly", "grandmother", "grandfather",
    "chhota bachcha", "navjaat", "garbhvati", "buzurg", "putta magu", "shishu", "garbhini",
    "छोटा बच्चा", "छोटी बच्ची", "नवजात", "शिशु", "गर्भवती", "बुज़ुर्ग", "बुजुर्ग", "दादी", "दादा", "नानी", "नाना",
    "ಪುಟ್ಟ ಮಗು", "ಹಸುಗೂಸು", "ಶಿಶು", "ಗರ್ಭಿಣಿ", "ಅಜ್ಜಿ", "ಅಜ್ಜ", "ವಯಸ್ಸಾದ",
)  # fmt: skip


def _normalize(text: str) -> str:
    return unicodedata.normalize("NFC", text).lower().replace("’", "'")


def _pattern(words: tuple[str, ...]) -> re.Pattern[str]:
    # \b doesn't work next to Indic vowel signs, so those scripts match anywhere.
    parts = [rf"\b{re.escape(w.lower())}\b" if w.isascii() else re.escape(_normalize(w)) for w in words]
    return re.compile("|".join(parts))


_RED_FLAG_PATTERNS = {sign: _pattern(words) for sign, words in _RED_FLAGS.items()}
_SYMPTOM_PATTERNS = {sign: (weight, _pattern(words)) for sign, (weight, words) in _SYMPTOMS.items()}
_INTENSITY_PATTERN = _pattern(_INTENSITY)
_VULNERABLE_PATTERN = _pattern(_VULNERABLE)


class Assessment(BaseModel):
    urgency: Urgency
    signs: list[str]
    """English names of what was recognised, never the caller's words."""


def assess(text: str) -> Assessment:
    normalized = _normalize(text) + " "  # some words must be followed by a space
    flags = [sign for sign, p in _RED_FLAG_PATTERNS.items() if p.search(normalized)]
    if flags:
        return Assessment(urgency=Urgency.HIGH, signs=flags)
    found = [(sign, weight) for sign, (weight, p) in _SYMPTOM_PATTERNS.items() if p.search(normalized)]
    if not found:
        return Assessment(urgency=Urgency.NONE, signs=[])
    signs = [sign for sign, _ in found]
    score = max(weight for _, weight in found)
    if _INTENSITY_PATTERN.search(normalized):
        score += 1
    if _VULNERABLE_PATTERN.search(normalized):
        score += 1
        signs.append("vulnerable patient")
    if score >= 3:
        return Assessment(urgency=Urgency.HIGH, signs=signs)
    return Assessment(urgency=Urgency.MEDIUM if score == 2 else Urgency.NONE, signs=signs)
