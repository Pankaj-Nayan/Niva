"""Whole conversations over HTTP with the mock provider."""

from collections.abc import Callable

import httpx
import pytest
from conftest import Caller, FakeBackend, problem

DETAILS = "1 please, my name is Ravi Kumar and my phone is 9123456789"


async def reach_confirmation(caller: Caller) -> dict:
    offer = await caller.say("I want to book an appointment")
    assert "2027-01-05 09:00" in offer["reply"]
    assert offer["intent"] == "BOOK"
    question = await caller.say(DETAILS)
    assert question["awaitingConfirmation"]
    return question


async def test_booking_flow(caller: Caller, backend: FakeBackend) -> None:
    question = await reach_confirmation(caller)
    assert question["reply"] == (
        "Please confirm: book Dr. Rao on Tuesday 5 January 2027, 09:00 for Ravi Kumar, "
        "phone 9123456789? (yes/no)"
    )
    # Nothing is written before the caller agrees.
    assert not backend.appointments
    assert not backend.patients

    done = await caller.say("Yes, please book it")

    [appointment] = backend.appointments.values()
    assert appointment["startAt"] == "2027-01-05T03:30:00Z"
    assert done["action"] == {"type": "BOOK", "appointmentId": appointment["id"]}
    assert "is booked" in done["reply"]
    # The finished request isn't started again.
    assert "What would you like to do?" in (await caller.say("thanks a lot"))["reply"]
    assert len(backend.appointments) == 1


async def test_declining_changes_nothing(caller: Caller, backend: FakeBackend) -> None:
    await reach_confirmation(caller)
    declined = await caller.say("no")
    assert "have not changed anything" in declined["reply"]
    assert not declined["awaitingConfirmation"]
    # A late yes has nothing left to confirm.
    await caller.say("yes")
    assert not backend.appointments


async def test_an_unclear_answer_is_not_a_confirmation(caller: Caller, backend: FakeBackend) -> None:
    await reach_confirmation(caller)
    reply = await caller.say("yes but rather number 2")
    assert not reply["awaitingConfirmation"]
    assert not backend.appointments


async def test_cancel_flow(caller: Caller, backend: FakeBackend) -> None:
    await reach_confirmation(caller)
    await caller.say("yes")

    assert "Which phone number" in (await caller.say("Please cancel my appointment"))["reply"]
    question = await caller.say("9123456789")
    assert question["reply"].startswith("Please confirm: cancel the appointment with Dr. Rao")
    assert [a["status"] for a in backend.appointments.values()] == ["BOOKED"]
    done = await caller.say("yes")

    assert done["action"]["type"] == "CANCEL"
    assert [a["status"] for a in backend.appointments.values()] == ["CANCELLED"]


async def test_reschedule_flow(caller: Caller, backend: FakeBackend) -> None:
    await reach_confirmation(caller)
    await caller.say("yes")

    await caller.say("I need to reschedule, my phone is 9123456789")
    question = await caller.say("2")
    assert "from Tuesday 5 January 2027, 09:00 to Tuesday 5 January 2027, 11:00" in question["reply"]
    assert (await caller.say("yes"))["action"]["type"] == "RESCHEDULE"
    assert [a["localStart"] for a in backend.appointments.values()] == ["2027-01-05T11:00:00"]


@pytest.mark.parametrize(
    ("language", "yes", "expected"),
    [("hi", "हाँ जी", "बुक हो गया है"), ("kn", "ಹೌದು", "ಬುಕ್ ಆಗಿದೆ")],
)
async def test_confirmation_in_other_languages(
    new_caller: Callable[..., Caller], backend: FakeBackend, language: str, yes: str, expected: str
) -> None:
    caller = new_caller(language)
    question = await reach_confirmation_in(caller)
    assert "05-01-2027, 09:00" in question["reply"]
    assert expected in (await caller.say(yes))["reply"]
    assert len(backend.appointments) == 1


async def reach_confirmation_in(caller: Caller) -> dict:
    await caller.say("I want to book")
    return await caller.say(DETAILS)


