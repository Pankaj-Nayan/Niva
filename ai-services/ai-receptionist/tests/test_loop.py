"""How the loop treats a model that misbehaves."""

from typing import Any

import pytest
from conftest import DOCTOR, Caller, FakeBackend

from app.llm.base import LlmProvider, Message, Refused, Tool, ToolCall


class Scripted(LlmProvider):
    def __init__(self) -> None:
        self.script: list[Message | Exception] = []
        self.seen: list[list[Message]] = []

    async def complete(self, system: str, messages: list[Message], tools: list[Tool]) -> Message:
        self.seen.append([m.model_copy(deep=True) for m in messages])
        step = self.script.pop(0)
        if isinstance(step, Exception):
            raise step
        return step

    async def close(self) -> None:
        pass


def call(name: str, **arguments: Any) -> ToolCall:
    return ToolCall(id=f"c-{name}", name=name, arguments=arguments)


def calls(*tool_calls: ToolCall) -> Message:
    return Message(role="assistant", tool_calls=list(tool_calls))


BOOKING = {
    "doctor_id": DOCTOR,
    "start_at": "2027-01-05T03:30:00Z",
    "patient_name": "Ravi",
    "phone": "9123456789",
}


@pytest.fixture
def llm() -> Scripted:
    return Scripted()


@pytest.mark.parametrize(
    ("bad", "expected"),
    [
        (call("drop_tables"), "no such tool"),
        (call("get_slots", doctor_id="Dr. Rao"), "Invalid arguments"),
        (call("find_doctors", hospital_id="other"), "Invalid arguments"),
        (call("book_appointment", **BOOKING | {"start_at": "2027-01-05T03:45:00Z"}), "not free"),
        (call("book_appointment", **BOOKING | {"doctor_id": DOCTOR.replace("1", "2")}), "no such doctor"),
        (call("cancel_appointment", appointment_id=DOCTOR, phone="9123456789"), "No such upcoming"),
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


async def test_only_one_change_per_confirmation(caller: Caller, llm: Scripted, backend: FakeBackend) -> None:
    second = call("book_appointment", **BOOKING | {"start_at": "2027-01-05T04:30:00Z"})
    llm.script = [calls(call("book_appointment", **BOOKING), second)]
    assert "09:00" in (await caller.say("book two"))["reply"]
    await caller.say("yes")
    assert [a["startAt"] for a in backend.appointments.values()] == ["2027-01-05T03:30:00Z"]


async def test_model_claiming_success_books_nothing(
    caller: Caller, llm: Scripted, backend: FakeBackend
) -> None:
    llm.script = [Message(role="assistant", text="It is booked!"), Message(role="assistant", text="Yes")]
    assert (await caller.say("book"))["action"] is None
    assert (await caller.say("yes"))["action"] is None
    assert not backend.appointments


async def test_model_can_hand_off(caller: Caller, llm: Scripted) -> None:
    llm.script = [calls(call("hand_off_to_staff", reason="Billing question"))]
    assert (await caller.say("my bill is wrong"))["handoffReason"] == "Billing question"


async def test_refusal_empty_answer_and_endless_calls_are_handed_off(new_caller: Any, llm: Scripted) -> None:
    endless = [calls(call("find_doctors"))] * 8
    for script in ([Refused()], [Message(role="assistant")], endless):
        llm.script = list(script)
        assert (await new_caller().say("hello"))["handoff"]


async def test_history_is_append_only(caller: Caller, llm: Scripted) -> None:
    llm.script = [
        calls(call("find_doctors")),
        calls(call("book_appointment", **BOOKING)),
        Message(role="assistant", text="Which time then?"),
        Message(role="assistant", text="Fine"),
    ]
    await caller.say("book")
    await caller.say("hmm, maybe later")
    await caller.say("ok")
    for earlier, later in zip(llm.seen, llm.seen[1:], strict=False):
        assert later[: len(earlier)] == earlier
