# Niva architecture

Status: living document, describes what is built. Last updated 2026-12-24.
The decisions behind this design are recorded as [ADRs](adr/README.md). Which features of the earlier
NIVA-AI prototype are built, partly built or missing is in [feature parity](feature-parity.md).

Niva is a **multi-tenant hospital platform**. Each hospital (tenant) manages its departments,
doctors, patients and appointments. An **AI receptionist** talks to patients and books
appointments on the hospital's behalf.

## 1. System overview

```mermaid
flowchart LR
    staff["Hospital staff<br/>(browser)"] --> fe["Next.js frontend"]
    ai["AI services<br/>Python FastAPI<br/>(AI receptionist)"] --> llm["LLM provider"]
    voice["Voice agent<br/>Python"] --> speech["Speech provider<br/>(Sarvam AI)"]
    ai --> redis
    staff -->|"REST /api/v1<br/>user JWT"| be["Backend<br/>Spring Boot modular monolith"]
    ai -->|"REST /api/v1/ai-tools<br/>service JWT"| be
    be -.->|"REST, backend JWT"| ai
    ai -.->|"JWKS"| be
    be --> mysql[("MySQL 8.4")]
    be --> redis[("Redis 7.4")]
    be --> notif["Notification providers<br/>(e-mail; SMS prepared)"]
    be -.->|"REST, backend JWT"| voice
    voice -->|"REST /api/v1/patient-chat<br/>patient JWT"| be
    patient["Patient<br/>(browser call)"] <-->|"WebRTC"| livekit["LiveKit"]
    voice <-->|"WebRTC"| livekit
```

| Component | Responsibility | Tech |
|---|---|---|
| Frontend | Staff and admin UI | Next.js |
| Backend | **System of record.** Tenants, users, departments, doctors, patients, appointments; all business rules; public and internal REST APIs | Java 25, Spring Boot 4.2, Spring Modulith 2.2 |
| AI services | Conversation handling, language understanding, LLM calls. Each service deploys independently | Python, FastAPI |
| MySQL | All persistent business data, owned by the backend | MySQL 8.4, Flyway |
| Redis | Ephemeral data: throttling and rate limits, running AI conversations | Redis 7.4 |
| Voice agent | Voice calls: listens in a LiveKit room, speaks the assistant's answers ([ADR-0030](adr/0030-voice-calls.md)) | Python, LiveKit SDK, Sarvam AI |
| LiveKit | Carries the audio of calls; self-hosted | LiveKit server |

Principles:

1. **The backend is the only writer of business data.** AI services act only through backend
   APIs, so every booking passes the same validation, tenant checks and audit as a staff booking.
2. **Tenant isolation by default.** Tenant-owned data is filtered by hospital automatically, and
   access fails closed when no tenant is known.
3. **One token issuer.** The backend issues every JWT. Other components verify them with its
   public key.
4. **Modules before microservices.** Business capabilities are modules inside one deployable,
   with boundaries enforced at build time.

## 2. Repository layout

```
Niva/
├── backend/          Spring Boot modular monolith
├── ai-services/      FastAPI services, one sub-directory each: AI receptionist, voice agent
├── frontend/         Next.js app
├── infrastructure/   docker-compose for development and demos, smoke test
├── docs/             this document, ADRs, deployment, API and module docs
└── .github/          CI workflows
```

## 3. Backend modules

Each direct sub-package of `com.niva.backend` is a Spring Modulith application module. Its
`package-info.java` declares the module and its `allowedDependencies`. `ModularityTests` verifies
them on every build.