@pytest.mark.parametrize("message", ["I have severe chest pain", "मुझे सीने में दर्द है", "ನನಗೆ ಎದೆ ನೋವು ಇದೆ"])
async def test_emergency_is_handed_off_at_once(caller: Caller, message: str) -> None:
    reply = await caller.say(message)
    assert reply["handoff"]
    assert reply["intent"] == "EMERGENCY"
    assert "112" in reply["reply"]


async def test_emergency_during_a_confirmation_drops_it(caller: Caller, backend: FakeBackend) -> None:
    await reach_confirmation(caller)
    assert (await caller.say("yes, he is unconscious"))["intent"] == "EMERGENCY"
    assert (await caller.say("yes"))["handoff"]
    assert not backend.appointments


async def test_request_for_a_person_ends_the_automatic_conversation(caller: Caller) -> None:
    reply = await caller.say("Can I speak to a person?")
    assert reply["handoffReason"] == "The caller asked for a person"
    assert (await caller.say("I want to book"))["handoff"]


async def test_long_conversation_is_handed_off(caller: Caller) -> None:
    for _ in range(12):
        assert not (await caller.say("hello"))["handoff"]
    assert (await caller.say("hello"))["handoff"]


async def test_slot_taken_between_question_and_yes(caller: Caller, backend: FakeBackend) -> None:
    await reach_confirmation(caller)
    backend.faults["/appointments"] = [problem(409, "The slot is no longer available")]
    reply = await caller.say("yes")
    assert reply["action"] is None
    assert not reply["awaitingConfirmation"]
    assert "is free at" in reply["reply"]
    assert not backend.appointments


async def test_tool_error_is_explained(caller: Caller, backend: FakeBackend) -> None:
    backend.faults["/slots"] = [problem(400, "The range is too long")]
    reply = await caller.say("I want to book")
    assert "The range is too long" in reply["reply"]
    assert not reply["handoff"]


async def test_validation_errors_name_the_field(caller: Caller, backend: FakeBackend) -> None:
    body = {"detail": "Request validation failed", "errors": {"phone": "is not a phone number"}}
    backend.faults["/search"] = [httpx.Response(400, json=body)]
    reply = await caller.say("cancel my appointment, phone 0000000000")
    assert "Request validation failed; phone is not a phone number" in reply["reply"]


async def test_transient_failure_is_retried(caller: Caller, backend: FakeBackend) -> None:
    backend.faults["/doctors"] = [httpx.ReadTimeout("slow"), httpx.Response(503)]
    assert "is free at" in (await caller.say("I want to book"))["reply"]
    assert len(backend.calls("/doctors")) == 3


async def test_booking_with_unknown_outcome_happens_once(caller: Caller, backend: FakeBackend) -> None:
    await reach_confirmation(caller)
    backend.faults["/appointments"] = [httpx.ReadTimeout("lost answer")] * 3
    retry = await caller.say("yes")
    assert retry["awaitingConfirmation"]
    assert (await caller.say("yes"))["action"]["type"] == "BOOK"
    keys = {r.headers["Idempotency-Key"] for r in backend.calls("/appointments")}
    assert len(keys) == 1
    assert len(backend.appointments) == 1


async def test_repeated_failure_of_a_confirmed_change_is_handed_off(
    caller: Caller, backend: FakeBackend
) -> None:
    await reach_confirmation(caller)
    backend.faults["/appointments"] = [httpx.Response(503)] * 6
    assert not (await caller.say("yes"))["handoff"]
    assert (await caller.say("yes"))["handoff"]


async def test_cancellation_is_not_repeated_blindly(caller: Caller, backend: FakeBackend) -> None:
    await reach_confirmation(caller)
    await caller.say("yes")
    await caller.say("cancel my appointment, phone 9123456789")
    backend.faults["/cancel"] = [httpx.ReadTimeout("lost answer")]
    assert (await caller.say("yes"))["awaitingConfirmation"]
    assert len(backend.calls("/cancel")) == 1
