"""Speech to text and back, behind one interface. The mock needs no key and understands no audio."""

import base64
import json
import logging
import wave
from typing import Literal, Protocol

import httpx

from app.audio import from_wav, to_wav, tone

log = logging.getLogger(__name__)

Language = Literal["en", "hi", "kn"]

_LOCALES: dict[str, str] = {"en": "en-IN", "hi": "hi-IN", "kn": "kn-IN"}


class SpeechUnavailable(Exception):
    """The provider failed. Its message never holds what was said."""


class Speech(Protocol):
    live: bool

    async def transcribe(self, pcm: bytes, language: Language) -> str:
        """Text of the caller's utterance, or an empty text if nothing was understood."""
        ...

    async def synthesize(self, text: str, language: Language) -> bytes:
        """The text spoken, as PCM at 16 kHz."""
        ...


class MockSpeech:
    """Development: understands nothing (the caller types instead) and answers with a soft tone whose length
    follows the text, so that playing, interrupting and timing work as in a real call."""

    live = False

    async def transcribe(self, pcm: bytes, language: Language) -> str:
        return ""

    async def synthesize(self, text: str, language: Language) -> bytes:
        return tone(min(6.0, 0.3 + 0.03 * len(text)))


class SarvamSpeech:
    """Sarvam AI's REST API: saaras for speech to text, bulbul for text to speech. Audio and text go to Sarvam
    (India) and are not logged here.

    https://docs.sarvam.ai/api-reference-docs/speech-to-text/transcribe and .../text-to-speech/convert
    """

    live = True

    MAX_TEXT = 2500

    def __init__(
        self,
        http: httpx.AsyncClient,
        api_key: str,
        *,
        stt_model: str = "saaras:v4",
        tts_model: str = "bulbul:v3",
        speaker: str = "priya",
    ) -> None:
        self._http = http
        self._headers = {"api-subscription-key": api_key}
        self._stt_model = stt_model
        self._tts_model = tts_model
        self._speaker = speaker

    async def transcribe(self, pcm: bytes, language: Language) -> str:
        files = {"file": ("speech.wav", to_wav(pcm), "audio/wav")}
        data = {"model": self._stt_model, "mode": "transcribe", "language_code": _LOCALES[language]}
        body = await self._post("/speech-to-text", files=files, data=data)
        transcript = body.get("transcript")
        return transcript.strip() if isinstance(transcript, str) else ""

    async def synthesize(self, text: str, language: Language) -> bytes:
        payload = {
            "text": text[: self.MAX_TEXT],
            "language_code": _LOCALES[language],
            "model": self._tts_model,
            "speaker": self._speaker,
            "speech_sample_rate": 16000,
            "output_audio_codec": "wav",
        }
        body = await self._post("/text-to-speech", json=payload)
        audios = body.get("audios")
        if not isinstance(audios, list) or not audios:
            raise SpeechUnavailable("Sarvam returned no audio")
        first = audios[0]
        encoded = first.get("audio") if isinstance(first, dict) else first  # the docs show both shapes
        if not isinstance(encoded, str):
            raise SpeechUnavailable("Sarvam returned no audio")
        try:
            return from_wav(base64.b64decode(encoded))
        except (ValueError, EOFError, wave.Error) as e:
            raise SpeechUnavailable("Sarvam returned audio that can't be read") from e

    async def _post(self, path: str, **kwargs: object) -> dict[str, object]:
        try:
            response = await self._http.post(path, headers=self._headers, **kwargs)  # type: ignore[arg-type]
        except httpx.HTTPError as e:
            log.warning("Sarvam could not be reached: %s", type(e).__name__)
            raise SpeechUnavailable("Sarvam could not be reached") from None
        if response.status_code != 200:
            log.warning("Sarvam refused %s: HTTP %s %s", path, response.status_code, _error_code(response))
            raise SpeechUnavailable(f"Sarvam refused the request (HTTP {response.status_code})")
        try:
            body = response.json()
        except json.JSONDecodeError:
            raise SpeechUnavailable("Sarvam answered something else than JSON") from None
        if not isinstance(body, dict):
            raise SpeechUnavailable("Sarvam answered something else than JSON")
        return body


def _error_code(response: httpx.Response) -> str:
    """Only the code, never the message: it may repeat the request."""
    try:
        error = response.json().get("error", {})
        code = error.get("code") if isinstance(error, dict) else None
        return code if isinstance(code, str) and code.replace("_", "").isalnum() else ""
    except (json.JSONDecodeError, AttributeError):
        return ""