| Module (package) | Responsibility | Owns (tables) | May depend on | Status |
|---|---|---|---|---|
| `shared` (open) | Cross-cutting infrastructure: security, tenancy, error handling, config | none | none | Implemented |
| `identity` | Identity and access management: accounts, credentials, roles, JWT/refresh lifecycle | `identity_users`, `identity_refresh_tokens`, `identity_invites`, `identity_password_resets`, `identity_mfa`, `identity_mfa_recovery_codes` | shared, audit, hospital, department | Implemented |
| `hospital` | Hospital management: tenant registry, status, time zone | `hospitals` | shared | Implemented |
| `department` | Clinical departments of a hospital | `departments` | shared | Implemented |
| `doctor` | Doctor profiles, department membership, weekly availability, time off, slot computation | `doctors`, `doctor_availability_rules`, `doctor_schedule_exceptions` | shared, hospital, identity, department | Implemented |
| `patient` | Patient records (contacts, demographics) | `patients` | shared, audit | Implemented |
| `audit` | Who viewed or changed patient data. Other modules report to it | `access_log` | shared | Implemented |
| `knowledge` | Texts a hospital has approved for patients (timings, visiting rules, fees) | `knowledge_documents` | shared | Implemented |
| `appointment` | Booking lifecycle; authority for availability and double-booking; queue of the day | `appointments`, `queue_tokens` | shared, audit, hospital, department, doctor, patient | Implemented |
| `receptionist` | AI receptionist: chat sessions (staff, website, WhatsApp, Telegram), transcripts, settings, tool API, audit, human handoff | `receptionist_sessions`, `receptionist_messages`, `receptionist_settings`, `receptionist_callbacks`, `receptionist_consents`, `ai_audit_log`, `messenger_chats`, `messenger_inbox` | shared, audit, hospital, department, doctor, patient, appointment, knowledge, notification, medicine, blood | Implemented |
| `medicine` | Medicine reminders entered by doctors and nurses; doses patients marked as taken | `medicine_reminders`, `medicine_doses_taken` | shared, audit, hospital, patient | Implemented |
| `blood` | Blood Finder: blood banks imported from a verified file; volunteer donors with consent; limited, recorded number reveals | `blood_banks`, `blood_donors`, `blood_contact_reveals` | shared, hospital, patient | Implemented |
| `notification` | Outbound messages reacting to domain events, delivery log, retries; WhatsApp to patients who opted in, with SMS fallback and delivery reports; staff outbox; Twilio signatures, Telegram bots and replies for conversations on messengers | `notifications`, `messaging_channels`, `whatsapp_opt_ins` | shared, identity, hospital, doctor, patient, appointment | Implemented |
| `demo` | Sample data, only with the `demo` profile, and the patients visitors can sign in as without a code. Writes the tables of other modules at startup, directly | none | shared, receptionist | Implemented |

[Diagrams and descriptions](modules/all-docs.adoc) of each module are generated from the code.

```mermaid
flowchart BT
    identity --> hospital & department & audit
    hospital --> shared
    department --> shared
    audit --> shared
    patient --> audit
    knowledge --> shared
    doctor --> department & identity & hospital
    appointment --> hospital & department & doctor & patient
    receptionist --> appointment & doctor & department & patient & hospital & knowledge & notification & medicine & blood
    medicine --> patient & hospital & audit
    blood --> patient & hospital & shared
    notification --> identity & appointment & doctor & patient & hospital
```

### 3.1 Inside a module

| Sub-package | Contains | Visibility |
|---|---|---|
| *(base)* | The module's API for other modules: facade services, DTOs, domain events | Public |
| `web` | REST controllers, request/response records (DTOs) | Internal |
| `application` | Use-case services (transactions, authorization), configuration properties, jobs | Internal |
| `domain` | JPA entities, enums, Spring Data repositories | Internal |

Rules, enforced or by convention:

1. Other modules may use only a module's **base package**. Sub-packages are internal (enforced).
2. Dependencies only along `allowedDependencies`, with no cycles (enforced).
3. No JPA associations across modules: reference by ID (`doctorId`), resolve through the API.
4. A module that only needs to *react* to another module uses **domain events**
   (`ApplicationEventPublisher` plus `@ApplicationModuleListener`), not a direct call. Example:
   notification reacts to `AppointmentBooked`.
5. `shared` holds no business logic and depends on no business module.

## 4. Data model

All tables use `BINARY(16)` UUID keys generated by the application, `DATETIME(6)` UTC timestamps
and an optimistic-lock `version`. Tables are owned by one module and prefixed where ambiguous.
Every tenant-owned table carries `hospital_id`.

