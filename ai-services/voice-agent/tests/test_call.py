import asyncio
import json
from typing import Any

from app.backend import Answer, BackendUnavailable, ConversationClosed
from app.call import Call, Limits
from app.texts import say
from tests.conftest import FakeChat, FakeIO, FakeSpeech, silent_frames, speech_frames

FAST = Limits(max_seconds=30, silence_seconds=5, holding_after_seconds=0.05, still_holding_every_seconds=0.1)


def data(**message: Any) -> bytes:
    return json.dumps(message).encode()


async def until(condition: Any) -> None:
    """Polls: the fakes have no events to wait for."""
    async with asyncio.timeout(3):
        while not condition():  # noqa: ASYNC110
            await asyncio.sleep(0.01)


async def start(call: Call) -> "asyncio.Task[str]":
    task = asyncio.ensure_future(call.run())
    await asyncio.sleep(0.05)
    return task


async def test_answers_typed_text_and_speaks_the_answer() -> None:
    io, speech, chat = (
        FakeIO(),
        FakeSpeech(),
        FakeChat(Answer("Dr Rao is free at 10.", True, "ACTIVE", False)),
    )
    call = Call(io, speech, chat, "en", FAST)
    task = await start(call)
    call.on_data(data(type="text", text="  When is Dr Rao free? "))
    await until(lambda: "Dr Rao is free at 10." in speech.spoken)
    call.on_data(data(type="hangup"))
    assert await task == "hangup"
    assert chat.sent == ["When is Dr Rao free?"]
    captions = io.of("caption")
    assert captions[0] == {"type": "caption", "role": "patient", "text": "When is Dr Rao free?"}
    assert captions[1]["role"] == "assistant"
    assert captions[1]["awaitingConfirmation"] is True
    assert io.events[0] == {"type": "ready", "simulatedSpeech": False}
    assert io.events[-1] == {"type": "ended", "reason": "hangup"}
    assert speech.spoken[0] == say("greeting", "en")


async def test_sends_what_was_said() -> None:
    io, speech, chat = FakeIO(), FakeSpeech(heard=["I want to see a doctor"]), FakeChat()
    call = Call(io, speech, chat, "hi", FAST)
    task = await start(call)
    for frame in silent_frames(0.3) + speech_frames(1) + silent_frames(1):
        call.on_audio(frame)
    await until(lambda: chat.sent)
    call.on_left()
    assert await task == "left"
    assert chat.sent == ["I want to see a doctor"]
    assert speech.spoken[0] == say("greeting", "hi")


async def test_the_caller_can_interrupt_the_voice() -> None:
    io, speech = FakeIO(), FakeSpeech()
    chat = FakeChat(Answer("x" * 3000, False, "ACTIVE", False))  # three seconds at test speed
    call = Call(io, speech, chat, "en", FAST)
    task = await start(call)
    call.on_data(data(type="text", text="Tell me everything"))
    await until(lambda: len(speech.spoken) == 2)
    await asyncio.sleep(0.1)
    for frame in speech_frames(0.5):
        call.on_audio(frame)
    await until(lambda: io.interrupted >= 1)
    call.on_data(data(type="hangup"))
    assert await task == "hangup"
    assert 3000 * 3200 not in io.played  # the long answer never finished


async def test_says_a_holding_line_while_the_assistant_works() -> None:
    io, speech, chat = FakeIO(), FakeSpeech(), FakeChat(delay=0.35)
    call = Call(io, speech, chat, "kn", FAST)
    task = await start(call)
    call.on_data(data(type="text", text="Book an appointment"))
    await until(lambda: "Okay." in speech.spoken)
    call.on_data(data(type="hangup"))
    await task
    assert say("holding", "kn") in speech.spoken
    assert say("still_holding", "kn") in speech.spoken
    assert speech.spoken.index(say("holding", "kn")) < speech.spoken.index("Okay.")


async def test_a_quick_answer_has_no_holding_line() -> None:
    io, speech, chat = FakeIO(), FakeSpeech(), FakeChat()
    call = Call(io, speech, chat, "en", FAST)
    task = await start(call)
    call.on_data(data(type="text", text="Hello"))
    await until(lambda: "Okay." in speech.spoken)
    call.on_data(data(type="hangup"))
    await task
    assert say("holding", "en") not in speech.spoken


