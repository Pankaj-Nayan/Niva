import pytest

from app.urgency import Urgency, assess, higher


@pytest.mark.parametrize(
    ("text", "sign"),
    [
        ("I have severe chest pain", "chest pain"),
        ("he can’t breathe", "breathing"),
        ("my mother collapsed and is unconscious", "unconscious"),
        ("I want to kill myself", "self-harm"),
        ("my son swallowed rat poison", "poisoning or overdose"),
        ("please send an AMBULANCE", "emergency"),
        ("mujhe seene mein dard hai", "chest pain"),
        ("papa behosh ho gaye", "unconscious"),
        ("मुझे सीने में दर्द है", "chest pain"),
        ("उसे सांस लेने में तकलीफ़ है", "breathing"),
        ("बच्चे को मिर्गी का दौरा", "seizure"),
        ("ನನಗೆ ಎದೆ ನೋವು ಇದೆ", "chest pain"),
        ("ಅವರು ಪ್ರಜ್ಞೆ ತಪ್ಪಿದ್ದಾರೆ", "unconscious"),
        ("ಅವನು ವಿಷ", "poisoning or overdose"),
    ],
)
def test_red_flags_are_high(text: str, sign: str) -> None:
    found = assess(text)
    assert found.urgency is Urgency.HIGH
    assert sign in found.signs


@pytest.mark.parametrize(
    ("text", "urgency"),
    [
        # The strongest symptom, plus intensity, plus a vulnerable patient.
        ("I have a fever", Urgency.NONE),
        ("appointment for back pain please", Urgency.NONE),
        ("I have very high fever", Urgency.MEDIUM),
        ("severe pain in my stomach since yesterday", Urgency.MEDIUM),
        ("my baby has a fever", Urgency.MEDIUM),
        ("my newborn baby has very high fever", Urgency.HIGH),
        ("I think I have a fracture", Urgency.MEDIUM),
        ("my pregnant wife is bleeding", Urgency.HIGH),
        ("mujhe bahut tez bukhar hai", Urgency.MEDIUM),
        ("मुझे बहुत तेज़ बुखार है", Urgency.MEDIUM),
        ("गर्भवती हूँ और खून बह रहा है", Urgency.HIGH),
        ("ನನಗೆ ತುಂಬಾ ಜ್ವರ ಇದೆ", Urgency.MEDIUM),
        ("ಗರ್ಭಿಣಿ, ತುಂಬಾ ನೋವು", Urgency.HIGH),
    ],
)
def test_symptoms_are_scored(text: str, urgency: Urgency) -> None:
    assert assess(text).urgency is urgency


@pytest.mark.parametrize(
    "text",
    [
        "I need a blood test",
        "where can I donate blood",
        "which time fits you best? 10 fits me",
        "high blood pressure check-up",
        "ಈ ವಿಷಯದ ಬಗ್ಗೆ ಮಾಹಿತಿ ಬೇಕು",  # "information about this topic"
        "book Dr. Rao on Monday",
        "मेरा अपॉइंटमेंट रद्द करें",
    ],
)
def test_ordinary_requests_are_not_urgent(text: str) -> None:
    assert assess(text).urgency is Urgency.NONE


def test_signs_never_carry_the_callers_words() -> None:
    found = assess("Ravi Kumar 9123456789 has chest pain and is very dizzy")
    assert found.signs == ["chest pain"]
    assert all("Ravi" not in sign for sign in assess("Ravi has very high fever").signs)


def test_higher_never_lowers() -> None:
    assert higher(Urgency.HIGH, Urgency.NONE) is Urgency.HIGH
    assert higher(Urgency.NONE, Urgency.MEDIUM) is Urgency.MEDIUM
    assert higher(Urgency.MEDIUM, Urgency.MEDIUM) is Urgency.MEDIUM