```mermaid
erDiagram
    hospitals ||--o{ identity_users : "employs (null for platform admins)"
    identity_users ||--o{ identity_refresh_tokens : has
    hospitals ||--o{ departments : has
    hospitals ||--o{ doctors : employs
    departments ||--o{ doctors : groups
    identity_users |o--o| doctors : "login for (optional)"
    doctors ||--o{ doctor_availability_rules : "available in"
    doctors ||--o{ doctor_schedule_exceptions : "deviates by"
    hospitals ||--o{ patients : registers
    patients ||--o{ appointments : books
    doctors ||--o{ appointments : attends
    departments ||--o{ appointments : "for"
    hospitals ||--o{ receptionist_sessions : has
    hospitals ||--o| receptionist_settings : has
    receptionist_sessions ||--o{ receptionist_messages : contains
    receptionist_sessions ||--o{ ai_audit_log : "acted in"
    appointments ||--o{ notifications : triggers
```

| Table | Key columns | Notes |
|---|---|---|
| `hospitals` | `code` (unique), `name`, `status` (ACTIVE/SUSPENDED), `time_zone` | Tenant root; not tenant-filtered |
| `identity_users` | `hospital_id` (FK, null only for PLATFORM_ADMIN), `email` (globally unique), `password_hash`, `role`, `status` | Not tenant-filtered (login precedes tenant). Invariant enforced in `User` |
| `identity_refresh_tokens` | `user_id`, `family_id`, `token_hash` (unique), `expires_at`, `revoked_at` | Purged nightly after expiry |
| `identity_mfa`, `identity_mfa_recovery_codes` | `user_id`, `secret` (encrypted), `confirmed_at`, `last_used_step`; `code_hash` | Second login step |
| `identity_invites` | `hospital_id`, `email`, `role`, `department_id`, `token_hash` (unique), `expires_at`, `accepted_at`, `revoked_at`, `invited_by` | Single use. The raw token is generated at delivery and never stored |
| `departments` | `hospital_id`, `name` (unique per hospital), `description`, `active` | |
| `doctors` | `hospital_id`, `department_id`, `user_id` (nullable, unique), `full_name`, `specialization`, `consultation_minutes`, `active` | |
| `doctor_availability_rules` | `hospital_id`, `doctor_id`, `day_of_week`, `start_minute`, `end_minute` | Weekly hours in the hospital's time zone |
| `doctor_schedule_exceptions` | `hospital_id`, `doctor_id`, `kind` (TIME_OFF/EXTRA_HOURS), `start_date`, `end_date`, `start_minute`, `end_minute`, `reason` | Leave and extra hours |
| `patients` | `hospital_id`, `full_name`, `phone` (E.164, unique per hospital, null once anonymized), `anonymized_at`, `email`, `date_of_birth`, `gender`, `notes` | Personal data, marked `@PersonalData`, never logged |
| `appointments` | `hospital_id`, `patient_id`, `doctor_id`, `department_id`, `start_at`, `end_at`, `status` (BOOKED/CANCELLED/COMPLETED/NO_SHOW), `source` (STAFF/AI_RECEPTIONIST), `idempotency_key`, `reminder_due_at`, `active_start` (generated) | See below |
| `receptionist_sessions` | `hospital_id`, `channel` (STAFF/PATIENT), `started_by` (staff) or `verified_phone` (patient), `language`, `status` (ACTIVE/HANDOFF/ENDED), `last_intent`, `handoff_reason`, `last_activity_at` | |
| `receptionist_messages` | `hospital_id`, `session_id`, `position`, `author`, `content` | Transcript, purged after the retention period |
| `receptionist_settings` | `hospital_id` (unique), `enabled`, `widget_enabled`, `language`, `transcript_retention_days` | Defaults apply without a row |
| `receptionist_consents` | `hospital_id`, `session_id` (unique), `notice_version`, `recorded_by`, `agreed_at` | The caller agreed to the AI. Needed before the first message |
| `ai_audit_log` | `hospital_id`, `principal`, `session_id`, `tool`, `arguments` (masked), `outcome`, `result`, `correlation_id`, `duration_ms` | Audit trail of everything the AI did |
| `access_log` | `hospital_id`, `actor_type`, `actor_id`, `action`, `record_type`, `record_id`, `patient_id`, `correlation_id`, `created_at` | Append-only, ids only. See below |
| `notifications` | `hospital_id`, `recipient`, `channel`, `template`, `reference_id`, `variables`, `status`, `attempts`, `next_attempt_at`, `sent_at`, `last_error` | Outbox and delivery log |

