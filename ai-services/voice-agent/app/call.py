"""One call: listens, lets the assistant answer through the backend, and speaks the answer.

The caller can interrupt the voice (barge-in), type or tap instead of speaking, and is never left in
silence: a holding line plays while the assistant works. Every wait has a limit. No audio is kept: an
utterance lives in memory until it is transcribed, and only the text reaches the backend's transcript.
"""

import asyncio
import contextlib
import json
import logging
import time
from collections.abc import Awaitable, Callable
from dataclasses import dataclass
from typing import Any, Literal, Protocol

from app.audio import Activity, Utterance, VoiceActivity
from app.backend import Answer, BackendUnavailable, ConversationClosed, PatientChat
from app.speech import Language, Speech, SpeechUnavailable
from app.texts import KEYS, Phrase, key_text, say

log = logging.getLogger(__name__)

EndReason = Literal["hangup", "left", "silence", "time", "closed", "handoff", "error"]


class CallIO(Protocol):
    async def play(self, pcm: bytes) -> None:
        """Plays the audio and returns when it has been played."""
        ...

    def stop(self) -> None:
        """Drops what is still to be played."""
        ...

    async def send(self, event: dict[str, Any]) -> None:
        """A message to the caller's screen."""
        ...


@dataclass(frozen=True)
class Limits:
    max_seconds: float = 900
    silence_seconds: float = 20
    holding_after_seconds: float = 1.5
    still_holding_every_seconds: float = 8
    speech_timeout_seconds: float = 10


class PhraseCache:
    """The fixed phrases are synthesized once per language, not in every call."""

    def __init__(self) -> None:
        self._audio: dict[tuple[str, str], bytes] = {}

    async def get(self, speech: Speech, text: str, language: Language) -> bytes:
        key = (text, language)
        if key not in self._audio:
            self._audio[key] = await speech.synthesize(text, language)
        return self._audio[key]


