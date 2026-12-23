# 0024. Family members are reached through one verified number, with consent

**Status:** Accepted · **Date:** 2026-12-23

## Context

A patient was identified by their phone number, unique within a hospital. Children, elderly parents and
others without a phone of their own could not be registered, or were registered under a relative's number,
which then belonged to them instead of the relative. Callers ask to book for them all the time.

Who the caller is was already settled: on the website, a code sent to the number verifies it
([0016](0016-patient-chat-with-verified-phone.md)); on the phone, the receptionist speaks with the caller.

## Decision

- **A family member is a patient without a number**, linked to the patient whose number reaches them (the
  holder) and their relationship. One level: the holder has no holder. At most 8 per number
  (`NIVA_FAMILY_SIZE`), against misuse. Like every patient, per hospital: the link can't cross hospitals
  (composite foreign key), and the same number at another hospital is another family.
- **Consent is recorded with the member**: when, and which member of staff recorded it, or none when the
  caller gave it after verifying the number. Staff tick that the holder agrees; the caller ticks it in My
  Care; with the assistant, saying yes to a confirmation that states it is the consent, and only then is the
  member registered. The request is refused without it.
- **The number decides what a caller may see and change**: the appointments of everybody it reaches, never
  others. Messages about a family member's appointment go to the holder's number (or the member's own
  email). The assistant books a known family member by name, and registering one twice returns the first.
- **A family member who gets a number of their own leaves the family.** Erasing a family member's data
  leaves the conversations and devices of the number alone: they are the holder's. Erasing the holder's data
  leaves the family members without a way to be reached until they get one.

## Consequences

- Children and parents get their own records and history instead of borrowing a relative's.
- Whoever holds the number sees the family's appointments, by design; a family member who should not be seen
  by that relative needs a number of their own.
- Search by phone also finds the family members a number reaches.
