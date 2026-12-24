"""Connects a call to its LiveKit room: the caller's microphone in, the voice and screen messages out."""

import asyncio
import contextlib
import json
import logging
from collections.abc import Callable
from typing import Any

from livekit import rtc

from app.audio import FRAME_MS, FRAME_SAMPLES, SAMPLE_RATE, frames
from app.call import Call, EndReason

log = logging.getLogger(__name__)

CALLER = "patient"
TOPIC = "niva-call"


class LiveKitIO:
    def __init__(self, room: rtc.Room, source: rtc.AudioSource) -> None:
        self._room = room
        self._source = source

    async def play(self, pcm: bytes) -> None:
        for chunk in frames(pcm):
            await self._source.capture_frame(rtc.AudioFrame(chunk, SAMPLE_RATE, 1, FRAME_SAMPLES))
        await self._source.wait_for_playout()

    def stop(self) -> None:
        self._source.clear_queue()

    async def send(self, event: dict[str, Any]) -> None:
        if self._room.isconnected():
            await self._room.local_participant.publish_data(
                json.dumps(event, ensure_ascii=False),
                reliable=True,
                topic=TOPIC,
                destination_identities=[CALLER],
            )


class CallerMissing(Exception):
    pass


async def connect_call(
    url: str,
    token: str,
    make_call: Callable[[LiveKitIO], Call],
    *,
    connect_timeout: float,
    join_timeout: float,
) -> EndReason:
    """Joins the room, waits for the caller and runs the call until it ends. Always leaves the room."""
    room = rtc.Room()
    source = rtc.AudioSource(SAMPLE_RATE, 1)
    call = make_call(LiveKitIO(room, source))
    listening: set[asyncio.Task[None]] = set()
    joined = asyncio.Event()

    async def listen(track: rtc.Track) -> None:
        stream = rtc.AudioStream(track, sample_rate=SAMPLE_RATE, num_channels=1, frame_size_ms=FRAME_MS)
        try:
            async for event in stream:
                call.on_audio(bytes(event.frame.data))
        finally:
            await stream.aclose()

    @room.on("participant_connected")
    def on_connected(participant: rtc.RemoteParticipant) -> None:
        if participant.identity == CALLER:
            joined.set()

    @room.on("track_subscribed")
    def on_track(track: rtc.Track, _: rtc.RemoteTrackPublication, participant: rtc.RemoteParticipant) -> None:
        if participant.identity == CALLER and track.kind == rtc.TrackKind.KIND_AUDIO:
            task = asyncio.ensure_future(listen(track))
            listening.add(task)
            task.add_done_callback(listening.discard)

    @room.on("data_received")
    def on_data(packet: rtc.DataPacket) -> None:
        if packet.participant is not None and packet.participant.identity == CALLER and packet.topic == TOPIC:
            call.on_data(packet.data)

    @room.on("participant_disconnected")
    def on_left(participant: rtc.RemoteParticipant) -> None:
        if participant.identity == CALLER:
            call.on_left()

    @room.on("disconnected")
    def on_disconnected(*_: object) -> None:
        call.on_left()

    try:
        await asyncio.wait_for(room.connect(url, token), connect_timeout)
        track = rtc.LocalAudioTrack.create_audio_track("niva-voice", source)
        options = rtc.TrackPublishOptions()
        options.source = rtc.TrackSource.SOURCE_MICROPHONE
        await room.local_participant.publish_track(track, options)
        log.info("joined the room")
        if any(p.identity == CALLER for p in room.remote_participants.values()):
            joined.set()
        try:
            await asyncio.wait_for(joined.wait(), join_timeout)
        except TimeoutError:
            raise CallerMissing from None
        return await call.run()
    finally:
        for task in list(listening):
            task.cancel()
        with contextlib.suppress(Exception):
            await room.disconnect()
        with contextlib.suppress(Exception):
            await source.aclose()
