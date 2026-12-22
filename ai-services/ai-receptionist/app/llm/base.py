"""What the conversation needs from a language model, independent of the vendor."""

from typing import Any, Literal, Protocol

from pydantic import BaseModel

# Tool result of a change that waits for the caller's confirmation.
PROPOSED = "Not done yet. The system is asking the caller."


class ToolCall(BaseModel):
    id: str
    name: str
    arguments: dict[str, Any]


class ToolResult(BaseModel):
    call_id: str
    name: str
    content: str
    is_error: bool = False


class Message(BaseModel):
    """One entry of the append-only history."""

    role: Literal["user", "assistant", "tools"]
    text: str = ""
    tool_calls: list[ToolCall] = []
    tool_results: list[ToolResult] = []
    # The vendor's own form of an assistant message. It can hold content that has to be sent back
    # unchanged, such as thinking blocks. Used only by the provider that wrote it.
    raw: list[dict[str, Any]] | None = None
    raw_provider: str | None = None


class Tool(BaseModel):
    name: str
    description: str
    input_schema: dict[str, Any]


class ProviderUnavailable(Exception):
    """The model can't be reached or keeps failing."""


class Refused(Exception):
    """The model declined to continue this conversation."""


class LlmProvider(Protocol):
    async def complete(self, system: str, messages: list[Message], tools: list[Tool]) -> Message:
        """The next assistant message. Tool calls in it are complete and may be run."""
        ...

    async def close(self) -> None: ...
