import json
import time
import uuid
from collections.abc import AsyncIterator, Callable
from dataclasses import dataclass, field
from datetime import datetime, timedelta
from typing import Any

import httpx
import jwt
import pytest
import respx
from cryptography.hazmat.primitives.asymmetric import rsa
from fakeredis import FakeAsyncRedis

from app.config import Settings
from app.llm.base import LlmProvider, Message, Tool, ToolCall
from app.llm.mock_provider import MockProvider
from app.main import create_app

BACKEND = "http://backend.test"
DOCTOR = "11111111-1111-1111-1111-111111111111"
KEY = rsa.generate_private_key(public_exponent=65537, key_size=2048)


def service_token(
    hospital: uuid.UUID,
    session: uuid.UUID,
    key: rsa.RSAPrivateKey = KEY,
    kid: str = "k1",
    **overrides: object,
) -> str:
    now = int(time.time())
    claims = {
        "iss": "niva-backend",
        "aud": ["niva-ai"],
        "sub": "niva-backend",
        "iat": now,
        "exp": now + 180,
        "scope": "receptionist-chat",
        "hospital_id": str(hospital),
        "session_id": str(session),
    } | overrides
    return jwt.encode(claims, key, algorithm="RS256", headers={"kid": kid})


@dataclass
class FakeBackend:
    """Behaves like the backend's tool API for one hospital with one doctor."""

    appointments: dict[str, dict] = field(default_factory=dict)
    booked_by_key: dict[str, str] = field(default_factory=dict)
    patients: dict[str, str] = field(default_factory=dict)
    family: dict[str, list[dict]] = field(default_factory=dict)  # phone -> members it reaches
    documents: dict[str, tuple[str, str]] = field(default_factory=dict)  # id -> title, text
    callbacks: list[str] = field(default_factory=list)
    requests: list[httpx.Request] = field(default_factory=list)
    # Path suffix -> responses or exceptions to use once each instead of the normal behaviour
    faults: dict[str, list[httpx.Response | Exception]] = field(default_factory=dict)

    def calls(self, suffix: str) -> list[httpx.Request]:
        return [r for r in self.requests if r.url.path.endswith(suffix)]

    def slots(self) -> list[dict]:
        taken = {a["startAt"] for a in self.appointments.values() if a["status"] == "BOOKED"}
        starts = [f"2027-01-05T{hour:02}:30:00" for hour in (3, 4, 5, 6)]
        all_slots = [
            {
                "startAt": f"{s}Z",
                "localStart": (datetime.fromisoformat(s) + timedelta(hours=5, minutes=30)).isoformat(),
            }
            for s in starts
        ]
        return [s for s in all_slots if s["startAt"] not in taken]

    def handle(self, request: httpx.Request) -> httpx.Response:
        self.requests.append(request)
        path = request.url.path
        if path == "/.well-known/jwks.json":
            jwk = json.loads(jwt.algorithms.RSAAlgorithm.to_jwk(KEY.public_key()))
            return httpx.Response(200, json={"keys": [jwk | {"kid": "k1", "use": "sig", "alg": "RS256"}]})
        assert path.startswith("/api/v1/ai-tools/")
        assert request.headers["Authorization"] == "Bearer tool-token"
        for suffix, queued in self.faults.items():
            if path.endswith(suffix) and queued:
                fault = queued.pop(0)
                if isinstance(fault, Exception):
                    raise fault
                return fault
        body = json.loads(request.content) if request.content else {}
        match path.removeprefix("/api/v1/ai-tools/").split("/"):
            case ["hospital"]:
                return _ok({"name": "City Hospital", "timeZone": "Asia/Kolkata", "today": "2027-01-04"})
            case ["information"]:
                return _ok([{"id": i, "title": t, "topic": "OTHER"} for i, (t, _) in self.documents.items()])
            case ["information", document_id]:
                if document_id not in self.documents:
                    return problem(404, "Document not found")
                title, content = self.documents[document_id]
                return _ok({"id": document_id, "title": title, "content": content})
            case ["callbacks"]:
                self.callbacks.append(body["question"])
                return _ok({"id": str(uuid.uuid4())})
            case ["departments"]:
                return _ok([{"id": DOCTOR, "name": "Cardiology"}])
            case ["doctors"]:
                doctor = {"id": DOCTOR, "departmentId": DOCTOR, "name": "Dr. Rao", "specialization": "Heart"}
                return _ok([doctor])
            case ["doctors", _, "slots"]:
                return _ok(self.slots())
            case ["patients", "find-or-create"]:
                created = body["phone"] not in self.patients
                patient = self.patients.setdefault(body["phone"], str(uuid.uuid4()))
                return _ok({"id": patient, "created": created, "family": self.family.get(body["phone"], [])})
            case ["patients", "family"]:
                if body["phone"] not in self.patients:
                    return problem(400, "Nobody is registered with this number yet")
                assert body["consent"] is True
                member = {
                    "id": str(uuid.uuid4()),
                    "fullName": body["fullName"],
                    "relationship": body["relationship"],
                }
                self.family.setdefault(body["phone"], []).append(member)
                return _ok(member)
            case ["appointments", "search"]:
                patient = self.patients.get(body["phone"])
                found = [a for a in self.appointments.values() if a["patientId"] == patient]
                return _ok([a for a in found if a["status"] == "BOOKED"])
            case ["appointments"]:
                return self._book(body, request.headers["Idempotency-Key"])
            case ["appointments", appointment_id, action]:
                appointment = self.appointments[appointment_id]
                if action == "cancel":
                    appointment["status"] = "CANCELLED"
                else:
                    slot = next(s for s in self.slots() if s["startAt"] == body["startAt"])
                    appointment.update(slot)
                return _ok(appointment)
        raise AssertionError(path)

    def _book(self, body: dict, key: str) -> httpx.Response:
        if key not in self.booked_by_key:
            slot = next((s for s in self.slots() if s["startAt"] == body["startAt"]), None)
            if slot is None:
                return problem(409, "The slot is no longer available")
            appointment_id = str(uuid.uuid4())
            self.appointments[appointment_id] = {
                "id": appointment_id,
                "patientId": body["patientId"],
                "doctorId": DOCTOR,
                "doctorName": "Dr. Rao",
                "status": "BOOKED",
                **slot,
            }
            self.booked_by_key[key] = appointment_id
        return _ok(self.appointments[self.booked_by_key[key]])


