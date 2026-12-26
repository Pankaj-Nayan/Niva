# Deployment

Three images, each built from the `Dockerfile` in its folder. They run as unprivileged users, hold no
secrets and have health checks.

| Image | Port | Reachable from | Health |
|---|---|---|---|
| `backend` | 8080 | Internet, through a TLS reverse proxy | `/actuator/health/readiness`, `/liveness` |
| `frontend` | 3000 | Internet, through a TLS reverse proxy | `/login` |
| `ai-services/ai-receptionist` | 8000 | The backend only | `/health` |

They need MySQL 8.4 and Redis 7.4. For one machine without TLS (development, demos) use
[`infrastructure/docker-compose.yml`](../infrastructure/docker-compose.yml). It isn't meant for production.

## Domains

Browsers send the session cookie (`Secure`, `HttpOnly`, `SameSite=Strict`) only within one site, so the frontend and
the backend need the same registrable domain, for example `app.example.com` and `api.example.com`.

The proxy must not forward `/api/v1/ai-tools/**`, `/actuator/**` and `/.well-known/jwks.json` from the internet. The
first accepts only short-lived service tokens, but nothing outside needs it.

## Frontend

The backend's address is compiled into the browser code, so each environment needs its own image:

```bash
docker build --build-arg NEXT_PUBLIC_API_URL=https://api.example.com -t niva-frontend frontend
```

`NIVA_VOICE_ENABLED=true` in the container's environment turns on speech in the patient chat. It is off by default,
because many browsers send recordings to their maker to turn them into text. Niva itself never receives audio. Decide
together with whoever is responsible for data protection. On a hospital's own website, a `Permissions-Policy` header of
that website can still forbid the microphone.

## Backend

