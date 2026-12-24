"""Audio as Niva handles it: 16 kHz mono 16-bit PCM, in frames of 20 ms. Nothing here keeps audio."""

import io
import math
import struct
import wave
from array import array
from dataclasses import dataclass
from enum import Enum

SAMPLE_RATE = 16_000
FRAME_MS = 20
FRAME_SAMPLES = SAMPLE_RATE * FRAME_MS // 1000
FRAME_BYTES = FRAME_SAMPLES * 2


def rms(frame: bytes) -> float:
    samples = array("h", frame[: len(frame) - len(frame) % 2])
    if not samples:
        return 0.0
    return math.sqrt(sum(s * s for s in samples) / len(samples))


def frames(pcm: bytes) -> list[bytes]:
    """Splits PCM into 20 ms frames; the last one is padded with silence."""
    chunks = [pcm[i : i + FRAME_BYTES] for i in range(0, len(pcm), FRAME_BYTES)]
    if chunks and len(chunks[-1]) < FRAME_BYTES:
        chunks[-1] = chunks[-1] + bytes(FRAME_BYTES - len(chunks[-1]))
    return chunks


def to_wav(pcm: bytes) -> bytes:
    out = io.BytesIO()
    with wave.open(out, "wb") as file:
        file.setnchannels(1)
        file.setsampwidth(2)
        file.setframerate(SAMPLE_RATE)
        file.writeframes(pcm)
    return out.getvalue()


def from_wav(data: bytes) -> bytes:
    """PCM at 16 kHz mono from a 16-bit WAV, converted if it has another rate or channel count."""
    with wave.open(io.BytesIO(data), "rb") as file:
        if file.getsampwidth() != 2:
            raise ValueError("only 16-bit audio is supported")
        channels, rate = file.getnchannels(), file.getframerate()
        samples = array("h", file.readframes(file.getnframes()))
    if channels > 1:
        samples = array(
            "h", (int(sum(samples[i : i + channels]) / channels) for i in range(0, len(samples), channels))
        )
    if rate != SAMPLE_RATE:
        samples = _resample(samples, rate)
    return samples.tobytes()


def _resample(samples: array, rate: int) -> array:  # type: ignore[type-arg]
    """Linear interpolation: good enough for speech."""
    count = int(len(samples) * SAMPLE_RATE / rate)
    out = array("h", bytes(count * 2))
    step = rate / SAMPLE_RATE
    for i in range(count):
        position = i * step
        left = int(position)
        right = min(left + 1, len(samples) - 1)
        fraction = position - left
        out[i] = int(samples[left] * (1 - fraction) + samples[right] * fraction)
    return out


def tone(seconds: float, frequency: float = 440.0, volume: float = 0.15) -> bytes:
    """A soft tone with fade in and out, for the simulated voice."""
    count = int(SAMPLE_RATE * seconds)
    fade = min(count // 4, SAMPLE_RATE // 50)
    values = []
    for i in range(count):
        envelope = min(1.0, i / fade, (count - i) / fade) if fade else 1.0
        values.append(int(32767 * volume * envelope * math.sin(2 * math.pi * frequency * i / SAMPLE_RATE)))
    return struct.pack(f"<{count}h", *values)


class Activity(Enum):
    SPEECH_STARTED = "speech_started"


@dataclass
class Utterance:
    pcm: bytes


class VoiceActivity:
    """Finds where the caller speaks, by loudness above the room's noise.

    Speech starts after `start_ms` of loud frames, and an utterance ends after `end_ms` of quiet. The noise
    floor follows the quiet frames, so a noisy waiting room needs louder speech. Utterances are cut at
    `max_ms`, and those shorter than `min_ms` (a cough, a click) are dropped.
    """

    def __init__(
        self,
        *,
        start_ms: int = 200,
        end_ms: int = 700,
        min_ms: int = 300,
        max_ms: int = 20_000,
        threshold: float = 3.0,
        min_level: float = 300.0,
    ) -> None:
        self._start = start_ms // FRAME_MS
        self._end = end_ms // FRAME_MS
        self._min = min_ms // FRAME_MS
        self._max = max_ms // FRAME_MS
        self._threshold = threshold
        self._min_level = min_level
        self._noise = min_level / threshold
        self._loud = 0
        self._quiet = 0
        self._speaking = False
        self._buffer: list[bytes] = []
        self._pending: list[bytes] = []

    @property
    def speaking(self) -> bool:
        return self._speaking

    def reset(self) -> None:
        self._loud = self._quiet = 0
        self._speaking = False
        self._buffer = []
        self._pending = []

    def push(self, frame: bytes) -> Activity | Utterance | None:
        level = rms(frame)
        loud = level > max(self._min_level, self._noise * self._threshold)
        if not loud and not self._speaking:
            self._noise = 0.95 * self._noise + 0.05 * level
        if not self._speaking:
            if loud:
                self._loud += 1
                self._pending.append(frame)
                if self._loud >= self._start:
                    self._speaking = True
                    self._quiet = 0
                    self._buffer = self._pending
                    self._pending = []
                    return Activity.SPEECH_STARTED
            else:
                self._loud = 0
                self._pending = []
            return None
        self._buffer.append(frame)
        self._quiet = 0 if loud else self._quiet + 1
        if self._quiet >= self._end or len(self._buffer) >= self._max:
            spoken = self._buffer[: len(self._buffer) - self._quiet] if self._quiet else self._buffer
            self.reset()
            if len(spoken) < self._min:
                return None
            return Utterance(b"".join(spoken))
        return None
