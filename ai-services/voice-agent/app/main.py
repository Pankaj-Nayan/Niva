"""The voice agent: the backend asks it to join a call's room, and it talks with the caller there."""

import asyncio
import logging
from collections.abc import AsyncIterator, Awaitable, Callable
from contextlib import asynccontextmanager
from typing import Annotated, Any
from uuid import UUID

import httpx
from fastapi import Depends, FastAPI, Request, Response
from fastapi.exceptions import RequestValidationError
from fastapi.responses import JSONResponse
from fastapi.security import HTTPAuthorizationCredentials, HTTPBearer
from pydantic import BaseModel, ConfigDict, Field, SecretStr
from pydantic.alias_generators import to_camel

from app.auth import InvalidToken, KeysUnavailable, Principal, TokenVerifier
from app.backend import PatientChat
from app.call import Call, CallIO, Limits, PhraseCache
from app.config import Settings
from app.observability import CORRELATION_HEADER, accept_correlation_id, configure_logging, correlation_id
from app.speech import Language, MockSpeech, SarvamSpeech, Speech

log = logging.getLogger(__name__)

Runner = Callable[[str, str, Callable[[CallIO], Call]], Awaitable[Any]]


class _Dto(BaseModel):
    model_config = ConfigDict(alias_generator=to_camel, validate_by_name=True, validate_by_alias=True)


class CallRequest(_Dto):
    room: str = Field(max_length=100)
    livekit_url: str = Field(max_length=500, description="Where this service reaches LiveKit")
    agent_token: SecretStr = Field(description="Lets this service join the room")
    patient_token: SecretStr = Field(description="Lets this service speak for the caller in the conversation")
    language: Language
    max_seconds: int = Field(ge=60, le=3600)


class CallStarted(_Dto):
    simulated_speech: bool = Field(
        description="No speech provider is set: the caller types, the voice is a tone"
    )


class Problem(Exception):
    def __init__(self, status: int, title: str, detail: str) -> None:
        self.status, self.title, self.detail = status, title, detail


def _problem(status: int, title: str, detail: str) -> JSONResponse:
    body = {"type": "about:blank", "title": title, "status": status, "detail": detail}
    headers = {"WWW-Authenticate": "Bearer"} if status == 401 else None
    return JSONResponse(body, status, headers, media_type="application/problem+json")


def create_speech(config: Settings, http: httpx.AsyncClient) -> Speech:
    if config.speech_provider == "sarvam" and config.sarvam_api_key is not None:
        return SarvamSpeech(
            http,
            config.sarvam_api_key.get_secret_value(),
            stt_model=config.sarvam_stt_model,
            tts_model=config.sarvam_tts_model,
            speaker=config.sarvam_speaker,
        )
    return MockSpeech()


async def _livekit_runner(
    config: Settings,
) -> Runner:
    from app.room import connect_call  # LiveKit's native library is loaded only when calls run

    async def run(url: str, token: str, make_call: Callable[[CallIO], Call]) -> Any:
        return await connect_call(
            url,
            token,
            make_call,
            connect_timeout=config.connect_timeout_seconds,
            join_timeout=config.join_timeout_seconds,
        )

    return run


