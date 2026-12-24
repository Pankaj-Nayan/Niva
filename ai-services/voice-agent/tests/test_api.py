import asyncio
import uuid
from collections.abc import AsyncIterator, Callable
from typing import Any

import httpx
import pytest
import respx

from app.backend import Answer
from app.call import Call, CallIO
from app.config import Settings
from app.main import create_app
from tests.conftest import BACKEND, FakeIO, FakeSpeech, jwks, service_token

HOSPITAL = uuid.uuid4()


class FakeRooms:
    """Runs calls without LiveKit, on a fake line."""

    def __init__(self) -> None:
        self.started: list[tuple[str, str]] = []
        self.calls: list[Call] = []
        self.release = asyncio.Event()

    async def __call__(self, url: str, token: str, make_call: Callable[[CallIO], Call]) -> Any:
        self.started.append((url, token))
        self.calls.append(make_call(FakeIO()))
        await self.release.wait()
        return "hangup"


@pytest.fixture
def rooms() -> FakeRooms:
    return FakeRooms()


@pytest.fixture
async def client(rooms: FakeRooms) -> AsyncIterator[httpx.AsyncClient]:
    settings = Settings(backend_url=BACKEND, max_calls=2)
    app = create_app(settings, speech=FakeSpeech(live=False), runner=rooms)
    with respx.mock(assert_all_called=False) as mock:
        mock.get(f"{BACKEND}/.well-known/jwks.json").respond(200, json=jwks())
        mock.route(host="test").pass_through()
        async with app.router.lifespan_context(app):
            transport = httpx.ASGITransport(app=app)
            async with httpx.AsyncClient(transport=transport, base_url="http://test") as http:
                yield http
    rooms.release.set()


def body(session: uuid.UUID, **overrides: Any) -> dict[str, Any]:
    return {
        "room": f"call-{session}",
        "livekitUrl": "ws://livekit:7880",
        "agentToken": "agent-jwt",
        "patientToken": "patient-jwt",
        "language": "kn",
        "maxSeconds": 900,
    } | overrides


def auth(session: uuid.UUID, **claims: object) -> dict[str, str]:
    return {"Authorization": f"Bearer {service_token(HOSPITAL, session, **claims)}"}


async def test_starts_a_call(client: httpx.AsyncClient, rooms: FakeRooms) -> None:
    session = uuid.uuid4()
    response = await client.post("/v1/calls", json=body(session), headers=auth(session))
    assert response.status_code == 202
    assert response.json() == {"simulatedSpeech": True}
    await asyncio.sleep(0.05)
    assert rooms.started == [("ws://livekit:7880", "agent-jwt")]


async def test_one_call_per_conversation_and_a_limit_overall(client: httpx.AsyncClient) -> None:
    first, second, third = uuid.uuid4(), uuid.uuid4(), uuid.uuid4()
    assert (await client.post("/v1/calls", json=body(first), headers=auth(first))).status_code == 202
    assert (await client.post("/v1/calls", json=body(first), headers=auth(first))).status_code == 409
    assert (await client.post("/v1/calls", json=body(second), headers=auth(second))).status_code == 202
    busy = await client.post("/v1/calls", json=body(third), headers=auth(third))
    assert busy.status_code == 503


async def test_a_finished_call_frees_its_line(client: httpx.AsyncClient, rooms: FakeRooms) -> None:
    session = uuid.uuid4()
    assert (await client.post("/v1/calls", json=body(session), headers=auth(session))).status_code == 202
    rooms.release.set()
    await asyncio.sleep(0.05)
    assert (await client.post("/v1/calls", json=body(session), headers=auth(session))).status_code == 202


async def test_the_room_must_be_the_conversations(client: httpx.AsyncClient) -> None:
    session = uuid.uuid4()
    response = await client.post(
        "/v1/calls", json=body(session, room=f"call-{uuid.uuid4()}"), headers=auth(session)
    )
    assert response.status_code == 403


@pytest.mark.parametrize(
    "claims",
    [{"aud": ["niva-ai"]}, {"scope": "receptionist-chat"}, {"iss": "someone"}, {"exp": 1}],
)
async def test_rejects_other_tokens(client: httpx.AsyncClient, claims: dict[str, object]) -> None:
    session = uuid.uuid4()
    response = await client.post("/v1/calls", json=body(session), headers=auth(session, **claims))
    assert response.status_code == 401


async def test_needs_a_token_and_hides_rejected_values(client: httpx.AsyncClient) -> None:
    session = uuid.uuid4()
    assert (await client.post("/v1/calls", json=body(session))).status_code == 401
    response = await client.post(
        "/v1/calls", json=body(session, maxSeconds=5, agentToken=["secret-value"]), headers=auth(session)
    )
    assert response.status_code == 400
    assert "secret-value" not in response.text
    assert response.json()["detail"] == "Invalid: agentToken, maxSeconds"


async def test_speaks_for_the_caller_with_the_patient_token(
    client: httpx.AsyncClient, rooms: FakeRooms
) -> None:
    session = uuid.uuid4()
    with respx.mock(assert_all_called=False) as mock:
        route = mock.post(f"{BACKEND}/api/v1/patient-chat/messages").respond(
            200, json={"reply": "Hi", "awaitingConfirmation": False, "status": "ACTIVE", "emergency": False}
        )
        mock.route(host="test").pass_through()
        await client.post("/v1/calls", json=body(session), headers=auth(session))
        await asyncio.sleep(0.05)
        answer = await rooms.calls[0]._chat.send("Hello")
    assert answer == Answer("Hi", False, "ACTIVE", False)
    assert route.calls.last.request.headers["Authorization"] == "Bearer patient-jwt"


async def test_health(client: httpx.AsyncClient) -> None:
    assert (await client.get("/health")).json() == {"status": "UP", "speech": "mock"}


def test_prod_needs_a_speech_provider() -> None:
    with pytest.raises(ValueError, match="mock speech"):
        Settings(environment="prod")
    with pytest.raises(ValueError, match="SARVAM_API_KEY"):
        Settings(speech_provider="sarvam")
    assert (
        Settings(environment="prod", speech_provider="sarvam", sarvam_api_key="k").speech_provider == "sarvam"
    )
