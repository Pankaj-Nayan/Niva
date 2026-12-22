# 0017. Second login step for administrators

**Status:** Accepted, extends [0003](0003-self-issued-jwt-authentication.md) and [0014](0014-frontend-session.md) · **Date:** 2026-12-22

## Context

A stolen password of a hospital admin opens all patient data of a hospital, and that of a platform admin controls every
hospital.

## Decision

- `HOSPITAL_ADMIN` and `PLATFORM_ADMIN` need a time-based code (TOTP, RFC 6238: SHA-1, 6 digits, 30 seconds) from an
  authenticator app after the password. `prod` refuses to start if either role is exempt.
- The right password alone returns `202` with a **challenge**, a random token, stored hashed in Redis for 10 minutes. It opens
  only the endpoints of the second step. The refresh cookie and access token follow after the code.
- Administrators without an app must set one up at their next login. Sessions from before can't be renewed.
- Secrets are encrypted in the database (AES-256-GCM, key from `NIVA_ENCRYPTION_KEY`) and bound to their account. A code works
  once, also when used twice at the same time. One time step of clock difference is accepted.
- The setup returns ten **recovery codes**, stored hashed. Using one removes the lost device, and a new one must be set up
  at once, which gives new recovery codes.
- Without device and codes, another administrator of the hospital, or a platform administrator, resets the step. Nobody can
  reset their own, so a stolen session can't replace the device.
- A login counts as failed until the last step is done. Otherwise somebody who knows the password could reset the lockout
  and go on guessing codes. In addition, at most 30 codes are checked per account and day.

## Consequences

- Resetting a password by e-mail doesn't bypass the second step.
- If Redis is down, administrators can't log in. Others can.
- TOTP doesn't stop a phishing page that passes the code on. Passkeys would, and can be added as another method.
- An installation with one platform administrator who loses everything needs a database change, see `docs/deployment.md`.
