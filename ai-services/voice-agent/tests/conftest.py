import asyncio
import json
import time
import uuid
from typing import Any

import jwt
from cryptography.hazmat.primitives.asymmetric import rsa

from app.audio import FRAME_SAMPLES, tone
from app.backend import Answer, BackendUnavailable, ConversationClosed
from app.speech import Language

BACKEND = "http://backend.test"
KEY = rsa.generate_private_key(public_exponent=65537, key_size=2048)


def jwks() -> dict[str, Any]:
    jwk = json.loads(jwt.algorithms.RSAAlgorithm.to_jwk(KEY.public_key()))
    return {"keys": [jwk | {"kid": "k1", "use": "sig", "alg": "RS256"}]}


def service_token(hospital: uuid.UUID, session: uuid.UUID, **overrides: object) -> str:
    now = int(time.time())
    claims = {
        "iss": "niva-backend",
        "aud": ["niva-voice"],
        "sub": "niva-backend",
        "iat": now,
        "exp": now + 180,
        "scope": "voice-call",
        "hospital_id": str(hospital),
        "session_id": str(session),
    } | overrides
    return jwt.encode(claims, KEY, algorithm="RS256", headers={"kid": "k1"})


def speech_frames(seconds: float) -> list[bytes]:
    pcm = tone(seconds, 300, 0.3)
    return [
        pcm[i : i + FRAME_SAMPLES * 2] for i in range(0, len(pcm) - FRAME_SAMPLES * 2 + 1, FRAME_SAMPLES * 2)
    ]


def silent_frames(seconds: float) -> list[bytes]:
    return [bytes(FRAME_SAMPLES * 2)] * int(seconds * 50)


class FakeIO:
    """Plays at a hundred times real speed and records what the caller would see and hear."""

    def __init__(self) -> None:
        self.events: list[dict[str, Any]] = []
        self.played: list[int] = []
        self.stopped = 0
        self.interrupted = 0
        self._playing = False

    async def play(self, pcm: bytes) -> None:
        self._playing = True
        try:
            await asyncio.sleep(len(pcm) / 32_000 / 100)
            self.played.append(len(pcm))
        except asyncio.CancelledError:
            self.interrupted += 1
            raise
        finally:
            self._playing = False

    def stop(self) -> None:
        self.stopped += 1

    async def send(self, event: dict[str, Any]) -> None:
        self.events.append(event)

    def of(self, kind: str) -> list[dict[str, Any]]:
        return [e for e in self.events if e["type"] == kind]


class FakeSpeech:
    """Hears what it was told to hear. Speech takes 1 ms per character, so long answers can be interrupted."""

    def __init__(self, heard: list[str] | None = None, live: bool = True, slow: float = 0.0) -> None:
        self.heard = list(heard or [])
        self.live = live
        self.slow = slow
        self.spoken: list[str] = []

    async def transcribe(self, pcm: bytes, language: Language) -> str:
        await asyncio.sleep(self.slow)
        return self.heard.pop(0) if self.heard else ""

    async def synthesize(self, text: str, language: Language) -> bytes:
        self.spoken.append(text)
        return bytes(int(len(text) * 32_000 * 0.1))  # 0.1 s per character, played 100x faster


class FakeChat:
    def __init__(self, *answers: Answer | Exception, delay: float = 0.0) -> None:
        self.answers = list(answers)
        self.sent: list[str] = []
        self.delay = delay

    async def send(self, message: str) -> Answer:
        self.sent.append(message)
        await asyncio.sleep(self.delay)
        answer = self.answers.pop(0) if self.answers else Answer("Okay.", False, "ACTIVE", False)
        if isinstance(answer, Exception):
            raise answer
        return answer


__all__ = ["BackendUnavailable", "ConversationClosed"]
