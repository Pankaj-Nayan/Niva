# 0016. Patients chat on the hospital's website with a verified phone number

**Status:** Accepted, extends [0010](0010-ai-receptionist-tool-based-integration.md) and [0012](0012-backend-issued-service-tokens.md) · **Date:** 2026-12-22

## Context

Only staff could use the AI receptionist. Patients should book, cancel and move their own appointments on the hospital's
website. They have no account, the page is open to everybody, and a language model is part of the path, so whatever
protects other patients' data must not depend on the model.

## Decision

- **Proof of identity** is a six-digit code sent by SMS. Codes are stored hashed in Redis for five minutes, work once, only
  for the hospital they were requested at, and are void after five wrong attempts.
- **A token per conversation.** The right code starts a conversation (`channel = PATIENT`) that stores the number, and
  returns a token with its own audience (`niva-patient`), valid for an hour. It opens `/api/v1/patient-chat/**` and nothing
  else, through its own security filter chain. The number is not in the token.
- **The backend enforces "own appointments only".** The tool API looks up the conversation of the tool token. For a
  patient's conversation it refuses every phone number but the verified one, and every patient record with another number.
  In addition, the AI service removes the number from the model's tools and fills it in itself.
- **The hospital** is named by its public code in the address. That is not a tenant decision based on user input: before
  verification it selects nothing but the name, language and whether the chat is open. Afterwards the tenant comes from
  the token, as everywhere.
- **Limits:** 3 codes per number and 10 per client address in 15 minutes, 10 per number and day, 100 per hospital and hour,
  only to numbers with configured prefixes (`+91`); 10 messages per minute and conversation, 100 per number and hour, 1000
  per hospital and hour. See the [security review](../security-review-patient-pages.md).
- **`SmsSender`** is the provider interface. Twilio is implemented; another one logs, for development, and `prod` refuses it. Without a
  sender the chat is closed. Codes are sent directly rather than through the outbox, which would store them.
- **Off by default.** A hospital admin opens the chat in the receptionist's settings.
- **Embedding.** `widget.js` adds a button and shows `/chat/{code}` in a frame. This page alone may be framed by other sites.
  It uses no cookie and keeps the token in memory.

## Consequences

- Whoever controls the phone number controls the appointments booked with it. That is also how the front desk works, but it
  includes relatives sharing a phone, and someone who took over a number.
- The answers don't reveal whether a number belongs to a patient, until its owner has proven to have it.
- Reloading the page ends access to the conversation. The patient then needs a new code.
- The limit per hospital can be used up by an attacker with many addresses, which closes the chat for an hour but bounds the
  costs. A CAPTCHA in front of the first step is the next measure if that happens.
- If Redis is down, no codes can be sent or checked, so the chat fails closed.
- Verified numbers are deleted with the transcript, except while staff still have to call back.