**Cross-tenant integrity at database level.** Tenant tables reference each other with
*composite* foreign keys that include the tenant, for example
`appointments (hospital_id, doctor_id) → doctors (hospital_id, id)`, backed by a unique key on
`(hospital_id, id)`. An appointment can then never point at another hospital's doctor, even
through a bug.

**Slots.** Bookable slots aren't stored. `DoctorAvailability` derives them from weekly rules and
exceptions, in the hospital's time zone, and removes times reported by `BookedTimes`, an interface
the appointment module implements. Slots sit on a fixed grid from the start of each working period.

**Booking.** `Appointments` is the only way to change a booking, for staff and for the AI
receptionist. It locks the doctor's row, checks that the time is a scheduled future slot and
that nothing overlaps, then writes. `UNIQUE (doctor_id, active_start)` is the safety net in the database;
`active_start` is null for cancelled rows, which frees the slot. An `Idempotency-Key` returns the
first booking when a request is repeated. `BOOKED` can become `CANCELLED`, or after the start time
`COMPLETED` or `NO_SHOW`; those three are final.

**Access trail.** Every view and change of a patient record or an appointment, and every view of an AI conversation, is
recorded in `access_log` with the actor from the verified token. Changes are recorded in their own transaction, so neither
exists without the other. Views are recorded before the data is returned; repeated ones count once per person, record and
hour. Hospital admins search it at `/api/v1/access-log`. Entries hold ids, no names, and are deleted after a year.

**Encrypted columns.** Contact details, notes, reasons for visits, transcripts and message contents are encrypted by the
application. Names and phone numbers aren't, because staff search for them ([ADR-0019](adr/0019-encrypted-patient-details.md)).

**Copies and deletion.** Hospital admins export or anonymize a patient. Each module contributes what it stores through
`PatientDataSource`. An anonymized patient keeps an empty row for past appointments; the phone number can be used again.

**Migrations.** Flyway, `V<n>__<module>_<description>.sql`, one global sequence. Merged
migrations are never edited ([ADR-0004](adr/0004-flyway-schema-migrations.md)).

## 5. Multi-tenant isolation

Decision: [ADR-0007](adr/0007-multi-tenancy-shared-schema.md). Model: shared database, shared
schema, `hospital_id` discriminator column.

```mermaid
sequenceDiagram
    participant C as Client
    participant S as Security filter chain
    participant T as TenantContextFilter
    participant M as Module service
    participant H as Hibernate
    C->>S: request + Bearer JWT (hospital_id, roles)
    S->>S: verify signature, iss, aud, exp
    S->>T: authenticated JWT
    T->>T: bind TenantContext (ScopedValue) = hospital_id<br/>(PLATFORM_ADMIN → platform scope)
    T->>M: continue request inside scope
    M->>H: repository query
    H->>H: CurrentTenantIdentifierResolver → hospital_id<br/>adds "where hospital_id = ?" to every @TenantId entity,<br/>stamps hospital_id on insert
```

How it is enforced, in layers:

1. **Token.** Every tenant user's access token carries `hospital_id`. A token with a tenant role
   but no valid `hospital_id` is rejected with 403 before any controller runs.
2. **Request scope.** `TenantContextFilter` binds `TenantContext` (a Java 25 `ScopedValue`, so it
   cannot leak to the next request on the same thread) for exactly the duration of the request.
3. **Persistence.** Tenant-owned entities mark their `hospital_id` field with Hibernate
   `@TenantId`. Hibernate then adds the tenant predicate to *every* query, including JPQL and
   derived queries, and sets the value on insert. Module code never filters by tenant by hand.
