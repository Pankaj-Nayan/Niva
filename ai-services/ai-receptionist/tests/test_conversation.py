"""Whole conversations over HTTP with the mock provider."""

from collections.abc import Callable

import httpx
import pytest
from conftest import Caller, FakeBackend, problem

DETAILS = "1 please, my name is Ravi Kumar and my phone is 9123456789"


async def reach_confirmation(caller: Caller) -> dict:
    offer = await caller.say("I want to book an appointment")
    assert "1) Tuesday 5 January 2027, 09:00" in offer["reply"]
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
    ("language", "turns", "cancel"),
    [
        (
            "hi",
            [
                ("मुझे अपॉइंटमेंट चाहिए", "1) मंगलवार 5 जनवरी 2027, 09:00"),
                ("1, मेरा नाम रवि कुमार है, 9123456789", "रवि कुमार (फ़ोन 9123456789)"),
                ("हाँ जी", "बुक हो गया है"),
            ],
            [
                ("अपॉइंटमेंट रद्द करें", "किस फ़ोन नंबर"),
                ("9123456789", "रद्द करूँ?"),
                ("haan radd karo", "रद्द हो गया है"),
            ],
        ),
        (
            "kn",
            [
                ("ನನಗೆ ಅಪಾಯಿಂಟ್‌ಮೆಂಟ್ ಬೇಕು", "1) ಮಂಗಳವಾರ 5 ಜನವರಿ 2027, 09:00"),
                ("1, ನನ್ನ ಹೆಸರು ರವಿ ಕುಮಾರ್, 9123456789", "ರವಿ ಕುಮಾರ್ (ಫೋನ್ 9123456789)"),
                ("ಹೌದು", "ಬುಕ್ ಆಗಿದೆ"),
            ],
            [("ರದ್ದು ಮಾಡಿ", "ಯಾವ ಫೋನ್ ಸಂಖ್ಯೆ"), ("9123456789", "ರದ್ದು ಮಾಡಲೇ?"), ("haudu raddu maadi", "ರದ್ದಾಗಿದೆ")],
        ),
    ],
)
async def test_whole_conversation_in_other_languages(
    new_caller: Callable[..., Caller],
    backend: FakeBackend,
    language: str,
    turns: list[tuple[str, str]],
    cancel: list[tuple[str, str]],
) -> None:
    caller = new_caller(language)
    for said, expected in turns:
        assert expected in (await caller.say(said))["reply"]
    assert [a["status"] for a in backend.appointments.values()] == ["BOOKED"]
    for said, expected in cancel:
        assert expected in (await caller.say(said))["reply"]
    assert [a["status"] for a in backend.appointments.values()] == ["CANCELLED"]


@pytest.mark.parametrize("message", ["I have severe chest pain", "मुझे सीने में दर्द है", "ನನಗೆ ಎದೆ ನೋವು ಇದೆ"])
async def test_emergency_is_handed_off_at_once(caller: Caller, message: str) -> None:
    reply = await caller.say(message)
    assert reply["handoff"]
    assert reply["intent"] == "EMERGENCY"
    assert "112" in reply["reply"]


async def test_emergency_carries_a_summary_for_staff(caller: Caller) -> None:
    await caller.say("hello")
    reply = await caller.say("my father collapsed and is unconscious")
    assert reply["urgency"] == "HIGH"
    assert reply["urgencySigns"] == ["unconscious"]
    summary = reply["urgencySummary"]
    assert summary.startswith("Urgency HIGH: unconscious. Language: English.")
    assert "hello / my father collapsed and is unconscious" in summary
    # Staff were told once; the assistant stays out of it.
    later = await caller.say("please hurry")
    assert later["handoff"]
    assert later["urgency"] == "HIGH"
    assert later["urgencySummary"] is None


async def test_urgent_symptoms_are_flagged_and_the_assistant_goes_on(
    caller: Caller, backend: FakeBackend
) -> None:
    offer = await caller.say("I have very high fever, I want to book an appointment")
    assert not offer["handoff"]
    assert offer["urgency"] == "MEDIUM"
    assert offer["urgencySigns"] == ["fever"]
    assert offer["urgencySummary"].startswith("Urgency MEDIUM: fever.")
    assert offer["reply"].endswith("call 112 at once. I have let our staff know.")
    assert "1) Tuesday 5 January 2027, 09:00" in offer["reply"]

    question = await caller.say(DETAILS)
    assert question["urgency"] == "MEDIUM"
    assert question["urgencySummary"] is None
    assert "call 112" not in question["reply"]
    await caller.say("yes")
    assert len(backend.appointments) == 1


async def test_urgency_only_rises(caller: Caller) -> None:
    assert (await caller.say("hello"))["urgency"] == "NONE"
    assert (await caller.say("severe pain in my stomach"))["urgency"] == "MEDIUM"
    assert (await caller.say("it is better now, no pain"))["urgency"] == "MEDIUM"
    reply = await caller.say("now he has chest pain")
    assert reply["urgency"] == "HIGH"
    assert reply["urgencySigns"] == ["pain", "chest pain"]
    assert reply["handoff"]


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


async def test_a_cancellation_whose_answer_got_lost_is_repeated(caller: Caller, backend: FakeBackend) -> None:
    await reach_confirmation(caller)
    await caller.say("yes")
    await caller.say("cancel my appointment, phone 9123456789")
    backend.faults["/cancel"] = [httpx.ReadTimeout("lost answer")]
    done = await caller.say("yes")
    assert done["action"]["type"] == "CANCEL"
    assert len(backend.calls("/cancel")) == 2
    assert [a["status"] for a in backend.appointments.values()] == ["CANCELLED"]


async def test_questions_about_doses_get_a_fixed_answer(caller: Caller) -> None:
    reply = await caller.say("how many tablets of my blood pressure medicine should I take?")
    assert reply["reply"].startswith("I can't advise on medicines or doses.")
    assert "under My Care" in reply["reply"]
    assert not reply["handoff"]
