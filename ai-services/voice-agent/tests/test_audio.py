from app.audio import Activity, Utterance, VoiceActivity, frames, from_wav, to_wav, tone
from tests.conftest import silent_frames, speech_frames


def feed(vad: VoiceActivity, chunks: list[bytes]) -> list[object]:
    return [e for e in (vad.push(c) for c in chunks) if e is not None]


def test_finds_an_utterance_between_silences() -> None:
    vad = VoiceActivity()
    events = feed(vad, silent_frames(1) + speech_frames(1) + silent_frames(1))
    assert events[0] is Activity.SPEECH_STARTED
    assert isinstance(events[1], Utterance)
    assert 0.9 < len(events[1].pcm) / 32_000 < 1.1  # without the trailing silence
    assert not vad.speaking


def test_ignores_a_click() -> None:
    vad = VoiceActivity()
    assert feed(vad, silent_frames(0.5) + speech_frames(0.1) + silent_frames(1)) == []


def test_a_short_sound_starts_speech_but_is_not_an_utterance() -> None:
    vad = VoiceActivity()
    events = feed(vad, silent_frames(0.5) + speech_frames(0.25) + silent_frames(1))
    assert events == [Activity.SPEECH_STARTED]


def test_cuts_very_long_speech() -> None:
    vad = VoiceActivity(max_ms=2000)
    events = feed(vad, speech_frames(5))
    assert sum(isinstance(e, Utterance) for e in events) == 2


def test_wav_round_trip_and_resampling() -> None:
    pcm = tone(0.5)
    assert from_wav(to_wav(pcm)) == pcm
    import io
    import wave

    out = io.BytesIO()
    with wave.open(out, "wb") as file:
        file.setnchannels(2)
        file.setsampwidth(2)
        file.setframerate(22050)
        file.writeframes(bytes(22050 * 4))
    assert len(from_wav(out.getvalue())) == 16_000 * 2


def test_frames_are_padded() -> None:
    chunks = frames(bytes(1000))
    assert len(chunks) == 2
    assert all(len(c) == 640 for c in chunks)
