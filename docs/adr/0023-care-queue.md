# 0023. Urgent conversations become cases that only staff move on and close

**Status:** Accepted, extends [0022](0022-urgent-conversations-reach-staff-at-once.md) · **Date:** 2026-12-23

## Context

[0022](0022-urgent-conversations-reach-staff-at-once.md) alerts staff to urgent conversations, and one of them takes
the conversation over. Nothing ensured that somebody did, nor recorded who dealt with it, how, or who passed it on.
The state lived on the conversation, which the caller can also end, and which ends when a new conversation starts.

## Decision

- **A case per urgent conversation** (`care_cases`), apart from the conversation, so that the caller ending it or
  starting another doesn't close it. At most one open case per conversation, enforced by a unique generated column.
- **Who may change what.** The assistant opens a case and raises its urgency; that is all. Staff (nurse, receptionist,
  hospital admin) take it, hand it over, and resolve it with an outcome (called back, sent to emergency care, came to
  the hospital, no answer, not urgent after all, other) and an optional note. Only the one who has the case, or a
  hospital admin, hands it over, and only to an active colleague of the same hospital who can take cases.
- **Escalation.** A case nobody has taken within 2 minutes (HIGH) or 15 minutes (MEDIUM) becomes ESCALATED: the banner
  turns into an alarm for everyone. Configurable: `niva.receptionist.care.high-response`, `medium-response`. Only
  staff clear it, by taking or resolving it.
- **History.** Every step is an immutable `care_case_events` row: type, who (null for the system), to whom, urgency,
  when. Staff see it with names.
- **Duty.** Staff go on and off duty (`care_duty`). Those on duty are named in the queue and offered first for a
  hand-over. Everybody who can take cases is still alerted: a rota that pages only the duty nurse needs a decision on
  who covers when nobody is on duty.
- **Privacy.** The outcome note is encrypted ([0019](0019-encrypted-patient-details.md)), exported with the patient's
  data and erased with it. Cases and events carry no caller details; opening a case is logged as access to its
  conversation.

## Consequences

- A possible emergency can't silently drop out of sight: it stays open, and escalates, until a person closes it.
- One more place to look: the AI receptionist page lists conversations, the care queue lists cases.
- Escalation polls every 20 seconds, per active hospital.
