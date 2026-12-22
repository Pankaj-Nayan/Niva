# 0012. Backend-issued, conversation-scoped service tokens

**Status:** Accepted · **Date:** 2026-12-22 · Supersedes [0009](0009-service-to-service-authentication.md)

## Context
ADR-0009 gave every AI service its own key pair to sign tokens for the backend. That fits a service
that starts conversations itself, such as a telephony gateway. The first release works the other
way round: the backend starts every conversation turn. A key held by the AI service would then be
an extra long-lived secret that can name **any** hospital.

## Decision
- The backend signs all service tokens with its existing key. They live 3 minutes and carry
  `hospital_id`, `session_id`, `scope` and a dedicated `aud`:
  - `aud=niva-ai`, `scope=receptionist-chat`: the backend calling the AI service, which verifies it
    through the JWKS endpoint;
  - `aud=niva-ai-tools`, `scope=ai-tools`: passed along with each turn, for the AI service to call
    `/api/v1/ai-tools/**`.
- The tool API has its own security filter chain whose decoder accepts only the tools audience.
  User tokens fail there, and service tokens fail on every other endpoint.
- Tool calls are limited per hospital and written to `ai_audit_log`, successful or not.
- Rescheduling and cancelling need the phone number the appointment was booked with.

## Consequences
- The AI service stores no credential. If it is compromised, an attacker gets only the hospitals and
  conversations active in the last three minutes.
- No key registry, no key distribution, no replay cache. A token can be reused within its lifetime.
  That is accepted, since bookings are idempotent.
- A channel that starts conversations outside the backend (telephony) needs an entry point in the
  backend that opens the session first, or a return to ADR-0009 for that service.
