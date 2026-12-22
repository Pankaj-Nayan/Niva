from app.config import Settings
from app.llm.base import LlmProvider


def create_provider(settings: Settings) -> LlmProvider:
    """SDKs are imported only when used, so a missing key matters only for the chosen provider."""
    match settings.llm_provider:
        case "anthropic":
            from app.llm.anthropic_provider import AnthropicProvider

            return AnthropicProvider(settings.llm_model, settings.llm_effort, settings.llm_timeout_seconds)
        case "openai":
            from app.llm.openai_provider import OpenAiProvider

            assert settings.llm_model is not None  # noqa: S101 - checked by Settings
            return OpenAiProvider(settings.llm_model, settings.openai_base_url, settings.llm_timeout_seconds)
        case "mock":
            from app.llm.mock_provider import MockProvider

            return MockProvider()
