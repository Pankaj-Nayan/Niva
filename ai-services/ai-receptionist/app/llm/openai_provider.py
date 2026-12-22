import json
import logging
from typing import Any, cast

import openai

from app.llm.base import Message, ProviderUnavailable, Refused, Tool, ToolCall

log = logging.getLogger(__name__)


class OpenAiProvider:
    """Any endpoint that speaks the OpenAI chat completions API with function calling."""

    name = "openai"

    def __init__(
        self, model: str, base_url: str | None, timeout: float, client: openai.AsyncOpenAI | None = None
    ) -> None:
        self._client = client or openai.AsyncOpenAI(base_url=base_url, timeout=timeout, max_retries=1)
        self._model = model

    async def complete(self, system: str, messages: list[Message], tools: list[Tool]) -> Message:
        params: list[dict[str, Any]] = [{"role": "system", "content": system}]
        for message in messages:
            params += self._params(message)
        functions = [
            {
                "type": "function",
                "function": {"name": t.name, "description": t.description, "parameters": t.input_schema},
            }
            for t in tools
        ]
        for _ in range(2):
            try:
                response = await self._client.chat.completions.create(
                    model=self._model, messages=cast(Any, params), tools=cast(Any, functions)
                )
            except openai.APIStatusError as e:
                log.error("LLM API error: status=%s request_id=%s", e.status_code, e.request_id)
                raise ProviderUnavailable(f"status {e.status_code}") from e
            except openai.APIConnectionError as e:
                raise ProviderUnavailable("connection failed") from e
            if not response.choices:
                continue
            choice = response.choices[0]
            if choice.finish_reason == "content_filter" or choice.message.refusal:
                raise Refused
            try:
                if choice.finish_reason in ("stop", "tool_calls"):
                    return self._message(choice.message)
            except ValueError:
                pass
            log.warning("unusable answer: finish_reason=%s", choice.finish_reason)
        raise ProviderUnavailable("the model's answers were incomplete")

    @staticmethod
    def _message(message: Any) -> Message:
        """Raises ValueError if the arguments of a call aren't a JSON object."""
        calls = [
            ToolCall(id=c.id, name=c.function.name, arguments=json.loads(c.function.arguments or "{}"))
            for c in message.tool_calls or []
            if c.type == "function"
        ]
        return Message(role="assistant", text=(message.content or "").strip(), tool_calls=calls)

    @staticmethod
    def _params(message: Message) -> list[dict[str, Any]]:
        if message.role == "tools":
            return [
                {
                    "role": "tool",
                    "tool_call_id": r.call_id,
                    "content": f"Error: {r.content}" if r.is_error else r.content,
                }
                for r in message.tool_results
            ]
        param: dict[str, Any] = {"role": message.role, "content": message.text}
        if message.tool_calls:
            param["tool_calls"] = [
                {
                    "id": c.id,
                    "type": "function",
                    "function": {"name": c.name, "arguments": json.dumps(c.arguments)},
                }
                for c in message.tool_calls
            ]
        return [param]

    async def close(self) -> None:
        await self._client.close()
