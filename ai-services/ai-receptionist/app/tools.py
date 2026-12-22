"""The tools offered to the model. Looking things up runs at once; changes become a pending action."""

import json
from collections.abc import Sequence
from datetime import date, datetime
from typing import Annotated, Any
from uuid import UUID
from zoneinfo import ZoneInfo

from pydantic import AwareDatetime, BaseModel, ConfigDict, Field, StringConstraints, ValidationError

from app.backend import Appointment, BackendRejected, BackendTools, BackendUnavailable
from app.language import Language, format_time, say
from app.llm.base import PROPOSED, Tool, ToolCall, ToolResult
from app.session import PendingBooking, PendingCancel, PendingReschedule

Phone = Annotated[str, Field(min_length=5, max_length=30, description="As given by the caller")]
Name = Annotated[str, StringConstraints(strip_whitespace=True, min_length=2, max_length=100)]
Reason = Annotated[str | None, Field(max_length=200, description="In the caller's words, if given")]


class _Arguments(BaseModel):
    model_config = ConfigDict(extra="forbid")


class FindDepartments(_Arguments):
    """List the hospital's departments, optionally only those matching a word."""

    query: str | None = Field(default=None, max_length=100)


class FindDoctors(_Arguments):
    """List doctors, optionally of one department or matching a name or specialization."""

    department_id: UUID | None = None
    query: str | None = Field(default=None, max_length=100)


class GetSlots(_Arguments):
    """Free times of a doctor between two dates, both included, at most 31 days apart."""

    doctor_id: UUID
    from_date: date
    to_date: date


class FindAppointments(_Arguments):
    """Upcoming appointments booked with a phone number."""

    phone: Phone


class BookAppointment(_Arguments):
    """Book a free time for a patient. The system asks the caller to confirm first."""

    doctor_id: UUID
    start_at: AwareDatetime = Field(description="startAt of a time returned by get_slots")
    patient_name: Name
    phone: Phone
    reason: Reason = None


class RescheduleAppointment(_Arguments):
    """Move an appointment to another free time of the same doctor. The system asks to confirm first."""

    appointment_id: UUID
    phone: Phone
    new_start_at: AwareDatetime = Field(description="startAt of a time returned by get_slots")


class CancelAppointment(_Arguments):
    """Cancel an appointment. The system asks the caller to confirm first."""

    appointment_id: UUID
    phone: Phone
    reason: Reason = None


class HandOffToStaff(_Arguments):
    """End the automatic conversation and let a member of staff take over."""

    reason: str = Field(max_length=200, description="Short, for the staff, without personal data")


_TOOLS: dict[str, type[_Arguments]] = {
    "find_departments": FindDepartments,
    "find_doctors": FindDoctors,
    "get_slots": GetSlots,
    "find_appointments": FindAppointments,
    "book_appointment": BookAppointment,
    "reschedule_appointment": RescheduleAppointment,
    "cancel_appointment": CancelAppointment,
    "hand_off_to_staff": HandOffToStaff,
}


def _without_phone(schema: dict[str, Any]) -> dict[str, Any]:
    properties = {name: value for name, value in schema.get("properties", {}).items() if name != "phone"}
    required = [name for name in schema.get("required", []) if name != "phone"]
    return {**schema, "properties": properties, "required": required}


DEFINITIONS = [
    Tool(name=name, description=model.__doc__ or "", input_schema=model.model_json_schema())
    for name, model in _TOOLS.items()
]

# For callers whose number is verified: the model is never asked for one.
_WITHOUT_PHONE = [
    tool.model_copy(update={"input_schema": _without_phone(tool.input_schema)}) for tool in DEFINITIONS
]

Proposal = PendingBooking | PendingReschedule | PendingCancel


class Handoff(BaseModel):
    reason: str


