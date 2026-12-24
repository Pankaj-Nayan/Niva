from typing import Literal, Self

from pydantic import SecretStr, model_validator
from pydantic_settings import BaseSettings, SettingsConfigDict


class Settings(BaseSettings):
    """Read from environment variables (NIVA_VOICE_*)."""

    model_config = SettingsConfigDict(env_prefix="NIVA_VOICE_", env_ignore_empty=True)

    environment: Literal["dev", "prod"] = "dev"

    speech_provider: Literal["mock", "sarvam"] = "mock"
    sarvam_api_key: SecretStr | None = None
    sarvam_url: str = "https://api.sarvam.ai"
    sarvam_stt_model: str = "saaras:v4"
    sarvam_tts_model: str = "bulbul:v3"
    sarvam_speaker: str = "priya"
    speech_timeout_seconds: float = 10

    backend_url: str = "http://localhost:8080"
    jwt_issuer: str = "niva-backend"
    # The backend gives up on the AI receptionist after 100 seconds.
    turn_timeout_seconds: float = 105

    max_calls: int = 20
    connect_timeout_seconds: float = 10
    join_timeout_seconds: float = 30
    silence_timeout_seconds: float = 20
    holding_after_seconds: float = 1.5

    @model_validator(mode="after")
    def _check(self) -> Self:
        if self.speech_provider == "sarvam" and self.sarvam_api_key is None:
            raise ValueError("NIVA_VOICE_SARVAM_API_KEY is required for the sarvam provider")
        if self.environment == "prod" and self.speech_provider == "mock":
            raise ValueError(
                "the mock speech provider must not be used in prod; set NIVA_VOICE_SPEECH_PROVIDER"
            )
        return self
