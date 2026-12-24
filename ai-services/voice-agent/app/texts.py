"""What the voice says on its own, outside the conversation with the assistant. Nothing medical."""

from typing import Literal

from app.speech import Language

Phrase = Literal[
    "greeting",
    "holding",
    "still_holding",
    "not_understood",
    "still_there",
    "goodbye_silence",
    "goodbye_time",
    "time_warning",
    "unavailable",
    "ended",
    "handoff",
]

_TEXTS: dict[Phrase, dict[Language, str]] = {
    "greeting": {
        "en": "Hello, this is the hospital's assistant. How can I help you?",
        "hi": "नमस्ते, मैं अस्पताल की सहायक हूँ। मैं आपकी क्या मदद कर सकती हूँ?",
        "kn": "ನಮಸ್ಕಾರ, ನಾನು ಆಸ್ಪತ್ರೆಯ ಸಹಾಯಕಿ. ನಾನು ನಿಮಗೆ ಹೇಗೆ ಸಹಾಯ ಮಾಡಲಿ?",
    },
    "holding": {
        "en": "One moment, please.",
        "hi": "एक पल रुकिए।",
        "kn": "ಒಂದು ಕ್ಷಣ ತಾಳಿ.",
    },
    "still_holding": {
        "en": "I'm still checking. Thank you for waiting.",
        "hi": "मैं अभी देख रही हूँ। इंतज़ार के लिए धन्यवाद।",
        "kn": "ನಾನು ಇನ್ನೂ ಪರಿಶೀಲಿಸುತ್ತಿದ್ದೇನೆ. ಕಾಯುತ್ತಿರುವುದಕ್ಕೆ ಧನ್ಯವಾದಗಳು.",
    },
    "not_understood": {
        "en": "Sorry, I didn't catch that. Please say it again, or type it.",
        "hi": "माफ़ कीजिए, मैं समझ नहीं पाई। कृपया फिर से कहिए, या लिखिए।",
        "kn": "ಕ್ಷಮಿಸಿ, ನನಗೆ ಅರ್ಥವಾಗಲಿಲ್ಲ. ದಯವಿಟ್ಟು ಮತ್ತೆ ಹೇಳಿ, ಅಥವಾ ಬರೆಯಿರಿ.",
    },
    "still_there": {
        "en": "Are you still there?",
        "hi": "क्या आप अभी भी लाइन पर हैं?",
        "kn": "ನೀವು ಇನ್ನೂ ಲೈನ್‌ನಲ್ಲಿ ಇದ್ದೀರಾ?",
    },
    "goodbye_silence": {
        "en": "I can't hear you, so I'll end the call. You can call again or write to us anytime.",
        "hi": (
            "मुझे आपकी आवाज़ नहीं आ रही, इसलिए मैं कॉल समाप्त कर रही हूँ। आप कभी भी फिर से कॉल कर सकते हैं या लिख सकते हैं।"
        ),
        "kn": "ನಿಮ್ಮ ಧ್ವನಿ ಕೇಳುತ್ತಿಲ್ಲ, ಆದ್ದರಿಂದ ಕರೆ ಮುಗಿಸುತ್ತಿದ್ದೇನೆ. ನೀವು ಯಾವಾಗ ಬೇಕಾದರೂ ಮತ್ತೆ ಕರೆ ಮಾಡಬಹುದು ಅಥವಾ ಬರೆಯಬಹುದು.",
    },
    "time_warning": {
        "en": "This call will end in one minute.",
        "hi": "यह कॉल एक मिनट में समाप्त हो जाएगी।",
        "kn": "ಈ ಕರೆ ಒಂದು ನಿಮಿಷದಲ್ಲಿ ಮುಗಿಯುತ್ತದೆ.",
    },
    "goodbye_time": {
        "en": "The time for this call is up. You can continue in the chat. Goodbye.",
        "hi": "इस कॉल का समय पूरा हो गया। आप चैट में बात जारी रख सकते हैं। नमस्ते।",
        "kn": "ಈ ಕರೆಯ ಸಮಯ ಮುಗಿದಿದೆ. ನೀವು ಚಾಟ್‌ನಲ್ಲಿ ಮುಂದುವರಿಸಬಹುದು. ನಮಸ್ಕಾರ.",
    },
    "unavailable": {
        "en": "Sorry, I can't answer right now. Please try again in a moment, or write in the chat.",
        "hi": "माफ़ कीजिए, मैं अभी जवाब नहीं दे पा रही। कृपया थोड़ी देर बाद फिर कोशिश करें, या चैट में लिखें।",
        "kn": "ಕ್ಷಮಿಸಿ, ಈಗ ಉತ್ತರಿಸಲು ಆಗುತ್ತಿಲ್ಲ. ದಯವಿಟ್ಟು ಸ್ವಲ್ಪ ಸಮಯದ ನಂತರ ಪ್ರಯತ್ನಿಸಿ, ಅಥವಾ ಚಾಟ್‌ನಲ್ಲಿ ಬರೆಯಿರಿ.",
    },
    "ended": {
        "en": "This conversation has ended. Goodbye.",
        "hi": "यह बातचीत समाप्त हो गई है। नमस्ते।",
        "kn": "ಈ ಸಂಭಾಷಣೆ ಮುಗಿದಿದೆ. ನಮಸ್ಕಾರ.",
    },
    "handoff": {
        "en": "A member of our staff will call you back. Goodbye.",
        "hi": "हमारे स्टाफ़ का कोई सदस्य आपको वापस कॉल करेगा। नमस्ते।",
        "kn": "ನಮ್ಮ ಸಿಬ್ಬಂದಿಯವರು ನಿಮಗೆ ಮರಳಿ ಕರೆ ಮಾಡುತ್ತಾರೆ. ನಮಸ್ಕಾರ.",
    },
}

# What a button on the screen says, in the caller's words.
_KEYS: dict[str, dict[Language, str]] = {
    "yes": {"en": "Yes", "hi": "हाँ", "kn": "ಹೌದು"},
    "no": {"en": "No", "hi": "नहीं", "kn": "ಇಲ್ಲ"},
    "staff": {
        "en": "I want to talk to a person.",
        "hi": "मुझे किसी व्यक्ति से बात करनी है।",
        "kn": "ನಾನು ಒಬ್ಬ ವ್ಯಕ್ತಿಯೊಂದಿಗೆ ಮಾತನಾಡಬೇಕು.",
    },
}

KEYS = frozenset({*_KEYS, "repeat"})


def say(phrase: Phrase, language: Language) -> str:
    return _TEXTS[phrase][language]


def key_text(key: str, language: Language) -> str:
    return _KEYS[key][language]


def all_phrases() -> dict[Phrase, dict[Language, str]]:
    return _TEXTS
