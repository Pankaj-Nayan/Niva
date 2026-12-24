import asyncio
import logging
from collections.abc import AsyncIterator, Awaitable, Callable
from contextlib import asynccontextmanager
from typing import Annotated
from uuid import UUID

import httpx
from fastapi import Depends, FastAPI, Request, Response
from fastapi.exceptions import RequestValidationError
from fastapi.responses import JSONResponse
from fastapi.security import HTTPAuthorizationCredentials, HTTPBearer
from pydantic import BaseModel, ConfigDict, Field, SecretStr, StringConstraints
from pydantic.alias_generators import to_camel
from redis.asyncio import Redis
from redis.exceptions import RedisError

from app.auth import InvalidToken, KeysUnavailable, Principal, TokenVerifier
from app.backend import BackendRejected, BackendTools, BackendUnavailable
from app.config import Settings
from app.conversation import Conversation, start_session
from app.language import Intent, Language
from app.llm import create_provider
from app.llm.base import LlmProvider, ProviderUnavailable
from app.observability import CORRELATION_HEADER, accept_correlation_id, configure_logging, correlation_id
from app.session import SessionBusy, SessionStore
from app.urgency import Urgency

log = logging.getLogger(__name__)


class _Dto(BaseModel):
    model_config = ConfigDict(alias_generator=to_camel, validate_by_name=True, validate_by_alias=True)


class ChatRequest(_Dto):
    message: Annotated[str, StringConstraints(strip_whitespace=True, min_length=1, max_length=1000)]
    language: Language = Field(Language.ENGLISH, description="Used when the conversation starts")
    tool_token: SecretStr = Field(description="Lets this service use the backend's tools for this turn")
    verified_phone: SecretStr | None = Field(
        None, description="The caller proved to have this number. Every tool then uses it and no other"
    )


class ChatAction(_Dto):
    type: Intent
    appointment_id: UUID


class ChatSource(_Dto):
    title: str
    quote: str


class ChatResponse(_Dto):
    reply: str
    intent: Intent
    awaiting_confirmation: bool
    handoff: bool
    handoff_reason: str | None
    action: ChatAction | None = Field(description="The change completed in this turn")
    source: ChatSource | None = Field(description="The approved document a fact about the hospital is from")
    urgency: Urgency = Field(description="Of the whole conversation. Only rises")
    urgency_signs: list[str] = Field(description="English names of the warning signs, not the caller's words")
    urgency_summary: str | None = Field(
        description="For staff, only in the turn urgency rose. Has the caller's words: personal data"
    )


class Problem(Exception):
    def __init__(self, status: int, title: str, detail: str) -> None:
        self.status, self.title, self.detail = status, title, detail


def _problem(status: int, title: str, detail: str) -> JSONResponse:
    body = {"type": "about:blank", "title": title, "status": status, "detail": detail}
    headers = {"WWW-Authenticate": "Bearer"} if status == 401 else None
    return JSONResponse(body, status, headers, media_type="application/problem+json")


def create_app(
    settings: Settings | None = None, llm: LlmProvider | None = None, redis: Redis | None = None
) -> FastAPI:
    config = settings or Settings()
    configure_logging()

    @asynccontextmanager
    async def lifespan(app: FastAPI) -> AsyncIterator[None]:
        timeout = httpx.Timeout(config.backend_timeout_seconds, connect=3)
        connection = redis or Redis.from_url(config.redis_url, socket_timeout=5, socket_connect_timeout=3)
        provider = llm or create_provider(config)
        log.info("started with LLM provider %s", config.llm_provider)
        async with httpx.AsyncClient(base_url=config.backend_url, timeout=timeout) as http:
            app.state.http = http
            app.state.llm = provider
            app.state.verifier = TokenVerifier(http, config.jwt_issuer)
            app.state.sessions = SessionStore(
                connection, config.session_ttl_seconds, config.turn_timeout_seconds + 10
            )
            yield
        await provider.close()
        await connection.aclose()

    app = FastAPI(
        title="Niva AI receptionist",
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
        # Without the rejected values: they can be personal data or the token.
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

    @app.post("/v1/chat", summary="Answer one message of a conversation")
    async def chat(
        request: Request, body: ChatRequest, caller: Annotated[Principal, Depends(principal)]
    ) -> ChatResponse:
        """The hospital and the conversation come from the token. State is saved only if the turn
        succeeds, so a failed message can be sent again."""
        state = request.app.state
        sessions: SessionStore = state.sessions
        verified_phone = body.verified_phone.get_secret_value() if body.verified_phone else None
        backend = BackendTools(state.http, body.tool_token.get_secret_value())
        try:
            async with sessions.exclusive(caller), asyncio.timeout(config.turn_timeout_seconds):
                session = await sessions.load(caller) or await start_session(
                    backend, body.language, verified_phone is not None
                )
                conversation = Conversation(
                    session,
                    caller.session_id,
                    backend,
                    state.llm,
                    config.max_tool_rounds,
                    config.max_turns,
                    verified_phone,
                )
                reply = await conversation.answer(body.message)
                await sessions.save(caller, session)
        except SessionBusy:
            raise Problem(409, "Conflict", "The previous message is still being answered") from None
        except (ProviderUnavailable, BackendRejected, BackendUnavailable, RedisError, TimeoutError) as e:
            log.warning("turn failed: %s", type(e).__name__)
            raise Problem(503, "Service Unavailable", "The assistant is not available right now") from None
        return ChatResponse(
            reply=reply.text,
            intent=reply.intent,
            awaiting_confirmation=reply.awaiting_confirmation,
            handoff=reply.handoff_reason is not None,
            handoff_reason=reply.handoff_reason,
            action=ChatAction(**reply.action.model_dump()) if reply.action else None,
            source=ChatSource(**reply.source.model_dump()) if reply.source else None,
            urgency=reply.urgency,
            urgency_signs=reply.urgency_signs,
            urgency_summary=reply.urgency_summary,
        )

    @app.get("/health", summary="Liveness, and which kind of model answers; never a key")
    async def health() -> dict[str, str]:
        return {"status": "UP", "llm": config.llm_provider}

    @app.get("/ready", summary="Readiness: Redis is reachable")
    async def ready(request: Request) -> dict[str, str]:
        try:
            await request.app.state.sessions.ping()
        except RedisError:
            raise Problem(503, "Service Unavailable", "Redis is not reachable") from None
        return {"status": "UP"}

    return app