class ToolBox:
    """With a verified phone number, that number is used whatever the model asks for."""

    def __init__(self, backend: BackendTools, time_zone: str, verified_phone: str | None = None) -> None:
        self.definitions = DEFINITIONS if verified_phone is None else _WITHOUT_PHONE
        self._verified_phone = verified_phone
        self._backend = backend
        self._zone = ZoneInfo(time_zone)

    async def run(self, call: ToolCall) -> tuple[ToolResult, Proposal | Handoff | None]:
        """Problems are reported to the model, which can correct itself or tell the caller."""
        try:
            model = _TOOLS.get(call.name)
            if model is None:
                raise BackendRejected("There is no such tool")
            arguments = call.arguments
            if self._verified_phone is not None and "phone" in model.model_fields:
                arguments = {**arguments, "phone": self._verified_phone}
            outcome = await self._run(model.model_validate(arguments))
        except ValidationError as e:
            problems = "; ".join(f"{'.'.join(map(str, p['loc']))}: {p['msg']}" for p in e.errors())
            return _result(call, f"Invalid arguments: {problems}", error=True), None
        except BackendRejected as e:
            return _result(call, str(e), error=True), None
        except BackendUnavailable:
            return _result(call, "The appointment system is not reachable right now", error=True), None
        if isinstance(outcome, BaseModel):
            return _result(call, PROPOSED), outcome
        return _result(call, json.dumps(outcome, ensure_ascii=False)), None

    async def _run(self, arguments: _Arguments) -> Proposal | Handoff | list[dict[str, Any]]:
        match arguments:
            case FindDepartments():
                return _dump(await self._backend.departments(arguments.query))
            case FindDoctors():
                return _dump(await self._backend.doctors(arguments.department_id, arguments.query))
            case GetSlots():
                return _dump(
                    await self._backend.slots(arguments.doctor_id, arguments.from_date, arguments.to_date)
                )
            case FindAppointments():
                return _dump(await self._backend.appointments(arguments.phone))
            case BookAppointment():
                return await self._propose_booking(arguments)
            case RescheduleAppointment():
                return await self._propose_reschedule(arguments)
            case CancelAppointment():
                appointment = await self._appointment(arguments.appointment_id, arguments.phone)
                return PendingCancel(
                    doctor=appointment.doctor_name,
                    local_time=appointment.local_start,
                    appointment_id=appointment.id,
                    phone=arguments.phone,
                    reason=arguments.reason,
                )
            case HandOffToStaff():
                return Handoff(reason=arguments.reason)
        raise AssertionError("unreachable")

    # The facts the caller confirms are read from the backend, never taken from the model.

    async def _propose_booking(self, arguments: BookAppointment) -> PendingBooking:
        doctors = {d.id: d for d in await self._backend.doctors()}
        if arguments.doctor_id not in doctors:
            raise BackendRejected("There is no such doctor")
        return PendingBooking(
            doctor=doctors[arguments.doctor_id].name,
            local_time=await self._free_time(arguments.doctor_id, arguments.start_at),
            doctor_id=arguments.doctor_id,
            start_at=arguments.start_at,
            name=arguments.patient_name,
            phone=arguments.phone,
            reason=arguments.reason,
        )

    async def _propose_reschedule(self, arguments: RescheduleAppointment) -> PendingReschedule:
        appointment = await self._appointment(arguments.appointment_id, arguments.phone)
        return PendingReschedule(
            doctor=appointment.doctor_name,
            local_time=await self._free_time(appointment.doctor_id, arguments.new_start_at),
            appointment_id=appointment.id,
            phone=arguments.phone,
            start_at=arguments.new_start_at,
            old_local_time=appointment.local_start,
        )

    async def _appointment(self, appointment_id: UUID, phone: str) -> Appointment:
        for appointment in await self._backend.appointments(phone):
            if appointment.id == appointment_id:
                return appointment
        raise BackendRejected("No such upcoming appointment was booked with this phone number")

    async def _free_time(self, doctor_id: UUID, start_at: datetime) -> datetime:
        day = start_at.astimezone(self._zone).date()
        for slot in await self._backend.slots(doctor_id, day, day):
            if slot.start_at == start_at:
                return slot.local_start
        raise BackendRejected("This time is not free. Use get_slots to find another one")


def confirmation_question(pending: Proposal, language: Language) -> str:
    values = {"doctor": pending.doctor, "time": format_time(pending.local_time, language)}
    match pending:
        case PendingBooking():
            return say("confirm_book", language, name=pending.name, phone=pending.phone, **values)
        case PendingReschedule():
            old_time = format_time(pending.old_local_time, language)
            return say("confirm_reschedule", language, old_time=old_time, **values)
        case PendingCancel():
            return say("confirm_cancel", language, **values)


def _dump(items: Sequence[BaseModel]) -> list[dict[str, Any]]:
    return [item.model_dump(mode="json", by_alias=True, exclude_none=True) for item in items]


def _result(call: ToolCall, content: str, error: bool = False) -> ToolResult:
    return ToolResult(call_id=call.id, name=call.name, content=content, is_error=error)
