from typing import Literal, Self

from pydantic import model_validator
from pydantic_settings import BaseSettings, SettingsConfigDict


class Settings(BaseSettings):
    """Read from environment variables. API keys are read by the provider SDKs themselves."""

    model_config = SettingsConfigDict(env_prefix="NIVA_AI_", env_ignore_empty=True)

    environment: Literal["dev", "prod"] = "dev"

    llm_provider: Literal["mock", "anthropic", "openai"] = "mock"
    llm_model: str | None = None
    llm_effort: Literal["low", "medium", "high", "xhigh", "max"] = "low"
    llm_timeout_seconds: float = 45
    openai_base_url: str | None = None

    backend_url: str = "http://localhost:8080"
    backend_timeout_seconds: float = 10
    jwt_issuer: str = "niva-backend"

    redis_url: str = "redis://localhost:6379/1"
    session_ttl_seconds: int = 3600

    # Below the lifetime of the backend's service token (3 minutes).
    turn_timeout_seconds: float = 90
    max_tool_rounds: int = 8
    max_turns: int = 40

    @model_validator(mode="after")
    def _check(self) -> Self:
        if self.environment == "prod" and self.llm_provider == "mock":
            raise ValueError("the mock provider must not be used in prod; set NIVA_AI_LLM_PROVIDER")
        if self.llm_provider == "openai" and not self.llm_model:
            raise ValueError("NIVA_AI_LLM_MODEL is required for the openai provider")
        return self
