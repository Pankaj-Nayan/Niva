# Niva backend

Spring Boot 4.2 · Java 25 · Maven · MySQL 8.4 · Redis 7.4 · Spring Modulith 2.2.
Multi-tenant (one tenant = one hospital) modular monolith.
Architecture: [`../docs/architecture.md`](../docs/architecture.md).

## Running locally

```bash
docker compose -f ../infrastructure/docker-compose.yml up -d   # MySQL :3307, Redis :6379

# First run only: the account you will log in with (there is no public sign-up)
export NIVA_BOOTSTRAP_ADMIN_EMAIL=admin@niva.local
export NIVA_BOOTSTRAP_ADMIN_PASSWORD='<choose a password, min 8 chars>'

./mvnw spring-boot:run                                          # dev profile by default, port 8080
```

Log in with `POST /api/v1/auth/login`, then use the `accessToken` with **Authorize** in Swagger UI
(<http://localhost:8080/swagger-ui/index.html>). In the dev profile the JWT signing key is
generated at startup, so tokens become invalid after every restart.

## Module structure

```
com.niva.backend
├── shared/          open module: config, security, tenancy, web (errors)
├── identity/        accounts, invites, roles, JWT + refresh tokens  (implemented)
├── hospital/        tenant registry, platform administration        (implemented)
├── notification/    outbox, templates, senders                      (implemented)
├── department/      departments                                     (implemented)
├── doctor/          profiles, working hours, slots                  (implemented)
├── audit/           who viewed or changed patient data               (implemented)
├── patient/         patient records                                 (implemented)
├── appointment/     booking lifecycle, reminders                    (implemented)
├── receptionist/    AI chat, tool API, audit                         (implemented)
```

Each module: base package = API for other modules; `web` (controllers, DTOs), `application`
(services, properties, jobs), `domain` (entities, repositories) are internal. Allowed
dependencies are declared in each module's `package-info.java` and verified by `ModularityTests`.

## Tests

```bash
./mvnw verify
```

| Kind | Examples | Needs Docker |
|---|---|---|
| Unit | `JwtConfigTests`, `UserTests`, `TenantContextTests` | No |
| Module boundaries | `ModularityTests` | No |
| Integration (`@IntegrationTest`) | `AuthFlowIntegrationTests`, `TenantIsolationIntegrationTests`, `BootstrapAdminInitializerTests`, `RefreshTokenCleanupJobTests`, `OpenApiDocsIntegrationTests` | Yes (skipped locally without Docker; always run on CI) |

Test support (`src/test/java/.../support`): `@IntegrationTest`, `TestFixtures` (create hospitals
and accounts, log in), and a test-only tenant-owned `TenantProbe` entity, with its own migration in
`src/test/resources/db/test-migration`, that exercises tenant isolation.

## Configuration

Profiles: base `application.yml` (production-safe defaults), `dev` (default, local),
`test`, `demo` (together with `dev`: sample hospital) and `prod` (required settings, safety checks, JSON logs; see
[deployment](../docs/deployment.md)).

| Variable | Default | Purpose |
|---|---|---|
| `SPRING_PROFILES_ACTIVE` | `dev` | Use `prod` in deployed environments |
| `NIVA_DB_URL` | `jdbc:mysql://localhost:3306/niva?...` (dev: port 3307) | JDBC URL |
| `NIVA_DB_USERNAME` / `NIVA_DB_PASSWORD` | `niva` / *(empty; dev: `niva`)* | Database credentials |
| `NIVA_DB_POOL_SIZE` | `10` | Hikari maximum pool size |
| `NIVA_REDIS_HOST` / `NIVA_REDIS_PORT` | `localhost` / `6379` | Redis; set `SPRING_DATA_REDIS_PASSWORD` if needed |
| `NIVA_JWT_PRIVATE_KEY_LOCATION` | — | PKCS#8 PEM private key, e.g. `file:/run/secrets/jwt-private.pem` (**required outside dev/test**) |
| `NIVA_JWT_PUBLIC_KEY_LOCATION` | — | Matching X.509 PEM public key |
| `NIVA_CORS_ALLOWED_ORIGINS` | `http://localhost:3000` | Comma-separated frontend origins |
| `NIVA_BOOTSTRAP_ADMIN_EMAIL` / `NIVA_BOOTSTRAP_ADMIN_PASSWORD` | — | Creates the first platform admin at startup, only while no platform admin exists |
| `NIVA_DEMO_PASSWORD` | random, printed in the log | Password of the demo accounts (`demo` profile only) |
| `NIVA_DEFAULT_COUNTRY_CODE` | `+91` | Added to patient phone numbers entered without one |
| `NIVA_FAMILY_SIZE` | `8` | Family members one patient's number may reach ([ADR-0024](../docs/adr/0024-family-members-under-one-number.md)) |
| `NIVA_BLOOD_REVEALS_PER_REQUESTER` | `5` | Donors' numbers one verified number may get a day ([ADR-0027](../docs/adr/0027-blood-finder.md)) |
| `NIVA_BLOOD_REVEALS_PER_DONOR` | `3` | Callers who may get one donor's number a day |
| `NIVA_AUDIT_RETENTION` | `365d` | How long the log of who viewed or changed patient data is kept |
| `NIVA_REMINDER_LEAD` | `24h` | How long before an appointment the reminder is sent |
| `NIVA_AI_RECEPTIONIST_URL` | `http://localhost:8000` | The AI receptionist service |
| `NIVA_AI_TOOL_CALLS_PER_MINUTE` | `120` | Limit for AI tool calls per hospital |
| `NIVA_INVITE_TTL` | `72h` | How long a staff invite can be accepted |
| `NIVA_NOTIFICATION_SENDER` | `log` (prod: `smtp`) | How messages are delivered. In dev, `log` prints them, including invite links |
| `NIVA_WHATSAPP_SENDER` | `none` (dev: `log`) | `twilio` sends WhatsApp messages to patients who opted in, with the `NIVA_TWILIO_*` account ([ADR-0028](../docs/adr/0028-whatsapp-messages-with-sms-fallback.md)) |
| `NIVA_WHATSAPP_TEMPLATES` | — | Twilio Content SIDs of approved templates, `TEMPLATE:LANGUAGE=HX...`, comma-separated; others go by SMS |
| `NIVA_WHATSAPP_MAX_ATTEMPTS` | `2` | Attempts on WhatsApp before the message goes by SMS |
| `NIVA_WEBHOOK_BASE_URL` | — | Public `https://` address where Twilio and Telegram reach the backend; without it no WhatsApp or Telegram message is received ([ADR-0029](../docs/adr/0029-conversations-on-whatsapp-and-telegram.md)) |
| `NIVA_TWILIO_AUTH_TOKEN` | — | The Twilio account's Auth Token, to check Twilio's webhook signatures |
| `NIVA_MESSENGER_CHAT_RETENTION` | `180d` | A WhatsApp number or Telegram chat is forgotten this long after its last message |
| `NIVA_TELEGRAM_CLIENT` | dev: `simulated` | Development only: `http` tries a real Telegram bot; production always uses `http` |
| `NIVA_LIVEKIT_URL` | — | Where browsers reach LiveKit, `wss://` in production; without it no voice calls are offered ([ADR-0030](../docs/adr/0030-voice-calls.md)) |
| `NIVA_LIVEKIT_INTERNAL_URL` | `NIVA_LIVEKIT_URL` | Where the voice agent reaches LiveKit |
| `NIVA_LIVEKIT_API_KEY`, `NIVA_LIVEKIT_API_SECRET` | — | LiveKit's key and secret (32 characters or more); the backend signs call tokens with them |
| `NIVA_VOICE_AGENT_URL` | `http://localhost:8100` | The voice agent |
| `NIVA_VOICE_MAX_CALL` | `15m` | A call ends after this long |
| `NIVA_SMS_SENDER` | `none` (dev: `log`) | `twilio` sends text messages; needs `NIVA_TWILIO_*`, see [deployment](../docs/deployment.md#text-messages) |
| `NIVA_NOTIFICATION_FROM` | `no-reply@niva.local` | Sender address |
| `NIVA_FRONTEND_BASE_URL` | `http://localhost:3000` | Base of links in messages |
| `NIVA_SMTP_HOST` / `NIVA_SMTP_PORT` / `NIVA_SMTP_USERNAME` / `NIVA_SMTP_PASSWORD` | `localhost` / `587` / — / — | Mail server for the `smtp` sender |
| `NIVA_SMTP_AUTH` / `NIVA_SMTP_STARTTLS` | `true` / `true` | Disable only for a local test mail server |
| `NIVA_CARE_HIGH_RESPONSE` / `NIVA_CARE_MEDIUM_RESPONSE` | `2m` / `15m` | An urgent case nobody has taken by then is escalated ([ADR-0023](../docs/adr/0023-care-queue.md)) |
| `NIVA_FORWARD_HEADERS_STRATEGY` | `none` (prod) | `framework` only behind a trusted proxy that overwrites `X-Forwarded-For` |

Generate a production key pair:

```bash
openssl genpkey -algorithm RSA -pkeyopt rsa_keygen_bits:2048 -out jwt-private.pem
openssl rsa -in jwt-private.pem -pubout -out jwt-public.pem
```

Keep the private key out of the repository (`*.pem` is git-ignored) and in a secret store.

Application settings (`niva.*`): token lifetimes, refresh cookie and login throttling
(`niva.identity.*`), JWT issuer and audience (`niva.security.jwt.*`), and scheduling
(`niva.scheduling.enabled`).

## Code conventions

- **Tenant-owned entities** declare
  `@TenantId @Column(name = "hospital_id", updatable = false) UUID hospitalId` and never filter
  by hospital manually. Hibernate stamps the value when the insert is flushed. Background code
  binds a tenant with `TenantContext.runAs(...)`. Avoid native SQL on tenant tables.
- **Authorization**: `@PreAuthorize("hasRole('...')")` with roles from `shared.security.Role`.
- **DTOs** are Java `record`s with Bean Validation annotations. Entities never leave their module.
- **Errors**: business errors extend `shared.web.ApiException` and are rendered as RFC 9457
  problem details.
- **Migrations**: `V<n>__<module>_<description>.sql`. Never edit a merged migration.
- **API docs**: every endpoint has `@Tag` and `@Operation`; public endpoints add an empty
  `@SecurityRequirements`.
- **Time**: inject `java.time.Clock` instead of calling `Instant.now()` in business logic.
- **Personal data**: mark fields with `@PersonalData` and override `toString` in records that have
  them (`PersonalDataTests` checks this). Never put such values in URLs, logs or exception messages.
- **Logging**: never log credentials, tokens or patient data.

## Endpoints (v1)

| Method | Path | Auth |
|---|---|---|
| POST | `/api/v1/auth/login` | Public |
| POST | `/api/v1/auth/refresh` | Refresh cookie |
| POST | `/api/v1/auth/logout` | Refresh cookie |
| GET | `/api/v1/users/me` | Bearer |
| POST, GET | `/api/v1/platform/hospitals`, `/{id}`, PATCH `/{id}/status` | PLATFORM_ADMIN |
| POST, GET | `/api/v1/platform/hospitals/{id}/admin-invites`, POST `/{inviteId}/resend`, `/revoke` | PLATFORM_ADMIN |
| GET | `/api/v1/hospital` | Hospital staff |
| POST, GET | `/api/v1/invites`, POST `/{id}/resend`, `/{id}/revoke` | HOSPITAL_ADMIN |
| POST | `/api/v1/invites/accept` | Public, rate limited |
| GET | `/api/v1/staff`, POST `/{id}/deactivate`, `/{id}/reactivate` | HOSPITAL_ADMIN |
| GET, POST, PUT, DELETE | `/api/v1/departments`, `/{id}` | Read: hospital staff. Write: HOSPITAL_ADMIN |
| GET, POST, PUT, DELETE | `/api/v1/doctors`, `/{id}` | Read: hospital staff. Write: HOSPITAL_ADMIN |
| GET | `/api/v1/doctors/me` | DOCTOR |
| GET, PUT | `/api/v1/doctors/{id}/availability` | Read: hospital staff. Write: HOSPITAL_ADMIN |
| GET, POST, DELETE | `/api/v1/doctors/{id}/exceptions` | Read: hospital staff. Write: HOSPITAL_ADMIN |
| GET | `/api/v1/doctors/{id}/slots?from=&to=` | Hospital staff |
| POST, GET, PUT | `/api/v1/patients`, `/{id}`, POST `/search` | HOSPITAL_ADMIN, RECEPTIONIST |
| GET, POST | `/api/v1/patients/{id}/export`, `/{id}/anonymize` | HOSPITAL_ADMIN |
| POST | `/api/v1/appointments` (optional `Idempotency-Key`), `/{id}/reschedule`, `/{id}/cancel` | HOSPITAL_ADMIN, RECEPTIONIST |
| GET | `/api/v1/appointments?from=&to=`, `/{id}` | Hospital staff; doctors see only their own |
| POST | `/api/v1/appointments/{id}/complete`, `/{id}/no-show` | Hospital staff; doctors only their own |
| GET | `/.well-known/jwks.json` | Public |
| GET | `/actuator/health` (`/liveness`, `/readiness`), `/actuator/info` | Public |
| * | `/api/v1/ai-tools/**` | Service token only ([ADR-0012](../docs/adr/0012-backend-issued-service-tokens.md)) |
| POST | `/api/v1/receptionist/sessions`, `/{id}/messages`, `/{id}/end` | HOSPITAL_ADMIN, RECEPTIONIST |
| GET | `/api/v1/receptionist/sessions`, `/{id}` | HOSPITAL_ADMIN, RECEPTIONIST |
| GET, PUT | `/api/v1/receptionist/settings` | HOSPITAL_ADMIN, RECEPTIONIST (read only) |
| GET | `/api/v1/receptionist/audit` | HOSPITAL_ADMIN |
| GET | `/api/v1/access-log?patientId=&actorId=&action=&from=&to=` | HOSPITAL_ADMIN |
| * | `/internal/**` | Closed |
