# Signing in

| Who | How | Stays signed in | Decisions |
|---|---|---|---|
| Staff | E-mail and password, plus a code from an authenticator app for administrators | Refresh token in an `HttpOnly` cookie, 14 days, rotated at every use | [0003](../adr/0003-self-issued-jwt-authentication.md), [0014](../adr/0014-frontend-session.md), [0015](../adr/0015-immediate-access-revocation.md), [0017](../adr/0017-second-login-step-for-administrators.md) |
| Patients | Phone number and a code by SMS, per hospital | Only if they choose it: a device cookie, 30 days after the last visit, rotated at every use | [0016](../adr/0016-patient-chat-with-verified-phone.md), [0020](../adr/0020-patients-stay-signed-in-on-their-phones.md) |
| AI service | Tokens the backend issues per conversation | No | [0012](../adr/0012-backend-issued-service-tokens.md) |

## Patients on a phone

1. Language first (English, हिन्दी, ಕನ್ನಡ); it is remembered on the device.
2. The mobile number, with the country code in front: `+91`, or a choice if the hospital allows more
   (`NIVA_SMS_PREFIXES`). A leading 0 is dropped.
3. The 6-digit code: valid 5 minutes, works once, 5 wrong tries. Android fills it in from the SMS (WebOTP), iPhones
   offer it above the keyboard. A new code is possible after 60 seconds.
4. Optionally "Stay signed in on this phone". My Care lists the phones and signs them out, the current one too.

The answers never tell whether a number belongs to a patient. Codes and numbers are not logged. Limits are listed in the
[security review](../security-review-patient-pages.md#limits).

| Endpoint (`/api/v1`) | What it does |
|---|---|
| `POST /public/hospitals/{code}/verifications` | Sends a code; answers with its id and `resendAfter` |
| `POST /public/hospitals/{code}/verifications/{id}/confirm` | `{code, remember}`: a conversation token; with `remember` also the device cookie |
| `POST /public/hospitals/{code}/session/resume` | With the cookie: a new cookie and token (200), or 204 if this phone isn't signed in |
| `POST /public/hospitals/{code}/session/end` | Signs out this phone and removes the cookie |
| `GET /my-care/devices`, `DELETE /my-care/devices/{id}` | The patient's phones at this hospital |
| `GET /patient-chat/conversation` | The conversation again, after coming back |

## Not done yet

- Passkeys (WebAuthn) as a second way in, behind a flag.
- Tests in WebKit itself: the browser tests run in Chromium with an iPhone SE's and a Pixel 7's screen, touch and user agent.
- A Lighthouse run for mobile in CI.