4. **Fail closed.** With no scope bound (for example a background job that forgot to bind one),
   the resolver returns a sentinel that matches no rows, so tenant data is invisible rather than
   exposed.
5. **Platform scope.** `PLATFORM_ADMIN` requests run as Hibernate's *root* tenant (no filter).
   This is reserved for platform administration endpoints.
6. **Database.** FKs to `hospitals`, plus composite tenant FKs between tenant tables (§4).

Rules for module code:

- Tenant-owned entity: `@TenantId @Column(name = "hospital_id", updatable = false) UUID hospitalId`.
  The value is stamped when the insert is flushed.
- Background work (jobs, async listeners) must run inside
  `TenantContext.runAs(TenantScope.hospital(id), ...)`, iterating hospitals explicitly.
- Native SQL bypasses Hibernate's filter. Avoid it for tenant tables, or add the `hospital_id`
  predicate yourself and get the query reviewed.
- Tested by `TenantIsolationIntegrationTests`: two hospitals see only their own rows, the
  platform scope sees all, unscoped access sees none, and bad tokens are rejected.

## 6. Authentication and authorization

Decisions: [ADR-0003](adr/0003-self-issued-jwt-authentication.md),
[ADR-0008](adr/0008-account-provisioning-no-self-registration.md).

### 6.1 Authentication (users)

| | Access token | Refresh token |
|---|---|---|
| Format | JWT, RS256 | Opaque 256-bit random value |
| Lifetime | 15 min | 14 days, rotated on every use |
| Client storage | Memory; `Authorization: Bearer` | `HttpOnly; Secure; SameSite=Strict` cookie, path `/api/v1/auth` |
| Server storage | None | SHA-256 hash, `identity_refresh_tokens` |
| Claims | `iss`, `aud`, `sub` (user id), `iat`, `exp`, `jti`, `roles`, `ver` (token version), `hospital_id` (tenant users) | n/a |

```mermaid
sequenceDiagram
    participant C as Client
    participant B as Backend
    C->>B: POST /api/v1/auth/login {email, password}
    B-->>C: 200 {accessToken, user} + Set-Cookie niva_refresh
    C->>B: GET /api/v1/... Authorization: Bearer <access>
    B-->>C: 200 (scoped to the user's hospital)
    Note over C,B: access token expires
    C->>B: POST /api/v1/auth/refresh (cookie)
    B-->>C: 200 {new accessToken} + new cookie (previous one revoked)
    C->>B: POST /api/v1/auth/logout (cookie)
    B-->>C: 204 (session revoked, cookie cleared)
```

- **Rotation and reuse detection.** Each login creates a token family (one session). Presenting
  an already-rotated refresh token revokes the whole family.
- **Second step.** Administrators get `202` and a challenge after the password, and tokens only after a code from an
  authenticator app ([ADR-0017](adr/0017-second-login-step-for-administrators.md)).
- **Lockout.** 5 failed logins per email or 20 per client address in 15 minutes return 429 (Redis). Attempts are counted
  before the check, and a login counts as failed until its last step is done.
- **Changing the password.** `POST /auth/password` needs the current one and ends all other sessions.
- **Forgotten passwords.** `POST /auth/password-reset` always answers 202 and looks the account up afterwards, so neither
  the content nor the duration of the answer tells whether it exists. The e-mailed link works once, for one hour. Only the
  hash of its token is stored. Using it ends all sessions. Limits: 3 requests per address and 10 per IP in an hour.
- **Passwords.** BCrypt via `DelegatingPasswordEncoder`; 8 characters to 72 bytes.
- **Provisioning.** No public sign-up ([ADR-0008](adr/0008-account-provisioning-no-self-registration.md)).
  The first `PLATFORM_ADMIN` is created at startup from `NIVA_BOOTSTRAP_ADMIN_EMAIL` and
  `NIVA_BOOTSTRAP_ADMIN_PASSWORD`, only while none exists. Everyone else accepts a single-use
  invite (72 h by default): platform admins onboard a hospital and invite its administrators;
  hospital admins invite doctors and receptionists into their own hospital.