def _ok(body: object) -> httpx.Response:
    return httpx.Response(200, json=body)


def problem(status: int, detail: str) -> httpx.Response:
    return httpx.Response(status, json={"title": "Problem", "status": status, "detail": detail})


class Scripted(LlmProvider):
    """Answers what the test put into its script, like a model that may break the rules."""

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


class Caller:
    """Talks to the service the way the backend does."""

    def __init__(self, client: httpx.AsyncClient, language: str = "en", phone: str | None = None) -> None:
        self.client = client
        self.phone = phone
        self.language = language
        self.hospital, self.session = uuid.uuid4(), uuid.uuid4()

    async def post(self, message: str, token: str | None = None, **headers: str) -> httpx.Response:
        bearer = token or service_token(self.hospital, self.session)
        return await self.client.post(
            "/v1/chat",
            json={
                "message": message,
                "language": self.language,
                "toolToken": "tool-token",
                "verifiedPhone": self.phone,
            },
            headers={"Authorization": f"Bearer {bearer}", **headers},
        )

    async def say(self, message: str) -> dict:
        response = await self.post(message)
        assert response.status_code == 200, response.text
        return response.json()


@pytest.fixture(autouse=True)
def no_retry_delay(monkeypatch: pytest.MonkeyPatch) -> None:
    monkeypatch.setattr("app.backend._RETRY_DELAYS", (0, 0))


@pytest.fixture
def backend() -> FakeBackend:
    return FakeBackend()


@pytest.fixture
def redis() -> FakeAsyncRedis:
    return FakeAsyncRedis()


@pytest.fixture
def llm() -> LlmProvider:
    return MockProvider()


@pytest.fixture
async def client(
    backend: FakeBackend, redis: FakeAsyncRedis, llm: LlmProvider
) -> AsyncIterator[httpx.AsyncClient]:
    app = create_app(Settings(backend_url=BACKEND, max_turns=12), llm=llm, redis=redis)
    with respx.mock(assert_all_called=False) as router:
        router.route(host="backend.test").mock(side_effect=backend.handle)
        async with (
            app.router.lifespan_context(app),
            httpx.AsyncClient(transport=httpx.ASGITransport(app), base_url="http://ai.test") as http,
        ):
            yield http


@pytest.fixture
def caller(client: httpx.AsyncClient) -> Caller:
    return Caller(client)


@pytest.fixture
def new_caller(client: httpx.AsyncClient) -> Callable[..., Caller]:
    return lambda language="en", phone=None: Caller(client, language, phone)
