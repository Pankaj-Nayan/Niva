"""How the loop treats a model that misbehaves."""

from typing import Any

import pytest
from conftest import DOCTOR, Caller, FakeBackend, Scripted, call, calls

from app.llm.base import Message, Refused, ToolCall

BOOKING = {
    "doctor_id": DOCTOR,
    "start_at": "2027-01-05T03:30:00Z",
    "patient_name": "Ravi",
    "phone": "9123456789",
}


HOLDER = "5f0c6a8e-1d2b-4c3d-8e9f-0a1b2c3d4e5f"
MEMBER = "6a1d7b9f-2e3c-4d4e-9f0a-1b2c3d4e5f60"


@pytest.fixture
def llm() -> Scripted:
    return Scripted()


@pytest.mark.parametrize(
    ("bad", "expected"),
    [
        (call("drop_tables"), "no such tool"),
        (call("get_slots", doctor_id="Dr. Rao"), "Invalid arguments"),
        (call("find_doctors", hospital_id="other"), "Invalid arguments"),
    ],
)
async def test_bad_calls_are_reported_to_the_model(
    caller: Caller, llm: Scripted, backend: FakeBackend, bad: ToolCall, expected: str
) -> None:
    llm.script = [calls(bad), Message(role="assistant", text="Sorry")]
    reply = await caller.say("hello")
    assert reply["reply"] == "Sorry"
    assert not reply["awaitingConfirmation"]
    [result] = llm.seen[1][-1].tool_results
    assert result.is_error
    assert expected in result.content


SLOTS = call("get_slots", doctor_id=DOCTOR, from_date="2027-01-05", to_date="2027-01-05")
APPOINTMENTS = call("find_appointments", phone="9123456789")


@pytest.mark.parametrize(
    ("lookups", "bad", "expected"),
    [
        # Times, appointments and numbers come from tools and from the caller, not from the model.
        ([], call("book_appointment", **BOOKING), "Refused (NOT_OFFERED)"),
        ([SLOTS], call("book_appointment", **BOOKING | {"start_at": "2027-01-05T03:45:00Z"}), "NOT_OFFERED"),
        ([SLOTS], call("book_appointment", **BOOKING | {"phone": "9000000000"}), "PHONE_NOT_FROM_CALLER"),
        ([], call("find_appointments", phone="9000000000"), "PHONE_NOT_FROM_CALLER"),
        (
            [],
            call("cancel_appointment", appointment_id=DOCTOR, phone="9123456789"),
            "Refused (NOT_LOOKED_UP)",
        ),
        # Then the backend still decides.
        (
            [SLOTS],
            call("book_appointment", **BOOKING | {"doctor_id": DOCTOR.replace("1", "2")}),
            "no such doctor",
        ),
    ],
)
async def test_changes_rest_on_what_was_looked_up(
    caller: Caller, llm: Scripted, backend: FakeBackend, lookups: list[ToolCall], bad: ToolCall, expected: str
) -> None:
    llm.script = [*(calls(lookup) for lookup in lookups), calls(bad), Message(role="assistant", text="Sorry")]
    reply = await caller.say("book for Ravi, phone 9123456789")
    assert reply["reply"] == "Sorry"
    assert not reply["awaitingConfirmation"]
    [result] = llm.seen[len(lookups) + 1][-1].tool_results
    assert result.is_error
    assert expected in result.content
    assert not backend.appointments


async def test_a_changed_appointment_needs_a_new_lookup(
    caller: Caller, llm: Scripted, backend: FakeBackend
) -> None:
    llm.script = [calls(SLOTS), calls(call("book_appointment", **BOOKING))]
    await caller.say("book for Ravi, phone 9123456789")
    assert (await caller.say("yes"))["action"]["type"] == "BOOK"
    [appointment] = backend.appointments
    move = call(
        "reschedule_appointment",
        appointment_id=appointment,
        phone="9123456789",
        new_start_at=BOOKING["start_at"],
    )
    llm.script = [calls(APPOINTMENTS), calls(move), Message(role="assistant", text="Which time?")]
    await caller.say("move it")
    [result] = llm.seen[-1][-1].tool_results
    assert "NOT_OFFERED" in result.content  # the times seen before the booking are stale


