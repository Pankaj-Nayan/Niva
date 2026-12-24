from app.texts import KEYS, all_phrases, key_text


def test_every_phrase_in_every_language() -> None:
    for phrase, texts in all_phrases().items():
        assert set(texts) == {"en", "hi", "kn"}, phrase
        assert all(text.strip() for text in texts.values())


def test_buttons() -> None:
    assert {"yes", "no", "staff", "repeat"} == KEYS
    assert key_text("no", "kn") == "ಇಲ್ಲ"