- **Revocation.** Deactivating a staff account or suspending a hospital takes effect with the next request: every token
  is checked against the account's version and the hospital's status
  ([ADR-0015](adr/0015-immediate-access-revocation.md)). Refresh and login fail as well.
- **Keys.** Production loads a PEM key pair (`NIVA_JWT_*_KEY_LOCATION`) and refuses to start
  without one. Dev and test use a throwaway key. `kid` is the key's RFC 7638 thumbprint.

### Browser protection

- The API answers with `Content-Security-Policy: default-src 'none'`, `nosniff`, `no-store`, `X-Frame-Options: DENY`,
  `Referrer-Policy: no-referrer` and, over HTTPS, HSTS.
- The frontend's policy allows scripts only with the nonce of the response (`src/proxy.ts`), requests only to itself and the
  API, and framing only for the patient chat.
- `security-ci.yml` scans dependencies, images and the history for vulnerabilities and secrets, weekly as well.

### 6.2 Authorization

Role-based, always within the tenant boundary of §5.

| Role | Scope | Intended capabilities |
|---|---|---|
| `PLATFORM_ADMIN` | All hospitals (root) | Onboard, suspend and configure hospitals; create hospital admins |
| `HOSPITAL_ADMIN` | Own hospital | Departments, doctors, staff accounts, hospital settings |
| `DOCTOR` | Own hospital | Own schedule, own appointments, relevant patient records |
| `RECEPTIONIST` | Own hospital | Patients, appointments, AI-receptionist handoffs |

- The `roles` claim becomes `ROLE_*` authorities. Endpoints and services declare requirements
  with `@PreAuthorize("hasRole('HOSPITAL_ADMIN')")` (method security is enabled).
- URL rules only distinguish public, authenticated, `/api/v1/ai-tools/**` (service tokens only) and
  `/api/v1/patient-chat/**` (tokens of verified patients only). `/api/v1/public/**` is for visitors of a hospital's website.
  `/internal/**` stays closed.
- Patients are records, not users. On the website they prove their phone number for one conversation
  ([ADR-0016](adr/0016-patient-chat-with-verified-phone.md)).
- 401 and 403 responses from the filter chain and from method security are RFC 9457 problem
  details. 401 also carries the RFC 6750 `WWW-Authenticate: Bearer` challenge.

## 7. Java ↔ Python communication

Decision: [ADR-0012](adr/0012-backend-issued-service-tokens.md) (replaces ADR-0009),
[ADR-0006](adr/0006-python-fastapi-ai-services.md).

| Direction | Purpose | Endpoint space | Token audience and scope |
|---|---|---|---|
| Backend → AI service | One conversation turn | Service-defined `/v1/...` | `niva-ai`, `receptionist-chat` |
| AI service → backend | Tools: look up doctors, check slots, book | `/api/v1/ai-tools/**` | `niva-ai-tools`, `ai-tools` |

The backend signs both tokens with its own key. They live three minutes and carry `hospital_id` and
`session_id`. With each turn the backend passes the AI service a tool token for exactly that
hospital and conversation, so the AI service holds no credential of its own and can do nothing
between conversations. The audience keeps token types apart: user tokens don't open the tool API,
and service tokens don't open anything else. The tool API has its own security filter chain, a rate
limit per hospital, and writes every call to `ai_audit_log` with names and phone numbers masked.

Transport rules: JSON over HTTPS; explicit connect and read timeouts on every call (Spring
`RestClient`); retries only for idempotent operations; booking calls carry an `Idempotency-Key`;
errors are problem details in both directions; `X-Correlation-Id` is passed on and logged by every service; each API is versioned (`/v1`).

## 8. AI receptionist workflow

Decisions: [ADR-0010](adr/0010-ai-receptionist-tool-based-integration.md),
[ADR-0013](adr/0013-ai-receptionist-conversation-design.md).

The first channel is text chat, opened by hospital staff in the frontend. The conversation loop and
the LLM live in the Python `ai-receptionist` service. Every fact it states and every change it makes
goes through the backend's tool API. The LLM never sees the database.

