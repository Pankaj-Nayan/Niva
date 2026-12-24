# 0026. Medicine reminders are entered by doctors and nurses only; the AI never advises on medicines

**Status:** Accepted · **Date:** 2026-12-24

## Context

Patients forget doses, and families look after the medicines of children and parents. A reminder is
useful only if it repeats exactly what the doctor prescribed. A wrong dose from software is a patient
safety risk, and the AI receptionist must never give one (see its prompt and output checks).

## Decision

- A new module, `medicine`, owns `medicine_reminders` and `medicine_doses_taken` (tenant-owned, with
  `hospital_id` and composite foreign keys to the patient). The medicine and the instructions are
  encrypted, like other health data.
- **Only doctors and nurses** enter, list and stop reminders (`/api/v1/medicine-reminders`). They find
  the patient by phone number, which also lists the family members it reaches (ADR-0024). Reminders
  take what was prescribed as written: medicine, instructions, 1 to 6 times a day, from today for at
  most 366 days; at most 20 running per patient. Stopping keeps the reminder in the history.
- **Patients** see today's reminders of their family on the app's start page (My Care token) and mark
  each dose as taken, from an hour before it is due until the next day. Staff see which doses of the
  past week were marked. Viewing and changing reminders is in the access log.
- **The AI receptionist never sees reminders.** Questions about doses or when to take a medicine are
  recognised in the service (EN/HI/KN) and answered with a fixed text that points to the doctor and to
  the reminders in My Care; the model is not asked. The existing output check still stops any dose or
  medicine in a model's reply.
- Reminders are exported and erased with the patient's data.

## Consequences

- No reminder reaches a closed app: there is no push or SMS per dose. Push needs a decision on Web Push
  (ADR-0025); an SMS per dose would cost per message and is left out.
- Times of day are in the hospital's time zone, not the phone's.
- No list of medicines or dose checking: the text is free, as prescribed. Prescriptions stay in the
  hospital's clinical system; this is only a reminder.