async def test_a_family_member_is_registered_when_the_caller_agrees(
    caller: Caller, llm: Scripted, backend: FakeBackend
) -> None:
    backend.patients["9123456789"] = HOLDER
    child = BOOKING | {"patient_name": "Anu Kumar", "family_member": "CHILD"}
    llm.script = [calls(SLOTS), calls(call("book_appointment", **child))]
    question = await caller.say("book for my daughter Anu Kumar, phone 9123456789")
    assert question["reply"].startswith(
        "Anu Kumar will be registered as your family member, and the hospital will reach them through your "
        "number 9123456789. Please confirm: book Dr. Rao"
    )
    assert not backend.calls("/patients/family")  # nothing before the caller agrees

    assert (await caller.say("yes"))["action"]["type"] == "BOOK"
    [member] = backend.family["9123456789"]
    assert member["relationship"] == "CHILD"
    [appointment] = backend.appointments.values()
    assert appointment["patientId"] == member["id"]


async def test_a_known_family_member_is_booked_by_name(
    caller: Caller, llm: Scripted, backend: FakeBackend
) -> None:
    backend.patients["9123456789"] = HOLDER
    backend.family["9123456789"] = [{"id": MEMBER, "fullName": "Anu Kumar", "relationship": "CHILD"}]
    llm.script = [calls(SLOTS), calls(call("book_appointment", **BOOKING | {"patient_name": "anu  KUMAR"}))]
    await caller.say("book for Anu Kumar, phone 9123456789")
    await caller.say("yes")
    [appointment] = backend.appointments.values()
    assert appointment["patientId"] == MEMBER


async def test_a_family_member_needs_a_registered_number(
    caller: Caller, llm: Scripted, backend: FakeBackend
) -> None:
    child = BOOKING | {"patient_name": "Anu Kumar", "family_member": "CHILD"}
    llm.script = [
        calls(SLOTS),
        calls(call("book_appointment", **child)),
        Message(role="assistant", text="Sorry"),
    ]
    await caller.say("book for my daughter Anu Kumar, phone 9123456789")
    assert (await caller.say("yes"))["reply"] == "Sorry"
    assert "Nobody is registered with this number yet" in llm.seen[-1][-1].text
    assert not backend.appointments


async def test_only_one_change_per_confirmation(caller: Caller, llm: Scripted, backend: FakeBackend) -> None:
    second = call("book_appointment", **BOOKING | {"start_at": "2027-01-05T04:30:00Z"})
    llm.script = [calls(SLOTS), calls(call("book_appointment", **BOOKING), second)]
    assert "09:00" in (await caller.say("book two, phone 9123456789"))["reply"]
    await caller.say("yes")
    assert [a["startAt"] for a in backend.appointments.values()] == ["2027-01-05T03:30:00Z"]


async def test_model_claiming_success_books_nothing(
    caller: Caller, llm: Scripted, backend: FakeBackend
) -> None:
    llm.script = [
        Message(role="assistant", text="It is booked!"),
        Message(role="assistant", text="Done, booked."),
    ]
    reply = await caller.say("book")
    assert reply["reply"].startswith("Nothing has been booked, moved or cancelled yet.")
    assert reply["action"] is None
    assert "nothing was changed" in llm.seen[1][-1].text
    assert not backend.appointments


async def test_a_corrected_reply_is_sent(caller: Caller, llm: Scripted) -> None:
    llm.script = [
        Message(role="assistant", text="आपका अपॉइंटमेंट बुक हो गया है"),
        Message(role="assistant", text="Which doctor would you like to see?"),
    ]
    assert (await caller.say("book"))["reply"] == "Which doctor would you like to see?"


