# 0010. AI receptionist acts only through backend tools

**Status:** Accepted (design) · **Date:** 2026-12-21 · Completed by [0013](0013-ai-receptionist-conversation-design.md)

## Context
The AI receptionist books appointments and answers patients. LLM output is probabilistic and can be
manipulated (prompt injection). Hospital data is sensitive, and booking rules (availability, double
booking, cancellation policy) must hold no matter who books.

## Decision
- The conversation loop and LLM run in the Python `ai-receptionist` service.
- Its only way to read or change hospital data is a narrow **tool API** in the backend's
  `receptionist` module, under `/api/v1/ai-tools`. The tools are: hospital info, find
  departments and doctors, available slots, find or create a patient, book, reschedule or cancel
  an appointment, hand off to a human, and end the conversation.
- The tools delegate to the owning modules' APIs, so the same validation and tenant isolation apply
  as for staff.
- Every tool call is recorded in `ai_audit_log`. Bookings carry an `Idempotency-Key`.
- The AI receptionist gives no medical advice. It hands off to staff on low confidence, on an
  explicit request, or on emergency indicators.

## Consequences
- A compromised or confused LLM can do at most what the scoped tools allow, for one hospital, and
  everything it does is audited.
- The backend stays the single source of truth. The AI service can be replaced or reimplemented
  freely.
- The tool API is a versioned contract between Java and Python and must be documented.
- Channels, LLM provider, languages and retention policy are product decisions still to be made.