The image runs with the `prod` profile unless `SPRING_PROFILES_ACTIVE` says otherwise. These variables are required
(all others are in the [backend README](../backend/README.md#configuration)):

| Variable | Example |
|---|---|
| `NIVA_DB_URL`, `NIVA_DB_USERNAME`, `NIVA_DB_PASSWORD` | `jdbc:mysql://db:3306/niva?connectionTimeZone=UTC&sslMode=VERIFY_IDENTITY` |
| `NIVA_REDIS_HOST` | `redis` (add `SPRING_DATA_REDIS_PASSWORD`, `SPRING_DATA_REDIS_SSL_ENABLED=true` as needed) |
| `NIVA_JWT_PRIVATE_KEY_LOCATION`, `NIVA_JWT_PUBLIC_KEY_LOCATION` | `file:/run/secrets/jwt-private.pem` |
| `NIVA_ENCRYPTION_KEY` | `openssl rand -base64 32`. Encrypts values in the database. **Back it up separately: without it they are lost** |
| `NIVA_ENCRYPTION_PREVIOUS_KEYS` | Former keys, comma separated, after replacing the key |
| `NIVA_CORS_ALLOWED_ORIGINS`, `NIVA_FRONTEND_BASE_URL` | `https://app.example.com` |
| `NIVA_AI_RECEPTIONIST_URL` | `http://ai-receptionist:8000` |
| `NIVA_NOTIFICATION_FROM`, `NIVA_SMTP_HOST`, `NIVA_SMTP_USERNAME`, `NIVA_SMTP_PASSWORD` | |
| `NIVA_SMS_SENDER` | `twilio`, or `none`: then the patient chat stays closed and patients without e-mail get no messages. See [Text messages](#text-messages) |
| `NIVA_TWILIO_ACCOUNT_SID`, `NIVA_TWILIO_API_KEY_SID`, `NIVA_TWILIO_API_KEY_SECRET` | From the Twilio console. The secret belongs in the secret store |
| `NIVA_TWILIO_FROM` or `NIVA_TWILIO_MESSAGING_SERVICE_SID` | The sender: a phone number or registered name, or a messaging service |
| `NIVA_SMS_PREFIXES` | Countries that get verification codes, `+91` by default |
| `NIVA_SMS_CODES_PER_HOSPITAL_AND_DAY` | Verification codes one hospital may send per day, 500 by default. Bounds the cost |
| `NIVA_PATIENT_REMEMBER_FOR` | How long patients who chose it stay signed in after their last visit, `30d` by default |
| `NIVA_BOOTSTRAP_ADMIN_EMAIL`, `NIVA_BOOTSTRAP_ADMIN_PASSWORD` | First start only; remove afterwards |
| `NIVA_FORWARD_HEADERS_STRATEGY` | `framework`, if the proxy overwrites `X-Forwarded-For`. Without it, the limits per address count all users together: logins, and the codes for patients (10 in 15 minutes) |

What the `prod` profile guarantees:

- A missing required variable stops the start.
- `ProductionGuard` stops the start if the profiles `dev`, `demo` or `test` are active too, the cookie isn't `Secure`,
  the signing key would be temporary, API docs are public, messages would be logged, or an allowed origin isn't HTTPS.
- Only `/actuator/health` (without details) and `/actuator/info` are exposed.
- OpenAPI and Swagger UI are off.

Several instances can run at once: sessions, limits and locks are in MySQL and Redis, and scheduled jobs are safe to
run in parallel. Flyway migrates the database at the start.

### A platform administrator who lost the second step

Another platform administrator can call `POST /api/v1/platform/users/reset-mfa`. If there is none, verify the person, then
run on the database:

```sql
DELETE FROM identity_mfa WHERE user_id = (SELECT id FROM identity_users WHERE email = '...');
```

### Replacing the encryption key

Move the current value of `NIVA_ENCRYPTION_KEY` to `NIVA_ENCRYPTION_PREVIOUS_KEYS` and set a new one. Everything new uses
the new key. Keep the former one for good: patient details keep it until they are saved again.

### Updating from a version without encrypted patient details

Back up the database and stop every running backend first. The new version encrypts the existing rows when it starts
(migrations `V20` and `V21`). The old version can't read them ([ADR-0019](adr/0019-encrypted-patient-details.md)).

## Text messages

Niva sends verification codes, and messages to patients without e-mail, through [Twilio](https://www.twilio.com/docs/messaging/api/message-resource).

1. Create an API key for Niva alone (type *Standard*), so that it can be revoked without affecting anything else.
2. Allow only the countries you need under the messaging geographic permissions, and set a spending limit or alert.
   Verification codes cost money, and `NIVA_SMS_PREFIXES` is the only limit on countries in Niva.
3. Choose how much of the messages Twilio keeps. They contain names, doctors and times.

**India** ([Twilio's guidelines](https://www.twilio.com/en-us/guidelines/in/sms)): without registration, messages arrive from
changing short codes. To show the hospital's name, register the company, sender and every text on an operator's DLT portal
and then with Twilio. The operators reject texts that differ from the registered ones. The texts are in
`notification-templates` and `PatientVerification`; **they aren't registered, and Niva doesn't send DLT template ids**.
Ask Twilio whether your route needs them.

`SENT` means that Twilio accepted a message. Whether it arrived is in Twilio's console. The backend's log has Twilio's
[error code](https://www.twilio.com/docs/api/errors) for rejected messages, without the number.

### WhatsApp

Patients who opt in under Messages get confirmations and reminders on WhatsApp, from the hospital's own number, through the
same Twilio account ([ADR-0028](adr/0028-whatsapp-messages-with-sms-fallback.md)).

1. Register each hospital's number as a WhatsApp sender in Twilio (WhatsApp Business profile, Meta's review).
2. Create a Content template per message and language (booked, rescheduled, cancelled, reminder; English, Hindi, Kannada)
   with the placeholders `{{1}}` patient, `{{2}}` doctor, `{{3}}` time, `{{4}}` hospital, and have WhatsApp approve it as
   a utility template.
3. Set `NIVA_WHATSAPP_SENDER=twilio` and `NIVA_WHATSAPP_TEMPLATES` with their Content SIDs. A message without an approved
   template goes by SMS.
4. The hospital's admin enters the number under Settings and checks it there: Niva asks Twilio whether the sender is online.

A message that WhatsApp refuses, or that fails twice, goes by SMS, and staff see both under *Sent messages*. So does one
that Twilio accepted but WhatsApp then couldn't deliver, once Twilio can report it (below).

### Conversations on WhatsApp and Telegram

Patients who write to the hospital's WhatsApp number or Telegram bot get answers from the AI receptionist, after they agree
to its notice in the chat ([ADR-0029](adr/0029-conversations-on-whatsapp-and-telegram.md)).

1. Set `NIVA_WEBHOOK_BASE_URL` to the backend's public `https://` address, exactly as Twilio and Telegram see it (the
   signature covers it), and `NIVA_TWILIO_AUTH_TOKEN` to the account's Auth Token.
2. WhatsApp: in Twilio, set each WhatsApp sender's incoming message webhook to
   `POST {NIVA_WEBHOOK_BASE_URL}/api/v1/webhooks/twilio/whatsapp`. Delivery reports need nothing more: Niva asks for them
   with each message.
3. Telegram: the hospital's admin creates a bot with BotFather and enters its token under Settings. Niva checks it and
   registers `{NIVA_WEBHOOK_BASE_URL}/api/v1/webhooks/telegram/{id}` with Telegram itself, with a secret of its own.
   *Check the bot now* registers it again, for example after the address changed.
4. The AI receptionist must be switched on for the hospital (its widget on the website need not be).

The webhooks are public but refuse anything without a valid signature or secret (403). They are not in the OpenAPI
description: only Twilio and Telegram call them. Production refuses the development simulator and a simulated Telegram.

## AI receptionist

| Variable | Production value |
|---|---|
| `NIVA_AI_ENVIRONMENT` | `prod`, which refuses the mock provider |
| `NIVA_AI_LLM_PROVIDER` | `anthropic` or `openai` |
| `ANTHROPIC_API_KEY` or `OPENAI_API_KEY` | From the secret store |
| `NIVA_AI_BACKEND_URL` | Internal address of the backend |
| `NIVA_AI_REDIS_URL` | `rediss://...`. Conversations contain patient data, so protect this Redis like the database |

More in its [README](../ai-services/ai-receptionist/README.md).

## Voice calls

Patients can talk with the assistant on a call from the patient chat ([ADR-0030](adr/0030-voice-calls.md)). Three parts:
LiveKit carries the audio, the voice agent listens and speaks, and the backend starts calls. Without `NIVA_LIVEKIT_URL`
nothing of this is offered.

1. **LiveKit** (`livekit/livekit-server`), self-hosted. Give it a key and a secret of 32 characters or more (`keys:` in its
   configuration), put it behind TLS on its own name such as `calls.hospital.example` (port 7880, WebSocket), and open
   TCP 7881 and the UDP port(s) of `rtc.udp_port` (or `rtc.port_range_*`) to the internet. Behind NAT set
   `rtc.use_external_ip: true` (or `rtc.node_ip` to the public address); for patients on networks that block UDP, add its
   TURN server. Leave `rtc.enable_loopback_candidate` off: it is only for the compose stack on one machine (below).
   LiveKit can't revoke tokens, so Niva's are short.
2. **Voice agent** (`ai-services/voice-agent`), reachable for the backend only:

   | Variable | Production value |
   |---|---|
   | `NIVA_VOICE_ENVIRONMENT` | `prod`, which refuses the mock speech provider |
   | `NIVA_VOICE_SPEECH_PROVIDER` | `sarvam` |
   | `NIVA_VOICE_SARVAM_API_KEY` | From the secret store |
   | `NIVA_VOICE_BACKEND_URL` | Internal address of the backend |
   | `NIVA_VOICE_MAX_CALLS` | Calls at once; one call uses little CPU, the speech runs at Sarvam |

   It must reach LiveKit (`NIVA_LIVEKIT_INTERNAL_URL`) over UDP or TCP like a browser does.
3. **Backend:** `NIVA_LIVEKIT_URL=wss://calls.hospital.example`, `NIVA_LIVEKIT_API_KEY`, `NIVA_LIVEKIT_API_SECRET`,
   `NIVA_VOICE_AGENT_URL`, and `NIVA_LIVEKIT_INTERNAL_URL` if the agent reaches LiveKit by another address. Production
   refuses a `ws://` address and a short secret.
4. **Frontend:** `NIVA_VOICE_ENABLED=true` (this also allows the microphone and the browser's own speech functions) and
   `NIVA_LIVEKIT_URL` as for the backend, so pages may connect to it.

Sarvam AI receives what patients say and the answers' text: agree on this with Sarvam before turning it on. No audio is
stored anywhere; the conversation is kept as text like any chat.

With docker compose, LiveKit and the voice agent run on this machine (mock speech); set `NIVA_VOICE_ENABLED=true` in
`infrastructure/.env` to see the call button. A browser on the same machine reaches LiveKit's media ports through
127.0.0.1, because Docker Desktop (Windows, macOS) can't route to the container's own address; the voice agent, inside
Docker, uses that container address. So the compose file has LiveKit offer both (`rtc.enable_loopback_candidate`). A
browser on another device, such as a phone on the same Wi-Fi, can't call this stack. To check a call in a real browser,
with the stack running: `cd frontend && npx playwright test -c playwright.stack.config.ts`.

## Checking the setup

After deploying, a hospital admin opens **Developer tools**: it lists each outside service as real, simulated, off or
not working, and names the environment variables still missing, never their values
([ADR-0031](adr/0031-staff-workspace-masking-live-view-dev-tools.md)). The backend asks the AI receptionist and the voice
agent for their `/health`, which names the kind of model and speech provider. The messaging simulator is there too when
`niva.messaging.simulator` is on (development only).

## Logs

Both services write one JSON object per line to standard output in production. The backend logs every API request with
method, path, status and duration, never query strings, bodies, tokens or patient data.

Every request has a correlation id. It is taken from the `X-Correlation-Id` header or made up, returned in the
response, passed to the AI service and back to the tool API, and stored in the AI audit log. To follow one request
through all services, search for its `correlationId`.

## Demo data

The Spring profile `demo` adds a demo hospital at the first start: departments, doctors with working hours, patients,
appointments and five accounts (platform admin, hospital admin, receptionist, nurse, doctor). It can't run together
with `prod`.

With this profile, and only for the demo hospital, a visitor can sign in as one of four made-up patients without a code
(`POST /api/v1/public/hospitals/demo/session/demo`). Everywhere else the same request gets 404 and the pages offer nobody.
Each of these sign-ins is an entry in the access log (`DEMO_SIGN_IN`). Don't keep real patients in an installation that
runs with `demo`.

For showing Niva to an audience, see the [demo script](demo-script.md).
