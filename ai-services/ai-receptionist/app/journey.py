"""Where a conversation is, and which changes the model may propose from there.

The model proposes; this decides. A refusal says why and what to do instead, so that the model can
correct itself in the same turn. The facts a change rests on must have come from a tool or from the
caller in this conversation, not from the model's memory or imagination.
"""

import unicodedata
from datetime import UTC, datetime
from enum import StrEnum
from uuid import UUID

from pydantic import BaseModel

from app.llm.base import Message


class Stage(StrEnum):
    TALKING = "TALKING"
    CHOOSING_TIME = "CHOOSING_TIME"  # free times were looked up
    CONFIRMING = "CONFIRMING"  # the caller was asked to confirm a change
    HANDED_OFF = "HANDED_OFF"  # staff take over; nothing is done any more


class Refusal(BaseModel):
    code: str
    reason: str

    def __str__(self) -> str:
        return f"Refused ({self.code}): {self.reason}"


_CHANGES = frozenset({"book_appointment", "reschedule_appointment", "cancel_appointment"})
_NEED_PHONE = _CHANGES | {"find_appointments"}
_PHONE_DIGITS = 10  # an Indian mobile number without the country code


class Journey(BaseModel):
    stage: Stage = Stage.TALKING
    offered: set[str] = set()
    """Start times returned by get_slots, in UTC."""
    found: set[UUID] = set()
    """Appointments returned by find_appointments."""

    def refuse(
        self, tool: str, arguments: BaseModel, history: list[Message], phone_verified: bool
    ) -> Refusal | None:
        if self.stage is Stage.HANDED_OFF:
            return Refusal(
                code="HANDED_OFF", reason="Staff have taken over this conversation. Don't call tools."
            )
        if tool in _CHANGES and self.stage is Stage.CONFIRMING:
            return Refusal(
                code="AWAITING_CONFIRMATION", reason="The caller has not answered the last question yet."
            )
        phone = getattr(arguments, "phone", None)
        if tool in _NEED_PHONE and not phone_verified and phone and not _given_by_caller(phone, history):
            return Refusal(
                code="PHONE_NOT_FROM_CALLER",
                reason="The caller has not given this phone number. Ask them for it and use it as they "
                "wrote it.",
            )
        appointment = getattr(arguments, "appointment_id", None)
        if tool in {"reschedule_appointment", "cancel_appointment"} and appointment not in self.found:
            return Refusal(
                code="NOT_LOOKED_UP",
                reason="This appointment was not found with find_appointments in this conversation. "
                "Look it up first.",
            )
        start = getattr(arguments, "start_at", None) or getattr(arguments, "new_start_at", None)
        if tool in {"book_appointment", "reschedule_appointment"} and _utc(start) not in self.offered:
            return Refusal(
                code="NOT_OFFERED",
                reason="This time was not returned by get_slots in this conversation. "
                "Call get_slots and let the caller choose one of the times.",
            )
        return None

    def saw_slots(self, starts: list[datetime]) -> None:
        self.offered |= {_utc(start) for start in starts}
        if self.stage is Stage.TALKING:
            self.stage = Stage.CHOOSING_TIME

    def saw_appointments(self, ids: list[UUID]) -> None:
        self.found |= set(ids)

    def asked_to_confirm(self) -> None:
        self.stage = Stage.CONFIRMING

    def finished(self, changed: bool) -> None:
        """After the caller answered. A change makes earlier lookups stale."""
        self.stage = Stage.TALKING
        if changed:
            self.offered.clear()
            self.found.clear()

    def handed_off(self) -> None:
        self.stage = Stage.HANDED_OFF


def caller_texts(history: list[Message]) -> list[str]:
    """What the caller wrote, without the notes this service adds to their messages."""
    texts = []
    for message in history:
        if message.role == "user" and not message.text.startswith("[System note"):
            texts.append(message.text.split("\n\n[System note:")[0])
    return texts


def _given_by_caller(phone: str, history: list[Message]) -> bool:
    wanted = _digits(phone)[-_PHONE_DIGITS:]
    return bool(wanted) and any(wanted in _digits(text) for text in caller_texts(history))


def _digits(text: str) -> str:
    """In any script: Devanagari and Kannada digits count as well."""
    return "".join(str(unicodedata.digit(c)) for c in text if c.isdigit())


def _utc(value: datetime | None) -> str:
    return value.astimezone(UTC).isoformat() if value is not None else ""
