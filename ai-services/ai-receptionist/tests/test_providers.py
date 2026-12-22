"""Request and response mapping of the real providers, without network access."""

import json
from collections.abc import Callable
from typing import Any

import anthropic
import httpx2
import openai
import pytest

from app.llm.anthropic_provider import AnthropicProvider
from app.llm.base import Message, ProviderUnavailable, Refused, Tool, ToolCall, ToolResult
from app.llm.openai_provider import OpenAiProvider

TOOLS = [Tool(name="find_doctors", description="d", input_schema={"type": "object", "properties": {}})]
HISTORY = [
    Message(role="user", text="hi"),
    Message(role="assistant", tool_calls=[ToolCall(id="c1", name="find_doctors", arguments={})]),
    Message(
        role="tools",
        tool_results=[ToolResult(call_id="c1", name="find_doctors", content="no", is_error=True)],
    ),
]


class Recorder:
    def __init__(self, *responses: tuple[int, dict]) -> None:
        self.responses = list(responses)
        self.bodies: list[dict[str, Any]] = []
        self.headers: list[Any] = []

    def __call__(self, request: Any) -> Any:
        self.bodies.append(json.loads(request.content))
        self.headers.append(request.headers)
        status, body = self.responses.pop(0)
        return httpx2.Response(status, json=body)


def claude(recorder: Callable[[Any], Any]) -> AnthropicProvider:
    http = anthropic.DefaultAsyncHttpxClient(transport=httpx2.MockTransport(recorder))
    client = anthropic.AsyncAnthropic(api_key="test", http_client=http, max_retries=0)
    return AnthropicProvider(None, "low", 5, client)


def claude_message(stop_reason: str, *content: dict) -> tuple[int, dict]:
    return 200, {
        "id": "msg_1",
        "type": "message",
        "role": "assistant",
        "model": "claude-opus-5-6",
        "content": list(content),
        "stop_reason": stop_reason,
        "stop_sequence": None,
        "usage": {"input_tokens": 1, "output_tokens": 1},
    }


THINKING = {"type": "thinking", "thinking": "", "signature": "sig"}
TOOL_USE = {"type": "tool_use", "id": "t1", "name": "find_doctors", "input": {"query": "rao"}}


async def test_claude_request_and_tool_call() -> None:
    recorder = Recorder(
        claude_message("tool_use", THINKING, TOOL_USE),
        claude_message("end_turn", {"type": "text", "text": "Hi"}),
    )
    provider = claude(recorder)
    answer = await provider.complete("system", HISTORY, TOOLS)
    assert answer.tool_calls == [ToolCall(id="t1", name="find_doctors", arguments={"query": "rao"})]
    body = recorder.bodies[0]
    assert body["model"] == "claude-opus-5-6"
    assert body["output_config"] == {"effort": "low"}
    assert body["fallbacks"] == "default"
    assert "server-side-fallback-2026-07-01" in recorder.headers[0]["anthropic-beta"]
    assert body["messages"][2]["content"][0] == {
        "type": "tool_result", "tool_use_id": "c1", "content": "no", "is_error": True,
    }  # fmt: skip

    # What the model wrote, thinking included, goes back unchanged, also after a round trip via Redis.
    stored = Message.model_validate_json(answer.model_dump_json())
    result = Message(role="tools", tool_results=[ToolResult(call_id="t1", name="find_doctors", content="[]")])
    assert (await provider.complete("system", [*HISTORY, stored, result], TOOLS)).text == "Hi"
    assert recorder.bodies[1]["messages"][3] == {"role": "assistant", "content": [THINKING, TOOL_USE]}


async def test_claude_incomplete_answer_is_repeated_and_its_calls_are_not_run() -> None:
    recorder = Recorder(
        claude_message("max_tokens", TOOL_USE), claude_message("end_turn", {"type": "text", "text": "Hi"})
    )
    answer = await claude(recorder).complete("s", HISTORY, TOOLS)
    assert (answer.text, answer.tool_calls) == ("Hi", [])


async def test_claude_failures() -> None:
    with pytest.raises(Refused):
        await claude(Recorder(claude_message("refusal"))).complete("s", HISTORY, TOOLS)
    error = {"type": "error", "error": {"type": "api_error", "message": "x"}}
    for status in (401, 429, 500):
        with pytest.raises(ProviderUnavailable):
            await claude(Recorder((status, error))).complete("s", HISTORY, TOOLS)


def gpt(recorder: Callable[[Any], Any]) -> OpenAiProvider:
    http = openai.DefaultAsyncHttpxClient(transport=httpx2.MockTransport(recorder))
    client = openai.AsyncOpenAI(
        api_key="test", base_url="http://llm.test/v1", http_client=http, max_retries=0
    )
    return OpenAiProvider("some-model", None, 5, client)


def completion(finish_reason: str, **message: Any) -> tuple[int, dict]:
    choice = {
        "index": 0,
        "finish_reason": finish_reason,
        "message": {"role": "assistant", "content": None} | message,
    }
    return 200, {
        "id": "x",
        "object": "chat.completion",
        "created": 1,
        "model": "some-model",
        "choices": [choice],
    }


def function_call(arguments: str) -> list[dict]:
    return [{"id": "f1", "type": "function", "function": {"name": "find_doctors", "arguments": arguments}}]


async def test_openai_request_and_tool_call() -> None:
    recorder = Recorder(completion("tool_calls", tool_calls=function_call('{"query": "rao"}')))
    answer = await gpt(recorder).complete("system", HISTORY, TOOLS)
    assert answer.tool_calls == [ToolCall(id="f1", name="find_doctors", arguments={"query": "rao"})]
    roles = [m["role"] for m in recorder.bodies[0]["messages"]]
    assert roles == ["system", "user", "assistant", "tool"]
    assert recorder.bodies[0]["messages"][3]["content"] == "Error: no"


async def test_openai_failures() -> None:
    broken = completion("tool_calls", tool_calls=function_call('{"query": '))
    with pytest.raises(ProviderUnavailable):
        await gpt(Recorder(broken, broken)).complete("s", HISTORY, TOOLS)
    with pytest.raises(Refused):
        await gpt(Recorder(completion("content_filter"))).complete("s", HISTORY, TOOLS)
    with pytest.raises(ProviderUnavailable):
        await gpt(Recorder((500, {"error": {"message": "x"}}))).complete("s", HISTORY, TOOLS)
