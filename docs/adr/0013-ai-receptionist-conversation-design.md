# 0013. AI receptionist conversation design

**Status:** Accepted · **Date:** 2026-12-22 · Completes [0010](0010-ai-receptionist-tool-based-integration.md)

## Context
ADR-0010 left the channel, LLM provider, languages and retention open. The build specification asks
for text chat, exchangeable providers, confirmation before booking or cancelling, and handoff.

## Decision
- **Channel:** text chat for hospital staff, through the backend. There is no anonymous endpoint.
- **Provider interface:** one method, "next assistant message". Implementations: Anthropic (default
  model `claude-opus-5-6`), OpenAI-compatible, and a deterministic mock, which `prod` refuses.
- **Own tool loop** rather than a vendor's agent framework or hosted agents. The loop has to stop
  for confirmations, stay provider-neutral, and keep patient data out of a third party's session store.
- **Confirmation in code.** Calls that change something become a pending action. The question shown to
  the caller is built from backend data. Only a message that can mean nothing but yes, by a fixed word
  list per language, carries it out. Anything else drops it.
- **Emergencies and requests for a person** are recognised by word lists before the model is asked.
- **Append-only history** including the provider's raw content, as current Claude models require for
  thinking blocks. The system prompt is fixed per conversation.
- **State** lives in Redis for an hour and is saved only when a turn succeeds, so a failed message can
  be sent again. One message per conversation is processed at a time.
- **Languages:** English, Hindi, Kannada, chosen per conversation with a default per hospital.
- **Retention:** transcripts in MySQL, 30 days by default, 0 to 365 per hospital.

## Consequences
- A manipulated or mistaken model can't change data without the caller agreeing to the real facts.
- Word lists need care: an unusual "yes" costs the caller one more question, and an unlisted emergency
  phrase depends on the model. New languages need their lists and texts.
- Claude Opus 5.6 requires 30-day data retention at Anthropic. A hospital with a zero-retention
  agreement has to configure another model.
