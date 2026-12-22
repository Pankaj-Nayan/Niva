# 0020. Patients stay signed in on their own phones

**Status:** Accepted, amends [0016](0016-patient-chat-with-verified-phone.md) · **Date:** 2026-12-23

## Context

Under [0016](0016-patient-chat-with-verified-phone.md) every visit needs a code by SMS: reloading, a phone that drops the
page in the background, or an hour's pause end the access. Patients mostly come back on their own phone, often over a
slow connection, and every code costs the hospital money.

## Decision

- **Opt-in per visit.** After the code, "Stay signed in on this phone" (not preselected) creates a row in
  `patient_devices`: hospital, verified number, a coarse name from the user agent ("iPhone, Safari"), and a hash of a
  random 256-bit secret. Nothing else from the device is stored.
- **The secret lives in a cookie only:** `niva_patient`, `HttpOnly`, `Secure`, `SameSite=Strict`, `Path` limited to
  `/api/v1/public/hospitals/{code}/session`, so each hospital gets its own and scripts can't read it. The page keeps
  the conversation token in memory, as before.
- **Rotation.** `POST …/session/resume` exchanges the cookie for a new one and a conversation token. The token before
  the latest is accepted until its successor is used, because the answer with the successor may have been lost on a bad
  connection. Any older token means there is a copy: the device is deleted, and whoever has the phone can get a new code.
  The row is locked while it is exchanged.
- **Lifetime:** 30 days after the last visit (`NIVA_PATIENT_REMEMBER_FOR`), at most 10 devices per number and
  hospital. Staff keep their 14-day refresh tokens and second login step ([0003](0003-self-issued-jwt-authentication.md),
  [0017](0017-second-login-step-for-administrators.md)): their accounts open many patients' data.
- **Revocation at once.** Conversations started on a device carry its id. Every request with a patient token checks that
  the device still exists, so signing out in My Care, `POST …/session/end`, or erasing the patient's data works
  immediately and not when the token expires.
- **Continuity.** Resuming goes on with the device's latest conversation while it is open, not idle and in the same
  language, and otherwise starts a new one. `GET /patient-chat/conversation` gives the page the transcript again.
  Conversations without messages are not listed for staff.
- **Codes** wait 60 s per number between sends (given back if sending failed), a hospital sends at most 500 a day
  (`NIVA_SMS_CODES_PER_HOSPITAL_AND_DAY`), and the SMS ends with `@host #code` for the app's address
  (`niva.notification.frontend-base-url`), so that phones offer the code on Niva's page only (WebOTP, iOS autofill).
- **Not in the widget.** A frame on a hospital's website gets no `SameSite=Strict` cookies, so it doesn't offer the
  option.

## Consequences

- Whoever holds an unlocked phone that stays signed in can see and change that patient's appointments for up to 30
  days. The option says not to use it on a shared phone; the patient, from any phone with the number, can sign it out.
- A stolen cookie works until the phone uses its own again, which signs out both. This is the usual limit of rotating
  tokens; binding to the device (passkeys) would be the next step.
- The frontend and the backend must stay on the same site, as for staff.
- Hitting the daily cap closes code requests for that hospital until the window ends; remembered phones keep working.
- Indian DLT registration has to include the new SMS texts with their last line.
- Passkeys (WebAuthn) are not part of this decision.