class Call:
    def __init__(
        self,
        io: CallIO,
        speech: Speech,
        chat: PatientChat,
        language: Language,
        limits: Limits,
        phrases: PhraseCache | None = None,
        clock: Callable[[], float] = time.monotonic,
    ) -> None:
        self._io = io
        self._speech = speech
        self._chat = chat
        self._language = language
        self._limits = limits
        self._phrases = phrases or PhraseCache()
        self._clock = clock
        self._vad = VoiceActivity()
        self._inputs: asyncio.Queue[tuple[str, Any]] = asyncio.Queue()
        self._playback: asyncio.Task[None] | None = None
        self._last_reply: str | None = None
        self._told_unheard = False
        self.ended: EndReason | None = None

    # Called by the room, from other tasks.

    def on_audio(self, frame: bytes) -> None:
        event = self._vad.push(frame)
        if event is Activity.SPEECH_STARTED:
            self._interrupt()
        elif isinstance(event, Utterance):
            self._inputs.put_nowait(("utterance", event.pcm))

    def on_data(self, payload: bytes) -> None:
        """Typed text, a button or hanging up, from the caller's screen. Anything else is ignored."""
        try:
            message = json.loads(payload)
        except (ValueError, UnicodeDecodeError):
            return
        if not isinstance(message, dict):
            return
        kind = message.get("type")
        if kind == "text" and isinstance(message.get("text"), str) and message["text"].strip():
            self._interrupt()
            self._inputs.put_nowait(("text", message["text"].strip()[:1000]))
        elif kind == "key" and message.get("key") in KEYS:
            self._interrupt()
            self._inputs.put_nowait(("key", message["key"]))
        elif kind == "hangup":
            self._interrupt()
            self._inputs.put_nowait(("end", "hangup"))

    def on_left(self) -> None:
        self._interrupt()
        self._inputs.put_nowait(("end", "left"))

    # The call itself.

    async def run(self) -> EndReason:
        await self._io.send({"type": "ready", "simulatedSpeech": not self._speech.live})
        started = self._clock()
        warned = False
        silent_since = self._clock()
        await self._say("greeting")
        asked_if_there = False
        while self.ended is None:
            left = self._limits.max_seconds - (self._clock() - started)
            if left <= 0:
                await self._end("time", "goodbye_time")
                break
            if left <= 60 and not warned and self._limits.max_seconds > 120:
                warned = True
                await self._say("time_warning")
            warns = not warned and self._limits.max_seconds > 120
            silence_left = self._limits.silence_seconds - (self._clock() - silent_since)
            wait = max(0.05, min(silence_left, left - 60 if warns else left))
            try:
                kind, value = await asyncio.wait_for(self._next_input(), wait)
            except TimeoutError:
                if self._vad.speaking or self._playing():
                    silent_since = self._clock()
                    continue
                if self._clock() - silent_since < self._limits.silence_seconds:
                    continue
                if asked_if_there:
                    await self._end("silence", "goodbye_silence")
                    break
                asked_if_there = True
                silent_since = self._clock()
                await self._say("still_there")
                continue
            asked_if_there = False
            if kind == "end":
                self._stop_playing()
                self.ended = value
                break
            await self._handle(kind, value)
            silent_since = self._clock()
        await self._io.send({"type": "ended", "reason": self.ended})
        return self.ended or "error"

    async def _next_input(self) -> tuple[str, Any]:
        """The next input, after what is being said has been said, unless the caller interrupts it."""
        get = asyncio.ensure_future(self._inputs.get())
        try:
            while self._playback is not None and not self._playback.done() and not get.done():
                await asyncio.wait({self._playback, get}, return_when=asyncio.FIRST_COMPLETED)
            await self._state("listening")
            return await get
        finally:
            if not get.done():
                get.cancel()

    async def _handle(self, kind: str, value: Any) -> None:
        if kind == "utterance":
            text = await self._transcribe(value)
            if text is None:
                return
            if not text:
                if self._speech.live:
                    await self._say("not_understood")
                elif not self._told_unheard:
                    self._told_unheard = True
                    await self._io.send({"type": "unheard"})
                return
            await self._turn(text)
        elif kind == "text":
            await self._turn(value)
        elif kind == "key":
            if value == "repeat":
                if self._last_reply:
                    await self._speak(self._last_reply)
            else:
                await self._turn(key_text(value, self._language))

    async def _transcribe(self, pcm: bytes) -> str | None:
        await self._state("thinking")
        try:
            return await asyncio.wait_for(
                self._speech.transcribe(pcm, self._language), self._limits.speech_timeout_seconds
            )
        except (SpeechUnavailable, TimeoutError):
            log.warning("speech to text failed")
            await self._say("unavailable")
            return None
        finally:
            del pcm

    async def _turn(self, text: str) -> None:
        await self._io.send({"type": "caption", "role": "patient", "text": text})
        await self._state("thinking")
        sending = asyncio.ensure_future(self._chat.send(text))
        try:
            answer = await self._hold_while(sending)
        except ConversationClosed:
            await self._end("closed", "ended")
            return
        except BackendUnavailable:
            await self._say("unavailable")
            return
        await self._answer(answer)

    async def _hold_while(self, sending: "asyncio.Future[Answer]") -> Answer:
        """Waits for the answer, with a holding line if it takes long, and gives up after the limit."""
        done, _ = await asyncio.wait({sending}, timeout=self._limits.holding_after_seconds)
        phrase: Phrase = "holding"
        while not done:
            await self._say(phrase, wait=False)
            phrase = "still_holding"
            done, _ = await asyncio.wait({sending}, timeout=self._limits.still_holding_every_seconds)
        self._stop_playing()
        return sending.result()

    async def _answer(self, answer: Answer) -> None:
        self._last_reply = answer.reply
        await self._io.send(
            {
                "type": "caption",
                "role": "assistant",
                "text": answer.reply,
                "awaitingConfirmation": answer.awaiting_confirmation,
                "emergency": answer.emergency,
                "status": answer.status,
            }
        )
        if answer.status == "HANDOFF":
            await self._speak(answer.reply, wait=True)
            await self._end("handoff", "handoff")
        elif answer.status == "ENDED":
            await self._speak(answer.reply, wait=True)
            self.ended = "closed"
        else:
            await self._speak(answer.reply)

    async def _end(self, reason: EndReason, phrase: Phrase) -> None:
        self._stop_playing()
        await self._say(phrase, wait=True)
        self.ended = reason

    # Speaking.

    async def _say(self, phrase: Phrase, *, wait: bool = False) -> None:
        await self._say_text(say(phrase, self._language), wait=wait)

    async def _say_text(self, text: str, *, wait: bool = False) -> None:
        async def audio() -> bytes:
            return await self._phrases.get(self._speech, text, self._language)

        await self._play(audio, wait)

    async def _speak(self, text: str, *, wait: bool = False) -> None:
        async def audio() -> bytes:
            return await self._speech.synthesize(text, self._language)

        await self._play(audio, wait)

    async def _play(self, audio: Callable[[], Awaitable[bytes]], wait: bool) -> None:
        """Starts speaking. The caller can interrupt; the next input waits until it's said."""
        self._stop_playing()

        async def speak() -> None:
            try:
                pcm = await asyncio.wait_for(audio(), self._limits.speech_timeout_seconds)
            except (SpeechUnavailable, TimeoutError):
                log.warning("text to speech failed")
                return
            await self._state("speaking")
            await self._io.play(pcm)

        self._playback = asyncio.ensure_future(speak())
        if wait:
            await asyncio.wait({self._playback})

    def _playing(self) -> bool:
        return self._playback is not None and not self._playback.done()

    def _interrupt(self) -> None:
        if self._playing():
            self._stop_playing()

    def _stop_playing(self) -> None:
        if self._playback is not None and not self._playback.done():
            self._playback.cancel()
        self._io.stop()

    async def _state(self, state: str) -> None:
        with contextlib.suppress(Exception):
            await self._io.send({"type": "state", "state": state})
