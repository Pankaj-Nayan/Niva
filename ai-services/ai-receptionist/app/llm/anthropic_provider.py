import logging
from typing import Any, Literal, cast

import anthropic
from anthropic.types.beta import BetaMessageParam, BetaToolParam

from app.llm.base import Message, ProviderUnavailable, Refused, Tool, ToolCall

log = logging.getLogger(__name__)

DEFAULT_MODEL = "claude-opus-5-6"
MAX_TOKENS = 8000


class AnthropicProvider:
    name = "anthropic"

    def __init__(
        self,
        model: str | None,
        effort: Literal["low", "medium", "high", "xhigh", "max"],
        timeout: float,
        client: anthropic.AsyncAnthropic | None = None,
    ) -> None:
        self._client = client or anthropic.AsyncAnthropic(timeout=timeout, max_retries=1)
        self._model = model or DEFAULT_MODEL
        self._effort = effort

    async def complete(self, system: str, messages: list[Message], tools: list[Tool]) -> Message:
        for _ in range(2):
            response = await self._create(system, messages, tools)
            if response.stop_reason == "refusal":
                raise Refused
            # Any other stop (max_tokens, schema_enforcement_failed) can leave an incomplete answer.
            if response.stop_reason in ("end_turn", "tool_use", "stop_sequence"):
                return self._message(response)
            log.warning("model stopped early: %s", response.stop_reason)
        raise ProviderUnavailable("the model's answers were incomplete")

    async def _create(
        self, system: str, messages: list[Message], tools: list[Tool]
    ) -> anthropic.types.beta.BetaMessage:
        try:
            return await self._client.beta.messages.create(
                model=self._model,
                max_tokens=MAX_TOKENS,
                system=system,
                messages=[self._param(m) for m in messages],
                tools=[
                    BetaToolParam(name=t.name, description=t.description, input_schema=t.input_schema)
                    for t in tools
                ],
                output_config={"effort": self._effort},
                cache_control={"type": "ephemeral"},
                # If a safety classifier declines a harmless request, another model answers it.
                betas=["server-side-fallback-2026-07-01"],
                fallbacks="default",
            )
        except anthropic.RateLimitError as e:
            raise ProviderUnavailable("rate limited") from e
        except anthropic.APIStatusError as e:
            log.error("Anthropic API error: status=%s request_id=%s", e.status_code, e.request_id)
            raise ProviderUnavailable(f"status {e.status_code}") from e
        except anthropic.APIConnectionError as e:
            raise ProviderUnavailable("connection failed") from e

    def _message(self, response: anthropic.types.beta.BetaMessage) -> Message:
        calls = [
            ToolCall(id=b.id, name=b.name, arguments=cast(dict[str, Any], b.input))
            for b in response.content
            if b.type == "tool_use" and response.stop_reason == "tool_use"
        ]
        return Message(
            role="assistant",
            text="\n".join(b.text for b in response.content if b.type == "text").strip(),
            tool_calls=calls,
            raw=[b.to_dict() for b in response.content],
            raw_provider=self.name,
        )

    def _param(self, message: Message) -> BetaMessageParam:
        content: Any
        if message.role == "tools":
            content = [
                {
                    "type": "tool_result",
                    "tool_use_id": r.call_id,
                    "content": r.content,
                    "is_error": r.is_error,
                }
                for r in message.tool_results
            ]
            return {"role": "user", "content": content}
        if message.role == "user":
            return {"role": "user", "content": message.text}
        if message.raw and message.raw_provider == self.name:
            return {"role": "assistant", "content": cast(Any, message.raw)}
        content = [{"type": "text", "text": message.text}] if message.text else []
        content += [
            {"type": "tool_use", "id": c.id, "name": c.name, "input": c.arguments} for c in message.tool_calls
        ]
        return {"role": "assistant", "content": content}

    async def close(self) -> None:
        await self._client.close()