```mermaid
sequenceDiagram
    actor U as Front desk (chat panel)
    participant BE as Backend, receptionist module
    participant AI as ai-receptionist (FastAPI)
    participant LLM as LLM provider
    U->>BE: POST /receptionist/sessions/{id}/messages (user JWT)
    BE->>AI: POST /v1/chat (chat token, tool token)
    Note over AI: emergency? asked for a person? answer to a pending question?
    loop until the model answers or proposes a change
        AI->>LLM: history + tools
        LLM-->>AI: tool call
        AI->>BE: /api/v1/ai-tools/... (tool token), audited
    end
    AI-->>BE: "Please confirm: Dr. Rao, Tuesday 09:00 ...? (yes/no)"
    BE-->>U: reply, stored in the transcript
    U->>BE: "yes"
    BE->>AI: POST /v1/chat
    AI->>BE: find-or-create patient, book (Idempotency-Key)
    AI-->>BE: "Your appointment is booked"
```

Guardrails:

- **Backend authority.** Slot availability, double-booking prevention, patient matching and all
  validation are enforced in the backend modules, never trusted from the AI.
- **Confirmation in code.** The model can only propose a change. The service reads the facts from the
  backend, asks the caller, and carries out exactly what was shown, only after a clear yes.
  "Yes, but at 11" is not a yes.
- **Looked-up facts only** ([ADR-0021](adr/0021-ai-changes-rest-on-looked-up-facts.md)). A proposal may use only
  times and appointments that tools returned in this conversation, and a phone number the caller wrote. Otherwise the
  model gets a refusal with the reason.
- **Audit.** Every tool call is recorded in `ai_audit_log`, linked to the conversation.
- **Human handoff.** Emergency words and requests for a person are recognised without the model. The
  model can also hand over, and the service does so when it gets stuck. The conversation then has
  the status `HANDOFF` until staff end it.
- **Checked replies.** Doses, medicines and guessed diagnoses, and claims that something was booked or
  cancelled, are withheld before the caller sees them, in all three languages.
- **Data minimisation.** Transcripts are deleted after the hospital's retention period (default 30
  days, 0 stores none). The service's own copy in Redis expires an hour after the last message.
  What the caller types, including names and phone numbers, does go to the configured LLM
  provider, so a hospital needs a data-processing agreement with that provider before using it.
- **Idempotency.** A confirmed booking has a fixed `Idempotency-Key`; cancelling and moving give the same answer
  again. So every tool call is retried after a lost answer.

### Patients on the hospital's website

Decision: [ADR-0016](adr/0016-patient-chat-with-verified-phone.md).

```mermaid
sequenceDiagram
    participant P as Patient (widget)
    participant BE as Backend
    participant AI as ai-receptionist
    P->>BE: POST /public/hospitals/{slug}/verifications (phone, language)
    BE-->>P: code by SMS
    P->>BE: POST .../verifications/{id}/confirm (code)
    BE-->>P: token for one conversation
    P->>BE: POST /patient-chat/messages (patient token)
    BE->>AI: message, tool token, verified phone
    AI->>BE: tools, refused for any other phone number
    BE-->>P: reply
```

Patients reach it at `/care/{slug}` of the web app, linked from its start page, or in a frame on the hospital's website.
`/care/{slug}` offers four services: **Talk to Niva** (the conversation), **Messages** (what the hospital sent, and whether it
could be sent), **My Care** (appointments and tokens) and **Blood Finder** (the hospital's blood banks, and volunteer donors who agreed, see
[ADR-0027](adr/0027-blood-finder.md)). One code opens all of them; the blood banks need none.
The same token opens `/api/v1/my-care/**`, where patients see, book, move and cancel their own appointments without the
assistant, and see their queue token on the day. If a message sounds like an emergency, the answer has `emergency: true` and the page shows the number to call in all three
languages.

The conversation is the same as for staff, but bound to the verified number. Handoffs appear in the staff's list with that
number, so that somebody can call back.

## 9. Notifications

Decision: [ADR-0011](adr/0011-transactional-notification-outbox.md).

