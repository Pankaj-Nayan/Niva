import base64
import json

import httpx
import pytest
import respx

from app.audio import to_wav, tone
from app.speech import MockSpeech, SarvamSpeech, SpeechUnavailable

SARVAM = "https://sarvam.test"


@pytest.fixture
async def sarvam() -> SarvamSpeech:
    return SarvamSpeech(httpx.AsyncClient(base_url=SARVAM), "secret-key")


@respx.mock
async def test_transcribes_with_the_language_of_the_conversation(sarvam: SarvamSpeech) -> None:
    route = respx.post(f"{SARVAM}/speech-to-text").respond(
        200, json={"transcript": " ನಮಸ್ಕಾರ ", "language_code": "kn-IN"}
    )
    assert await sarvam.transcribe(tone(0.5), "kn") == "ನಮಸ್ಕಾರ"
    request = route.calls.last.request
    assert request.headers["api-subscription-key"] == "secret-key"
    body = request.content
    assert b'name="language_code"\r\n\r\nkn-IN' in body
    assert b'name="model"\r\n\r\nsaaras:v4' in body
    assert b"RIFF" in body


@respx.mock
async def test_synthesizes_and_reads_both_documented_shapes(sarvam: SarvamSpeech) -> None:
    wav = base64.b64encode(to_wav(tone(0.25))).decode()
    route = respx.post(f"{SARVAM}/text-to-speech")
    route.side_effect = [
        httpx.Response(200, json={"audios": [wav]}),
        httpx.Response(200, json={"audios": [{"audio": wav}]}),
    ]
    assert len(await sarvam.synthesize("नमस्ते", "hi")) == 8000
    assert len(await sarvam.synthesize("नमस्ते", "hi")) == 8000
    sent = json.loads(route.calls.last.request.content)
    assert sent["language_code"] == "hi-IN"
    assert sent["speech_sample_rate"] == 16000
    assert sent["model"] == "bulbul:v3"


@respx.mock
@pytest.mark.parametrize("status", [400, 403, 429, 500])
async def test_failures_do_not_repeat_the_request(
    sarvam: SarvamSpeech, status: int, caplog: pytest.LogCaptureFixture
) -> None:
    body = {"error": {"message": "text was: my phone is 98450", "code": "invalid_request_error"}}
    respx.post(f"{SARVAM}/text-to-speech").respond(status, json=body)
    with pytest.raises(SpeechUnavailable) as raised:
        await sarvam.synthesize("my phone is 98450", "en")
    assert "98450" not in str(raised.value)
    assert "98450" not in caplog.text
    assert "secret-key" not in caplog.text


@respx.mock
async def test_unreachable_or_broken_answers(sarvam: SarvamSpeech) -> None:
    respx.post(f"{SARVAM}/speech-to-text").mock(side_effect=httpx.ConnectTimeout("slow"))
    with pytest.raises(SpeechUnavailable):
        await sarvam.transcribe(tone(0.1), "en")
    respx.post(f"{SARVAM}/text-to-speech").respond(200, json={"audios": []})
    with pytest.raises(SpeechUnavailable):
        await sarvam.synthesize("Hi", "en")
    respx.post(f"{SARVAM}/text-to-speech").respond(200, json={"audios": ["bm90IGEgd2F2"]})
    with pytest.raises(SpeechUnavailable):
        await sarvam.synthesize("Hi", "en")


async def test_the_mock_hears_nothing_and_answers_with_a_tone() -> None:
    mock = MockSpeech()
    assert await mock.transcribe(tone(1), "en") == ""
    short, long = await mock.synthesize("Hi", "en"), await mock.synthesize("Hello " * 30, "en")
    assert 0 < len(short) < len(long)
    assert mock.live is False