def create_app(
    settings: Settings | None = None, speech: Speech | None = None, runner: Runner | None = None
) -> FastAPI:
    config = settings or Settings()
    configure_logging()

    @asynccontextmanager
    async def lifespan(app: FastAPI) -> AsyncIterator[None]:
        backend_timeout = httpx.Timeout(10, connect=3)
        speech_timeout = httpx.Timeout(config.speech_timeout_seconds, connect=3)
        async with (
            httpx.AsyncClient(base_url=config.backend_url, timeout=backend_timeout) as backend,
            httpx.AsyncClient(base_url=config.sarvam_url, timeout=speech_timeout) as provider,
        ):
            app.state.backend = backend
            app.state.verifier = TokenVerifier(backend, config.jwt_issuer)
            app.state.speech = speech or create_speech(config, provider)
            app.state.phrases = PhraseCache()
            app.state.runner = runner or await _livekit_runner(config)
            app.state.calls = {}
            log.info("started with speech provider %s", config.speech_provider)
            yield
            calls: dict[UUID, asyncio.Task[Any]] = app.state.calls
            for task in calls.values():
                task.cancel()
            await asyncio.gather(*calls.values(), return_exceptions=True)

    app = FastAPI(
        title="Niva voice agent",
        version="1",
        lifespan=lifespan,
        docs_url="/docs" if config.environment == "dev" else None,
        redoc_url=None,
        openapi_url="/openapi.json" if config.environment == "dev" else None,
    )

    @app.middleware("http")
    async def correlate(request: Request, call_next: Callable[[Request], Awaitable[Response]]) -> Response:
        current = accept_correlation_id(request.headers.get(CORRELATION_HEADER))
        reset = correlation_id.set(current)
        try:
            response = await call_next(request)
        except Exception:
            log.exception("unexpected error")
            response = _problem(500, "Internal Server Error", "An unexpected error occurred")
        finally:
            correlation_id.reset(reset)
        response.headers[CORRELATION_HEADER] = current
        return response

    @app.exception_handler(Problem)
    async def on_problem(_: Request, e: Problem) -> JSONResponse:
        return _problem(e.status, e.title, e.detail)

    @app.exception_handler(RequestValidationError)
    async def on_invalid(_: Request, e: RequestValidationError) -> JSONResponse:
        # Without the rejected values: they can be tokens.
        fields = ", ".join(sorted({str(error["loc"][-1]) for error in e.errors()}))
        return _problem(400, "Bad Request", f"Invalid: {fields}")

    async def principal(
        request: Request,
        credentials: Annotated[HTTPAuthorizationCredentials | None, Depends(HTTPBearer(auto_error=False))],
    ) -> Principal:
        if credentials is None:
            raise Problem(401, "Unauthorized", "A service token is required")
        verifier: TokenVerifier = request.app.state.verifier
        try:
            return await verifier.verify(credentials.credentials)
        except InvalidToken:
            raise Problem(401, "Unauthorized", "The service token is invalid") from None
        except KeysUnavailable:
            raise Problem(503, "Service Unavailable", "Tokens can't be verified right now") from None

    @app.get("/health")
    async def health() -> dict[str, str]:
        """Liveness, and which speech provider listens and speaks; never a key."""
        return {"status": "UP", "speech": config.speech_provider}

    @app.post("/v1/calls", status_code=202)
    async def start_call(
        body: CallRequest, request: Request, caller: Annotated[Principal, Depends(principal)]
    ) -> CallStarted:
        if body.room != f"call-{caller.session_id}":
            raise Problem(403, "Forbidden", "The token is for another conversation")
        calls: dict[UUID, asyncio.Task[Any]] = request.app.state.calls
        if caller.session_id in calls:
            raise Problem(409, "Conflict", "This conversation is already in a call")
        if len(calls) >= config.max_calls:
            raise Problem(503, "Service Unavailable", "All lines are busy. Try again in a few minutes.")
        state = request.app.state
        selected: Speech = state.speech
        chat = PatientChat(state.backend, body.patient_token.get_secret_value(), config.turn_timeout_seconds)
        limits = Limits(
            max_seconds=body.max_seconds,
            silence_seconds=config.silence_timeout_seconds,
            holding_after_seconds=config.holding_after_seconds,
            speech_timeout_seconds=config.speech_timeout_seconds,
        )

        def make_call(io: CallIO) -> Call:
            return Call(io, selected, chat, body.language, limits, state.phrases)

        async def run() -> None:
            try:
                ended = await asyncio.wait_for(
                    state.runner(body.livekit_url, body.agent_token.get_secret_value(), make_call),
                    body.max_seconds + 120,
                )
                log.info("call ended: %s", ended)
            except asyncio.CancelledError:
                raise
            except Exception as e:  # a call must never take the service down
                log.warning("call failed: %s", type(e).__name__)
            finally:
                calls.pop(caller.session_id, None)

        calls[caller.session_id] = asyncio.ensure_future(run())
        log.info("call started")
        return CallStarted(simulated_speech=not selected.live)

    return app
