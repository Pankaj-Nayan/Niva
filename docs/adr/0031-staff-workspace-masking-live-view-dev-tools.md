# 0031. Staff see contact details masked until they say why; the front desk watches AI conversations live; admins get developer tools

**Status:** Accepted · **Date:** 2026-12-24

## Context

Every member of front-desk staff could read every patient's phone number and date of birth in lists, on appointments,
in conversations and in the questions to call back about. The access log said who opened a record, not who copied a
number, and most screens don't need the full number at all: the name and the last digits are enough to tell patients
apart.

The front desk only saw a conversation with the AI receptionist after it was handed over, and urgent ones in the care
queue. They could not follow an ordinary conversation as it happened, on the website, WhatsApp, Telegram or a call, and
step in before it went wrong. Nobody could see how long patients waited for an answer from staff.

Hospital admins had no place to see which outside services an installation really uses: mock or real SMS, WhatsApp,
model and speech, or which keys are missing. The AI tool-call log had an API but no page, and the messaging simulator
sat in Settings, among real settings.

## Decision

- **Masked by the server, for every role.** Patient lists and records, appointments, conversations and callbacks show
  only the last four digits of a number (`+••••••••3210`) and the birth year instead of the date (`birthYear`,
  `masked: true`). The server masks, so the browser never has the full value it doesn't need. Search and booking by
  number still work; creating, changing and exporting a patient return full values, because staff just entered them or
  the patient asked for their data.
- **Reveal with a reason, one patient, caller or callback at a time.** `POST /api/v1/patients/{id}/reveal`,
  `/receptionist/sessions/{id}/reveal` and `/receptionist/callbacks/{id}/reveal` return the full values after staff pick a
  reason: calling the patient, confirming who they are, booking, updating their details, or other. Every reveal is an
  access-log entry of its own (`REVEALED`, with the reason; never merged like views), and admins filter the log by reason.
  Editing a patient reveals as "updating details". Nurses may reveal a caller's number, to call back urgent callers.
- **Live view for the front desk.** `GET /api/v1/receptionist/live` lists the conversations going on now on every
  channel (not ended, with a message within the idle time), and `/live/stream` sends a server-sent event when one gets a
  message, is taken over or ends. As with urgent alerts ([ADR-0022](0022-urgent-conversations-reach-staff-at-once.md)), an event names the
  conversation only; staff load the transcript with their own, logged access. Taking over uses the existing endpoint:
  the assistant stops answering.
- **Response times** of what the assistant hands to staff: for care cases taken and resolved, and questions called back,
  the median, the time nine in ten were answered within, how many were answered and how many still wait, over the last
  day, 7 or 30 days. Counts and times only.
- **Developer tools for hospital admins.** One page with the outside services (real, simulated, off or not working, and
  the names of settings still missing, never their values), the AI tool-call log, the messaging simulator (moved from
  Settings) and the API description. The AI services' health names the kind of model and speech provider, never a key.

## Consequences

- Front-desk work takes one more click when the full number is needed, and the access log grows by one entry per reveal.
  Masking is not a barrier against a member of staff who reveals on purpose; it makes that deliberate and visible.
- The staff Blood Finder donor list is not masked by this change; donors' numbers already need the donor's consent and
  are counted per day ([ADR-0027](0027-blood-finder.md)).
- Live events are held in memory, like urgent alerts: with several backend instances, each tells the staff connected to
  it. The page also reloads the list every minute.
- Taking over stops the assistant; staff still answer by phone, since they can't write into WhatsApp or Telegram yet.
- Closed questions to call back about are deleted after a while, so their response times cover recent ones only.
- The developer tools page asks the AI services for their health, at most two seconds each.