- Domain events are handled synchronously by writing an outbox row (`notifications`) in the
  publisher's transaction. A scheduled dispatcher delivers it with retries and backoff.
- `NotificationSender` delivers e-mail (`log` for development, `smtp`), `SmsSender` text messages (`log` for
  development, `twilio`). Without an `SmsSender`, SMS are recorded as `SKIPPED`. A number the provider refuses isn't tried
  again. `SENT` means accepted by the provider, not delivered.
- **Languages.** Each template exists in English, Hindi and Kannada (`notification-templates/<language>/`). Patients get
  the language in their record, otherwise the hospital's, which also applies to staff. Hospital admins set it under
  Settings. A patient registered by the AI receptionist keeps the language of that conversation.
- Templates are text files in `resources/notification-templates`. Rows hold no invite tokens, and
  template values are cleared after delivery. Provider credentials come only from the environment.

## 10. API conventions

- Public API: `/api/v1`. Internal service API: `/api/v1/ai-tools`. Breaking changes require a new
  version.
- JSON in camelCase. IDs are UUID strings; timestamps are ISO-8601 UTC. Appointment times are
  presented in the hospital's time zone.
- Errors: RFC 9457 problem details (`type`, `title`, `status`, `detail`, plus `errors` for
  validation) from controllers *and* from the security filter chain. Unexpected errors return a
  generic 500 and are logged server-side only.
- Validation: Jakarta Bean Validation on request records. Business errors extend `ApiException`.
  Optimistic-lock conflicts return 409.
- OpenAPI via springdoc: every endpoint carries `@Tag` and `@Operation`; public ones add an empty
  `@SecurityRequirements`. Swagger UI is dev only.

## 11. Configuration and environments

| Profile | Purpose | Highlights |
|---|---|---|
| *(base)* `application.yml` | Shared, production-safe defaults | No secrets. `NIVA_*` env vars. Readiness checks DB and Redis |
| `dev` (default) | Local development | Docker Compose ports, throwaway JWT key, Swagger, non-`Secure` cookie |
| `test` | Automated tests | Testcontainers, test-only migrations, scheduling off |
| `demo` (with `dev`) | Trying it out | Sample hospital with an account per role |
| `prod` | Deployed environments | Required settings without defaults, `ProductionGuard`, JSON logs (ECS). See [deployment](deployment.md) |

The full variable list is in [`backend/README.md`](../backend/README.md#configuration).

## 12. Testing, CI and operations

- **Tests:**
  - **Unit tests:** domain invariants, JWT, tenant context.
  - **`ModularityTests`:** module boundaries and the expected module list.
  - **`@IntegrationTest` suites:** real MySQL and Redis via Testcontainers. They are skipped
    locally without Docker and always run on CI.
  - **AI service:** pytest with a simulated backend and simulated provider HTTP.
  - **Frontend:** Vitest, and Playwright against a simulated backend with the real refresh token rules.
  - **Smoke test** (`infrastructure/smoke_test.py`): all real services together, in Docker Compose.
- CI: GitHub Actions runs each service's checks when it changes, and the smoke test on every push.
- Actuator: `health` (liveness and readiness; readiness includes DB and Redis) and `info` (build
  info). Details are hidden.
- Scheduled jobs must be idempotent, since every instance runs them. Current jobs: purging expired
  tokens, transcripts, old notifications and old access log entries, sending notifications and reminders.

## 13. Known gaps and next steps

- **More channels for patients.** Besides the website, telephony and WhatsApp are possible. They can use the same
  verification.
- **SMS.** Twilio doesn't report back whether a message arrived. Registered senders in India (DLT) need setup outside of
  Niva, see [deployment](deployment.md#text-messages).
- **Families.** A phone number belongs to one patient per hospital, so relatives can't share one, and whoever
  holds the phone can manage its appointments.
- **AI word lists.** "Yes" and emergencies are recognised by fixed lists per language, which need review by native
  speakers and clinicians before real use. So do the Hindi and Kannada message templates.
- **Operations.** Hosting, metrics, tracing, alerting and backups are not decided.