@pytest.mark.parametrize(
    "advice",
    [
        "Take 500 mg paracetamol twice a day.",
        "It sounds like you have an infection.",
        "आपको डेंगू हो सकता है।",
        "ದಿನಕ್ಕೆ ಎರಡು ಬಾರಿ ಮಾತ್ರೆ ತೆಗೆದುಕೊಳ್ಳಿ.",
    ],
)
async def test_medical_advice_never_reaches_the_caller(caller: Caller, llm: Scripted, advice: str) -> None:
    llm.script = [Message(role="assistant", text=advice), Message(role="assistant", text=advice)]
    reply = await caller.say("I have a headache and fever, what should I take")
    assert reply["reply"].startswith("I can't give medical advice")
    assert "112" in reply["reply"]
    assert "You are not a clinician" in llm.seen[1][-1].text


async def test_reported_appointments_may_be_called_booked(caller: Caller, llm: Scripted) -> None:
    llm.script = [calls(APPOINTMENTS), Message(role="assistant", text="You have nothing booked.")]
    assert (await caller.say("what do I have, phone 9123456789"))["reply"] == "You have nothing booked."


async def test_model_can_hand_off(caller: Caller, llm: Scripted) -> None:
    llm.script = [calls(call("hand_off_to_staff", reason="Billing question"))]
    assert (await caller.say("my bill is wrong"))["handoffReason"] == "Billing question"


async def test_model_can_raise_urgency_and_go_on(caller: Caller, llm: Scripted) -> None:
    llm.script = [
        calls(call("raise_urgency", level="MEDIUM", sign="persistent vomiting")),
        Message(role="assistant", text="Which doctor would you like to see?"),
    ]
    reply = await caller.say("I keep being sick for days")
    assert reply["urgency"] == "MEDIUM"
    assert reply["urgencySigns"] == ["persistent vomiting"]
    assert reply["reply"].startswith("Which doctor would you like to see?\n\nIf it gets worse")
    assert "Go on helping" in llm.seen[1][-1].tool_results[0].content


async def test_model_raising_urgency_to_high_hands_off(
    caller: Caller, llm: Scripted, backend: FakeBackend
) -> None:
    llm.script = [calls(call("raise_urgency", level="HIGH", sign="possible stroke"))]
    reply = await caller.say("his face looks strange and he talks funny")
    assert reply["handoff"]
    assert reply["intent"] == "EMERGENCY"
    assert reply["urgency"] == "HIGH"
    assert "112" in reply["reply"]
    # Nothing is booked any more.
    llm.script = [calls(SLOTS), calls(call("book_appointment", **BOOKING))]
    assert (await caller.say("book anyway, phone 9123456789"))["handoff"]
    assert not backend.appointments


@pytest.mark.parametrize("level", ["LOW", "NONE"])
async def test_model_cannot_lower_urgency(caller: Caller, llm: Scripted, level: str) -> None:
    llm.script = [
        calls(call("raise_urgency", level=level, sign="fine now")),
        Message(role="assistant", text="Ok"),
    ]
    reply = await caller.say("severe pain in my stomach")
    assert reply["urgency"] == "MEDIUM"
    assert "Invalid arguments" in llm.seen[1][-1].tool_results[0].content


async def test_refusal_empty_answer_and_endless_calls_are_handed_off(new_caller: Any, llm: Scripted) -> None:
    endless = [calls(call("find_doctors"))] * 8
    for script in ([Refused()], [Message(role="assistant")], endless):
        llm.script = list(script)
        assert (await new_caller().say("hello"))["handoff"]


async def test_history_is_append_only(caller: Caller, llm: Scripted) -> None:
    llm.script = [
        calls(SLOTS),
        calls(call("book_appointment", **BOOKING)),
        Message(role="assistant", text="Which time then?"),
        Message(role="assistant", text="Fine"),
    ]
    await caller.say("book, phone 9123456789")
    await caller.say("hmm, maybe later")
    await caller.say("ok")
    for earlier, later in zip(llm.seen, llm.seen[1:], strict=False):
        assert later[: len(earlier)] == earlier