async def test_asks_if_the_caller_is_there_then_ends() -> None:
    io, speech = FakeIO(), FakeSpeech()
    call = Call(io, speech, FakeChat(), "en", Limits(max_seconds=30, silence_seconds=0.2))
    assert await asyncio.wait_for(call.run(), 3) == "silence"
    assert say("still_there", "en") in speech.spoken
    assert speech.spoken[-1] == say("goodbye_silence", "en")


async def test_ends_when_the_time_is_up() -> None:
    io, speech = FakeIO(), FakeSpeech()
    call = Call(io, speech, FakeChat(), "en", Limits(max_seconds=0.3, silence_seconds=10))
    assert await asyncio.wait_for(call.run(), 3) == "time"
    assert speech.spoken[-1] == say("goodbye_time", "en")


async def test_ends_when_the_conversation_is_closed() -> None:
    io, speech = FakeIO(), FakeSpeech()
    call = Call(io, speech, FakeChat(ConversationClosed()), "en", FAST)
    task = await start(call)
    call.on_data(data(type="text", text="Hello"))
    assert await asyncio.wait_for(task, 3) == "closed"
    assert speech.spoken[-1] == say("ended", "en")


async def test_ends_after_a_handoff() -> None:
    io, speech = FakeIO(), FakeSpeech()
    call = Call(io, speech, FakeChat(Answer("I'll ask staff.", False, "HANDOFF", True)), "en", FAST)
    task = await start(call)
    call.on_data(data(type="key", key="staff"))
    assert await asyncio.wait_for(task, 3) == "handoff"
    assert io.of("caption")[1]["emergency"] is True
    assert speech.spoken[-2:] == ["I'll ask staff.", say("handoff", "en")]


async def test_buttons_answer_in_the_callers_language_and_repeat() -> None:
    io, speech = FakeIO(), FakeSpeech()
    chat = FakeChat(Answer("ठीक है।", False, "ACTIVE", False))
    call = Call(io, speech, chat, "hi", FAST)
    task = await start(call)
    call.on_data(data(type="key", key="yes"))
    await until(lambda: "ठीक है।" in speech.spoken)
    call.on_data(data(type="key", key="repeat"))
    await until(lambda: speech.spoken.count("ठीक है।") == 2)
    call.on_data(data(type="hangup"))
    await task
    assert chat.sent == ["हाँ"]


async def test_without_a_speech_provider_the_caller_is_told_to_type() -> None:
    io, speech, chat = FakeIO(), FakeSpeech(live=False), FakeChat()
    call = Call(io, speech, chat, "en", FAST)
    task = await start(call)
    for _ in range(2):
        for frame in speech_frames(0.6) + silent_frames(1):
            call.on_audio(frame)
    await asyncio.sleep(0.2)
    call.on_data(data(type="hangup"))
    await task
    assert io.events[0] == {"type": "ready", "simulatedSpeech": True}
    assert len(io.of("unheard")) == 1
    assert chat.sent == []


async def test_says_so_when_the_assistant_is_unavailable_and_goes_on() -> None:
    io, speech = FakeIO(), FakeSpeech()
    chat = FakeChat(BackendUnavailable(), Answer("Here.", False, "ACTIVE", False))
    call = Call(io, speech, chat, "en", FAST)
    task = await start(call)
    call.on_data(data(type="text", text="One"))
    await until(lambda: say("unavailable", "en") in speech.spoken)
    call.on_data(data(type="text", text="Two"))
    await until(lambda: "Here." in speech.spoken)
    call.on_data(data(type="hangup"))
    assert await task == "hangup"


async def test_ignores_what_it_does_not_understand() -> None:
    io, speech, chat = FakeIO(), FakeSpeech(), FakeChat()
    call = Call(io, speech, chat, "en", FAST)
    task = await start(call)
    for payload in (
        b"not json",
        b"[1]",
        data(type="key", key="delete"),
        data(type="text", text="  "),
        data(x=1),
    ):
        call.on_data(payload)
    await asyncio.sleep(0.1)
    call.on_data(data(type="hangup"))
    await task
    assert chat.sent == []


async def test_a_slow_speech_provider_is_given_up() -> None:
    io = FakeIO()
    speech = FakeSpeech(heard=["late"], slow=1.0)
    chat = FakeChat()
    limits = Limits(max_seconds=30, silence_seconds=5, speech_timeout_seconds=0.1)
    call = Call(io, speech, chat, "en", limits)
    task = await start(call)
    for frame in speech_frames(0.6) + silent_frames(1):
        call.on_audio(frame)
    await until(lambda: say("unavailable", "en") in speech.spoken)
    call.on_data(data(type="hangup"))
    await task
    assert chat.sent == []
