# 0022. Urgent conversations reach staff at once, and only staff end them

**Status:** Accepted, amends [0013](0013-ai-receptionist-conversation-design.md) · **Date:** 2026-12-23

## Context

The AI receptionist recognised a few emergency words and handed the conversation over with "I am alerting our staff".
Nobody was alerted: the conversation only appeared in a list that staff had to reload. Symptoms that are urgent without
an alarm word, such as a newborn with a high fever, were not recognised at all. And there was no one whose job it was
to take such a conversation over.

## Decision

- **Code decides urgency, in every message** (`ai-services/ai-receptionist/app/urgency.py`). Red-flag phrases in
  English, Hindi (both scripts) and Kannada make a message HIGH. Other symptoms are scored by a small classifier: the
  strongest symptom (weight 1 or 2), plus one for intensity or sudden onset, plus one for a baby, pregnancy or old age;
  3 is HIGH, 2 is MEDIUM. Negation is ignored on purpose: a false alarm costs a nurse a minute.
- **Urgency only rises** within a conversation, in the AI service and again in the backend. The model can raise it
  with `raise_urgency`, never lower it.
- **HIGH** ends the automatic conversation: the caller is told to call 112, every tool is refused, and the backend
  marks the conversation HANDOFF. **MEDIUM** adds a fixed line on when to call 112, flags the conversation and lets the
  assistant go on.
- **A summary for staff is written by code**, not by the model, so that it can't leave out what the caller said: the
  signs, the language and the caller's last three messages. It is stored encrypted
  ([0019](0019-encrypted-patient-details.md)). The signs are stored as short English names, never the caller's words.
- **Live alerts** go to the hospital's staff as server-sent events (`GET /api/v1/receptionist/urgent/stream`). An event
  names only the conversation, its urgency and status; staff load the details with their own access, which is logged.
  The page reads the stream with `fetch`, because `EventSource` can't send the access token, and opens it again when it
  ends. The stream ends when the access token expires, so a revoked user stops hearing at the latest then
  ([0015](0015-immediate-access-revocation.md)). It is left out of `openapi.json`, whose generated client can't read a
  stream.
- **A NURSE role** sees urgent conversations only: not patients, appointments or other conversations. Nurses, front
  desk and hospital admins are alerted. One of them takes a conversation over; a second gets 409. Only staff end it.

## Consequences

- Staff learn of a possible emergency within a second, without personal data passing through the alert.
- More false alarms than a model would raise. Each is one click to close; the rules are easy to read and extend.
- Alerts are held in memory: with several backend instances, each tells the staff connected to it. A shared channel
  (Redis pub/sub) is needed before running more than one instance.
- There is no duty rota yet: every nurse and receptionist of the hospital is alerted. The care queue with escalation
  states and handover history follows.
- Alternatives: the model decides urgency (can be talked out of it, can't be tested exhaustively); polling every few
  seconds (slow, and load grows with staff); WebSockets (two-way is not needed, and SSE passes proxies as plain HTTP).
