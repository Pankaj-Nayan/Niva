"""Client for the backend's AI tool API, the only way this service reads or changes hospital data."""

import asyncio
import logging
from datetime import date, datetime
from typing import Any
from uuid import UUID

import httpx
from pydantic import BaseModel, ConfigDict, TypeAdapter
from pydantic.alias_generators import to_camel

from app.observability import CORRELATION_HEADER, correlation_id

log = logging.getLogger(__name__)

_RETRY_STATUS = {502, 503, 504}
_RETRY_DELAYS = (0.2, 0.8)


class BackendRejected(Exception):
    """The backend refused the request. The message is safe to show to the model."""


class BackendUnavailable(Exception):
    """No usable answer. A change may or may not have happened."""


class _Dto(BaseModel):
    model_config = ConfigDict(alias_generator=to_camel, validate_by_name=True, validate_by_alias=True)


class Hospital(_Dto):
    name: str
    time_zone: str
    today: date


class Department(_Dto):
    id: UUID
    name: str
    description: str | None = None


class Doctor(_Dto):
    id: UUID
    department_id: UUID
    name: str
    specialization: str | None = None


class Slot(_Dto):
    start_at: datetime
    local_start: datetime


class FamilyMember(_Dto):
    id: UUID
    full_name: str
    relationship: str


class Patient(_Dto):
    id: UUID
    created: bool
    family: list[FamilyMember] = []

    def member_named(self, name: str) -> UUID | None:
        """A family member the number reaches, by the name the caller gave."""
        wanted = " ".join(name.casefold().split())
        for member in self.family:
            if " ".join(member.full_name.casefold().split()) == wanted:
                return member.id
        return None


class Appointment(_Dto):
    id: UUID
    patient_id: UUID | None = None
    doctor_id: UUID
    doctor_name: str
    start_at: datetime
    local_start: datetime
    status: str


class InformationTitle(_Dto):
    id: UUID
    title: str
    topic: str


class Information(_Dto):
    id: UUID
    title: str
    content: str


class BackendTools:
    """The tool API as seen by one conversation turn."""

    def __init__(self, http: httpx.AsyncClient, token: str) -> None:
        self._http = http
        self._token = token

    async def hospital(self) -> Hospital:
        return Hospital.model_validate(await self._call("GET", "/hospital"))

    async def information(self) -> list[InformationTitle]:
        return TypeAdapter(list[InformationTitle]).validate_python(await self._call("GET", "/information"))

    async def information_text(self, document_id: UUID) -> Information:
        return Information.model_validate(await self._call("GET", f"/information/{document_id}"))

    async def request_callback(self, question: str) -> None:
        """Repeating it doesn't create another task."""
        await self._call("POST", "/callbacks", json={"question": question})

    async def departments(self, query: str | None) -> list[Department]:
        found = await self._call("GET", "/departments", params=_present(query=query))
        return TypeAdapter(list[Department]).validate_python(found)

    async def doctors(self, department_id: UUID | None = None, query: str | None = None) -> list[Doctor]:
        params = _present(departmentId=department_id, query=query)
        return TypeAdapter(list[Doctor]).validate_python(await self._call("GET", "/doctors", params=params))

    async def slots(self, doctor_id: UUID, start: date, end: date) -> list[Slot]:
        params = {"from": start.isoformat(), "to": end.isoformat()}
        found = await self._call("GET", f"/doctors/{doctor_id}/slots", params=params)
        return TypeAdapter(list[Slot]).validate_python(found)

    async def appointments(self, phone: str) -> list[Appointment]:
        found = await self._call("POST", "/appointments/search", json={"phone": phone})
        return TypeAdapter(list[Appointment]).validate_python(found)

    async def find_or_create_patient(self, full_name: str, phone: str) -> Patient:
        body = {"fullName": full_name, "phone": phone}
        return Patient.model_validate(await self._call("POST", "/patients/find-or-create", json=body))

    async def add_family_member(self, phone: str, full_name: str, relationship: str) -> FamilyMember:
        """Only after the caller agreed that the family member is reached through their number."""
        body = {"phone": phone, "fullName": full_name, "relationship": relationship, "consent": True}
        return FamilyMember.model_validate(await self._call("POST", "/patients/family", json=body))

    async def book(
        self, patient_id: UUID, doctor_id: UUID, start_at: datetime, reason: str | None, idempotency_key: str
    ) -> Appointment:
        body = {
            "patientId": str(patient_id),
            "doctorId": str(doctor_id),
            "startAt": _instant(start_at),
            "reason": reason,
        }
        headers = {"Idempotency-Key": idempotency_key}
        return Appointment.model_validate(
            await self._call("POST", "/appointments", json=body, headers=headers)
        )

    # Moving to the time it already has, and cancelling a cancelled appointment, give the same answer
    # again, so both are repeated when an answer got lost.

    async def reschedule(self, appointment_id: UUID, phone: str, start_at: datetime) -> Appointment:
        body = {"phone": phone, "startAt": _instant(start_at)}
        path = f"/appointments/{appointment_id}/reschedule"
        return Appointment.model_validate(await self._call("POST", path, json=body))

    async def cancel(self, appointment_id: UUID, phone: str, reason: str | None) -> Appointment:
        body = {"phone": phone, "reason": reason}
        path = f"/appointments/{appointment_id}/cancel"
        return Appointment.model_validate(await self._call("POST", path, json=body))

    async def _call(
        self,
        method: str,
        path: str,
        *,
        params: dict[str, str] | None = None,
        json: dict[str, Any] | None = None,
        headers: dict[str, str] | None = None,
    ) -> Any:
        """Retries briefly. Every tool can be repeated: booking carries an idempotency key."""
        all_headers = {"Authorization": f"Bearer {self._token}", **(headers or {})}
        if (current := correlation_id.get()) is not None:
            all_headers[CORRELATION_HEADER] = current
        for delay in (*_RETRY_DELAYS, None):
            try:
                response = await self._http.request(
                    method, f"/api/v1/ai-tools{path}", params=params, json=json, headers=all_headers
                )
            except httpx.TransportError as e:
                may_retry = True
                failure = type(e).__name__
            else:
                if response.is_success:
                    return response.json()
                if response.status_code in (400, 404, 409, 422):
                    raise BackendRejected(_detail(response))
                may_retry = response.status_code in _RETRY_STATUS
                failure = f"status {response.status_code}"
            if delay is None or not may_retry:
                log.warning("tool call %s %s failed: %s", method, path.split("/")[1], failure)
                raise BackendUnavailable(failure)
            await asyncio.sleep(delay)
        raise AssertionError("unreachable")


def _present(**values: object) -> dict[str, str]:
    return {name: str(value) for name, value in values.items() if value is not None}


def _instant(value: datetime) -> str:
    return value.isoformat().replace("+00:00", "Z")


def _detail(response: httpx.Response) -> str:
    try:
        problem = response.json()
        errors = [f"{name} {message}" for name, message in (problem.get("errors") or {}).items()]
        return "; ".join([str(problem.get("detail") or "The request was refused"), *errors])
    except (ValueError, AttributeError):
        return "The request was refused"
