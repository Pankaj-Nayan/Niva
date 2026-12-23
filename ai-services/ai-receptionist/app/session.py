"""Conversation state in Redis. It holds personal data, so it expires and is keyed by hospital."""

from collections.abc import AsyncIterator
from contextlib import asynccontextmanager, suppress
from datetime import datetime
from typing import Annotated, Literal
from uuid import UUID, uuid4

from pydantic import BaseModel, Field
from redis.asyncio import Redis
from redis.exceptions import LockError

from app.auth import Principal
from app.journey import Journey
from app.language import Intent, Language
from app.llm.base import Message
from app.urgency import Urgency


class SessionBusy(Exception):
    """Another message of the same conversation is being answered."""


class _Pending(BaseModel):
    """A change the caller was asked to confirm, with the facts shown to them."""

    id: UUID = Field(default_factory=uuid4)
    doctor: str
    local_time: datetime
    failures: int = 0


class PendingBooking(_Pending):
    kind: Literal[Intent.BOOK] = Intent.BOOK
    doctor_id: UUID
    start_at: datetime
    name: str
    phone: str
    reason: str | None
    relationship: str | None = None
    """Set for a family member reached through the caller's number."""


class PendingReschedule(_Pending):
    kind: Literal[Intent.RESCHEDULE] = Intent.RESCHEDULE
    appointment_id: UUID
    phone: str
    start_at: datetime
    old_local_time: datetime


class PendingCancel(_Pending):
    kind: Literal[Intent.CANCEL] = Intent.CANCEL
    appointment_id: UUID
    phone: str
    reason: str | None


Pending = Annotated[PendingBooking | PendingReschedule | PendingCancel, Field(discriminator="kind")]


class Session(BaseModel):
    system: str
    time_zone: str
    language: Language
    messages: list[Message] = []
    turns: int = 0
    intent: Intent = Intent.INFORMATION
    pending: Pending | None = None
    handed_off: str | None = None
    journey: Journey = Field(default_factory=Journey)
    urgency: Urgency = Urgency.NONE
    """Only rises."""
    urgency_signs: list[str] = []


class SessionStore:
    def __init__(self, redis: Redis, ttl_seconds: int, lock_seconds: float) -> None:
        self._redis = redis
        self._ttl = ttl_seconds
        self._lock_seconds = lock_seconds

    async def load(self, principal: Principal) -> Session | None:
        stored = await self._redis.get(self._key(principal))
        return Session.model_validate_json(stored) if stored else None

    async def save(self, principal: Principal, session: Session) -> None:
        await self._redis.set(self._key(principal), session.model_dump_json(), ex=self._ttl)

    @asynccontextmanager
    async def exclusive(self, principal: Principal) -> AsyncIterator[None]:
        lock = self._redis.lock(f"{self._key(principal)}:lock", timeout=self._lock_seconds, blocking=False)
        if not await lock.acquire():
            raise SessionBusy
        try:
            yield
        finally:
            with suppress(LockError):  # it expired
                await lock.release()

    async def ping(self) -> None:
        await self._redis.ping()

    @staticmethod
    def _key(principal: Principal) -> str:
        return f"ai-receptionist:{principal.hospital_id}:{principal.session_id}"
