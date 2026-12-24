import asyncio
import uuid
from collections.abc import Callable

import httpx
import pytest
from conftest import Caller, FakeBackend, service_token
from cryptography.hazmat.primitives.asymmetric import rsa
from fakeredis import FakeAsyncRedis
from pydantic import ValidationError

from app.config import Settings
from app.llm.base import LlmProvider, Message, ProviderUnavailable, Tool


@pytest.mark.parametrize(
    "overrides",
    [
        {"aud": ["niva-api"]},
        {"aud": ["niva-ai-tools"]},
        {"iss": "someone-else"},
        {"scope": "ai-tools"},
        {"exp": 1},
        {"hospital_id": "x"},
        {"session_id": None},
        {"kid": "unknown"},
        {"key": rsa.generate_private_key(public_exponent=65537, key_size=2048)},
    ],
)
async def test_other_tokens_are_rejected(caller: Caller, overrides: dict) -> None:
    response = await caller.post("hi", token=service_token(caller.hospital, caller.session, **overrides))
    assert response.status_code == 401
    assert response.headers["content-type"] == "application/problem+json"


async def test_garbage_and_missing_tokens_are_rejected(client: httpx.AsyncClient, caller: Caller) -> None:
    assert (await caller.post("hi", token="not-a-token")).status_code == 401
    body = {"message": "hi", "toolToken": "t"}
    assert (await client.post("/v1/chat", json=body)).status_code == 401


async def test_unknown_keys_do_not_flood_the_backend(caller: Caller, backend: FakeBackend) -> None:
    for i in range(5):
        await caller.post("hi", token=service_token(caller.hospital, caller.session, kid=f"other-{i}"))
    assert len(backend.calls("jwks.json")) == 1


async def test_sessions_are_separated_by_hospital(new_caller: Callable[..., Caller]) -> None:
    first, second = new_caller(), new_caller()
    second.session = first.session
    await first.say("cancel my appointment")
    assert "What would you like to do?" in (await second.say("9123456789"))["reply"]


async def test_session_expires(caller: Caller, redis: FakeAsyncRedis) -> None:
    await caller.say("hello")
    ttl = await redis.ttl(f"ai-receptionist:{caller.hospital}:{caller.session}")
    assert 3500 < ttl <= 3600


async def test_correlation_id_reaches_the_backend(caller: Caller, backend: FakeBackend) -> None:
    response = await caller.post("hello", **{"X-Correlation-Id": "abc-12345678"})
    assert response.headers["X-Correlation-Id"] == "abc-12345678"
    assert backend.calls("/hospital")[0].headers["X-Correlation-Id"] == "abc-12345678"
    replaced = await caller.post("hello", **{"X-Correlation-Id": "bad id"})
    assert uuid.UUID(replaced.headers["X-Correlation-Id"])


async def test_invalid_request_does_not_echo_values(client: httpx.AsyncClient, caller: Caller) -> None:
    response = await caller.post("secret " * 300)
    assert response.status_code == 400
    assert response.json()["detail"] == "Invalid: message"


async def test_backend_down_at_start_is_503(caller: Caller, backend: FakeBackend) -> None:
    backend.faults["/hospital"] = [httpx.ConnectError("down")] * 3
    assert (await caller.post("hi")).status_code == 503
    assert (await caller.post("hi")).status_code == 200


async def test_health_and_readiness(client: httpx.AsyncClient) -> None:
    assert (await client.get("/health")).json() == {"status": "UP", "llm": "mock"}
    assert (await client.get("/ready")).status_code == 200


def test_prod_refuses_the_mock_provider() -> None:
    with pytest.raises(ValidationError):
        Settings(environment="prod")
    with pytest.raises(ValidationError):
        Settings(llm_provider="openai")


class SlowOrBroken(LlmProvider):
    def __init__(self) -> None:
        self.broken = False
        self.release = asyncio.Event()
        self.started = asyncio.Event()

    async def complete(self, system: str, messages: list[Message], tools: list[Tool]) -> Message:
        if self.broken:
            raise ProviderUnavailable("down")
        self.started.set()
        await self.release.wait()
        return Message(role="assistant", text=f"{len(messages)} message(s)")

    async def close(self) -> None:
        pass


class TestWithUnreliableModel:
    @pytest.fixture
    def llm(self) -> SlowOrBroken:
        return SlowOrBroken()

    async def test_only_one_message_at_a_time(self, caller: Caller, llm: SlowOrBroken) -> None:
        first = asyncio.create_task(caller.post("one"))
        async with asyncio.timeout(5):
            await llm.started.wait()
        assert (await caller.post("two")).status_code == 409
        llm.release.set()
        assert (await first).status_code == 200
        assert (await caller.post("three")).status_code == 200

    async def test_failed_turn_leaves_no_trace(self, caller: Caller, llm: SlowOrBroken) -> None:
        llm.broken = True
        assert (await caller.post("hello")).status_code == 503
        llm.broken = False
        llm.release.set()
        assert (await caller.say("hello"))["reply"] == "1 message(s)"
