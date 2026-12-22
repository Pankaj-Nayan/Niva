# 0021. The AI receptionist's changes rest on looked-up facts, and its replies are checked

**Status:** Accepted, amends [0013](0013-ai-receptionist-conversation-design.md) · **Date:** 2026-12-23

## Context

Under [0013](0013-ai-receptionist-conversation-design.md) the model can only propose a change, and the caller confirms
what the backend reports. The facts of the proposal still came from the model: a time it remembered or made up, an
appointment id from an earlier conversation, a phone number it guessed. The backend refuses what doesn't exist, but not
what the caller never chose. The model was told not to give medical advice or claim that something was done, but
nothing checked its replies for that. And after a lost answer a cancellation or a move was not repeated, so the caller
heard "it failed" when it had worked.

## Decision

- **A journey per conversation** (`app/journey.py`, kept in the session): talking, choosing a time, confirming, handed
  off. It records the start times `get_slots` returned and the appointments `find_appointments` returned in this
  conversation. A change clears both, because they are then stale.
- **Guards before every tool call.** Booking and moving only to a returned time; moving and cancelling only a returned
  appointment; no change while the caller is asked to confirm; no tool at all after a handoff. Without a verified phone
  ([0016](0016-patient-chat-with-verified-phone.md)), the number must appear in what the caller wrote, in any script.
  A refusal goes back to the model as a tool error, `Refused (CODE): reason`, so it can correct itself in the same turn.
  Names are not guarded: transliteration makes them too uncertain, and the backend matches the patient by phone.
- **Replies are checked before the caller sees them** (`app/safety.py`), in English, Hindi and Kannada: doses,
  medicines to take, and a condition named with a guess ("sounds like", "हो सकता है", "ಇರಬಹುದು") are medical advice;
  "booked", "cancelled", "रद्द हो गया" and the like are a claim of a change, unless the turn looked up the caller's
  appointments. A withheld reply gets one note back to the model; a second one is replaced by a fixed text. The
  fixed texts of the service and quotes from approved documents ([0018](0018-answers-only-from-approved-documents.md))
  are not checked.
- **All tools can be repeated.** Booking already had an `Idempotency-Key`. Cancelling a cancelled appointment now returns
  it, as moving to its current time already did, so the client retries both after a lost answer like any other call.

## Consequences

- A model that hallucinates a time, an appointment or a number is refused before anything reaches the backend.
- Word lists miss some phrasings and catch some harmless ones ("You have an appointment" passes; "It could be the flu"
  doesn't). They are tested both ways, and the fixed fallback text says what the receptionist can do instead.
- A refusal costs a model round trip.
- The session in Redis grows by the looked-up times and ids, a few hundred bytes.
