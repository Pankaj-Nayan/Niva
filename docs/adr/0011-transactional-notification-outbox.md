# 0011. Transactional outbox for notifications

**Status:** Accepted · **Date:** 2026-12-22

## Context
Architecture §9 planned to deliver notifications from asynchronous event listeners, backed by Spring
Modulith's JPA event publication registry. We also need retries with backoff, a delivery log, and
a way to send invite links without storing the secret token.

## Decision
- Business modules publish plain domain events inside their transaction. The `notification` module
  listens **synchronously** and writes a row to its own `notifications` table in that same
  transaction. The message therefore exists exactly when the business change was committed.
- A scheduled dispatcher claims due rows (`for update skip locked`, with a two-minute lease), sends
  outside any transaction, and records the outcome. Failures back off exponentially, at most five
  attempts.
- Providers implement `NotificationSender`. `niva.notification.sender` selects `log` (development)
  or `smtp`.
- Invite rows hold no token. The dispatcher asks `identity` for a fresh one (`InviteTokens`) at the
  moment of sending.
- Template values are cleared when a row is finished, and only the exception type is kept as error.
  Finished rows are deleted after 90 days.

## Consequences
- One table is outbox, retry queue and delivery log. The event publication registry isn't needed.
- Delivery is at-least-once: a crash between sending and recording repeats the message.
- A retried invite carries a new link, and the previous one stops working.
- A listener that throws rolls back the business change, so listeners only validate and insert.
- SMS and WhatsApp need a provider implementation. Until then such rows are marked `SKIPPED`.
