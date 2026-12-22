import pytest

from app.language import _TEXTS, Answer, Intent, Language, classify_answer, detect_intent


@pytest.mark.parametrize(
    "text", ["yes", "Yes!", "ok, go ahead", "yes please book it", "हाँ", "जी हां", "ಹೌದು", "sari"]
)
def test_yes(text: str) -> None:
    assert classify_answer(text, Intent.BOOK) is Answer.YES


@pytest.mark.parametrize("text", ["no", "No thanks", "don't", "नहीं", "ಬೇಡ", "wait"])
def test_no(text: str) -> None:
    assert classify_answer(text, Intent.BOOK) is Answer.NO


@pytest.mark.parametrize(
    "text",
    [
        "yes but at 11",
        "yes no",
        "yes cancel it",
        "",
        "?",
        "is it free",
        "please",
        "yesterday",
        "yes for my son",
    ],
)
def test_neither(text: str) -> None:
    assert classify_answer(text, Intent.BOOK) is Answer.OTHER


def test_naming_the_action_confirms_only_that_action() -> None:
    assert classify_answer("yes, cancel it", Intent.CANCEL) is Answer.YES
    assert classify_answer("yes, book it", Intent.CANCEL) is Answer.OTHER


@pytest.mark.parametrize(
    ("text", "intent"),
    [
        ("I'd like to BOOK a visit", Intent.BOOK),
        ("cancel my appointment", Intent.CANCEL),
        ("please reschedule my appointment", Intent.RESCHEDULE),
        ("मेरा अपॉइंटमेंट रद्द करें", Intent.CANCEL),
        ("ಅಪಾಯಿಂಟ್‌ಮೆಂಟ್ ಬೇಕು", Intent.BOOK),
        ("he can’t breathe", Intent.EMERGENCY),
        ("facebook", None),
        ("hello", None),
    ],
)
def test_intent(text: str, intent: Intent | None) -> None:
    assert detect_intent(text) is intent


def test_every_text_exists_in_every_language() -> None:
    assert all(set(texts) == set(Language) for texts in _TEXTS.values())
