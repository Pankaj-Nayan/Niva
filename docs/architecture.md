# Niva architecture

Status: living document, Phase 1 (architecture and backend foundation). Last updated 2026-12-21.
The decisions behind this design are recorded as [ADRs](adr/README.md).

Niva is a **multi-tenant hospital platform**. Each hospital (tenant) manages its departments,
doctors, patients and appointments. An **AI receptionist** talks to patients and books
appointments on the hospital's behalf.

## 1. System overview

```mermaid
flowchart LR
    staff["Hospital staff<br/>(browser)"] --> fe["Next.js frontend"]
    patient["Patient<br/>(phone / chat)"] --> chan["Channel provider<br/>(telephony / messaging)"]
    chan --> ai["AI services<br/>Python FastAPI<br/>(AI receptionist)"]
    fe -->|"REST /api/v1<br/>user JWT"| be["Backend<br/>Spring Boot modular monolith"]
    ai -->|"REST /internal/v1<br/>service JWT"| be
    be -.->|"REST, backend JWT"| ai
    ai -.->|"JWKS"| be
    be --> mysql[("MySQL 8.4")]
    be --> redis[("Redis 7.4")]
    be --> notif["Notification providers<br/>(SMS / e-mail / WhatsApp)"]
```

| Component | Responsibility | Tech |
|---|---|---|
| Frontend | Staff and admin UI | Next.js |
| Backend | **System of record.** Tenants, users, departments, doctors, patients, appointments; all business rules; public and internal REST APIs | Java 25, Spring Boot 4.2, Spring Modulith 2.2 |
| AI services | Conversation handling, language understanding, LLM calls. Each service deploys independently | Python, FastAPI |
| MySQL | All persistent business data, owned by the backend | MySQL 8.4, Flyway |
| Redis | Ephemeral data: login throttling, later caching and rate limits | Redis 7.4 |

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
├── ai-services/      FastAPI services, one sub-directory each (first: AI receptionist)
├── frontend/         Next.js app
├── infrastructure/   docker-compose for local development (deployment config later)
├── docs/             this document + ADRs
└── .github/          CI workflows
```

## 3. Backend modules

Each direct sub-package of `com.niva.backend` is a Spring Modulith application module. Its
`package-info.java` declares the module and its `allowedDependencies`. `ModularityTests` verifies
them on every build.

| Module (package) | Responsibility | Owns (tables) | May depend on | Status |
|---|---|---|---|---|
| `shared` (open) | Cross-cutting infrastructure: security, tenancy, error handling, config | none | none | Implemented |
| `identity` | Identity and access management: accounts, credentials, roles, JWT/refresh lifecycle | `identity_users`, `identity_refresh_tokens`, `identity_invites` | shared, hospital, department | Implemented |
| `hospital` | Hospital management: tenant registry, status, time zone | `hospitals` | shared | Implemented |
| `department` | Clinical departments of a hospital | `departments` | shared | Implemented |
| `doctor` | Doctor profiles, department membership, weekly availability, time off, slot computation | `doctors`, `doctor_availability_rules`, `doctor_schedule_exceptions` | shared, hospital, identity, department | Implemented |
| `patient` | Patient records (contacts, demographics) | `patients` | shared | Implemented |
| `appointment` | Booking lifecycle; authority for availability and double-booking | `appointments` | shared, hospital, department, doctor, patient | Implemented |
| `receptionist` | AI receptionist tool API, conversation and action audit, human handoff | `receptionist_conversations`, `receptionist_actions` | shared, hospital, department, doctor, patient, appointment | Declared |
| `notification` | Outbound messages reacting to domain events, delivery log, retries | `notifications` | shared, identity, hospital, doctor, patient, appointment | Implemented |

"Declared" means the module, its responsibility and its dependency rules are in place. Its
entities, endpoints and migrations are built together with its feature, from the specified
requirements. The planned schema is in §4.

```mermaid
flowchart BT
    identity --> hospital & department
    hospital --> shared
    department --> shared
    patient --> shared
    doctor --> department & identity & hospital
    appointment --> hospital & department & doctor & patient
    receptionist --> appointment & doctor & department & patient & hospital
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
    hospitals ||--o{ receptionist_conversations : handles
    patients |o--o{ receptionist_conversations : "identified in"
    receptionist_conversations ||--o{ receptionist_actions : records
    receptionist_actions |o--o| appointments : "created/changed"
    appointments ||--o{ notifications : triggers
```

| Table | Key columns | Notes |
|---|---|---|
| `hospitals` ✅ | `code` (unique), `name`, `status` (ACTIVE/SUSPENDED), `time_zone` | Tenant root; not tenant-filtered |
| `identity_users` ✅ | `hospital_id` (FK, null only for PLATFORM_ADMIN), `email` (globally unique), `password_hash`, `role`, `status` | Not tenant-filtered (login precedes tenant). Invariant enforced in `User` |
| `identity_refresh_tokens` ✅ | `user_id`, `family_id`, `token_hash` (unique), `expires_at`, `revoked_at` | Purged nightly after expiry |
| `identity_invites` ✅ | `hospital_id`, `email`, `role`, `department_id`, `token_hash` (unique), `expires_at`, `accepted_at`, `revoked_at`, `invited_by` | Single use. The raw token is generated at delivery and never stored |
| `departments` ✅ | `hospital_id`, `name` (unique per hospital), `description`, `active` | |
| `doctors` ✅ | `hospital_id`, `department_id`, `user_id` (nullable, unique), `full_name`, `specialization`, `consultation_minutes`, `active` | |
| `doctor_availability_rules` ✅ | `hospital_id`, `doctor_id`, `day_of_week`, `start_minute`, `end_minute` | Weekly hours in the hospital's time zone |
| `doctor_schedule_exceptions` ✅ | `hospital_id`, `doctor_id`, `kind` (TIME_OFF/EXTRA_HOURS), `start_date`, `end_date`, `start_minute`, `end_minute`, `reason` | Leave and extra hours |
| `patients` ✅ | `hospital_id`, `full_name`, `phone` (E.164, unique per hospital), `email`, `date_of_birth`, `gender`, `notes` | Personal data, marked `@PersonalData`, never logged |
| `appointments` ✅ | `hospital_id`, `patient_id`, `doctor_id`, `department_id`, `start_at`, `end_at`, `status` (BOOKED/CANCELLED/COMPLETED/NO_SHOW), `source` (STAFF/AI_RECEPTIONIST), `idempotency_key`, `reminder_due_at`, `active_start` (generated) | See below |
| `receptionist_conversations` | `hospital_id`, `channel`, `external_ref`, `patient_id` (nullable), `status`, `started_at`, `ended_at`, `handoff_reason` | |
| `receptionist_actions` | `hospital_id`, `conversation_id`, `tool`, `request_summary`, `outcome`, `appointment_id` (nullable) | Audit trail of everything the AI did |
| `notifications` ✅ | `hospital_id`, `recipient`, `channel`, `template`, `reference_id`, `variables`, `status`, `attempts`, `next_attempt_at`, `sent_at`, `last_error` | Outbox and delivery log |

✅ = implemented in Phase 1. The others are the planned design. Columns are finalised when each
feature is specified.

**Cross-tenant integrity at database level.** Planned tenant tables reference each other with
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
| Claims | `iss`, `aud`, `sub` (user id), `iat`, `exp`, `jti`, `roles`, `hospital_id` (tenant users) | n/a |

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
- **Throttling.** 5 failed logins per email or 20 per IP in 15 minutes returns 429 (Redis).
- **Passwords.** BCrypt via `DelegatingPasswordEncoder`; 8 characters to 72 bytes.
- **Provisioning.** No public sign-up ([ADR-0008](adr/0008-account-provisioning-no-self-registration.md)).
  The first `PLATFORM_ADMIN` is created at startup from `NIVA_BOOTSTRAP_ADMIN_EMAIL` and
  `NIVA_BOOTSTRAP_ADMIN_PASSWORD`, only while none exists. Everyone else accepts a single-use
  invite (72 h by default): platform admins onboard a hospital and invite its administrators;
  hospital admins invite doctors and receptionists into their own hospital.
- **Suspension.** Staff of a suspended hospital can neither log in nor refresh. Deactivating a
  staff account also ends its sessions.
- **Keys.** Production loads a PEM key pair (`NIVA_JWT_*_KEY_LOCATION`) and refuses to start
  without one. Dev and test use a throwaway key. `kid` is the key's RFC 7638 thumbprint.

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
- URL rules only distinguish public, authenticated and `/internal/**` (closed until service
  authentication is implemented).
- Patients are records, not users. Patient self-service login is out of scope until specified.
- 401 and 403 responses from the filter chain and from method security are RFC 9457 problem
  details. 401 also carries the RFC 6750 `WWW-Authenticate: Bearer` challenge.

## 7. Java ↔ Python communication

Decision: [ADR-0009](adr/0009-service-to-service-authentication.md),
[ADR-0006](adr/0006-python-fastapi-ai-services.md).

| Direction | Purpose | Endpoint space | Authentication |
|---|---|---|---|
| AI service → backend | The AI receptionist uses backend "tools": look up doctors, check slots, book | `/internal/v1/receptionist/...` | **Service JWT** signed by the AI service with *its own* private key; the backend verifies it with the service's registered public key |
| Backend → AI service | Synchronous AI features started by staff (for example summarise a conversation) | Service-defined `/v1/...` | User-initiated: forward the user's access token. System calls: a short-lived backend JWT with `aud=niva-ai` |

Service JWT (AI → backend), modelled on the OAuth2 `private_key_jwt` client assertion:

- Header `alg=RS256` (or `ES256`), `kid` of the service key.
- Claims: `iss` = service id (for example `ai-receptionist`), `aud=niva-backend-internal`,
  `hospital_id` (the tenant the conversation belongs to), `exp` at most 60 s after `iat`,
  a unique `jti`, and `scope` (for example `receptionist.tools`).
- The backend keeps a registry of allowed services, mapping each to its public key or JWKS URL and
  its permitted scopes. Internal requests get the tenant scope from `hospital_id`, exactly like
  user requests, and are authorised by scope.
- No shared secrets. A leaked AI service key can only call that service's scoped tools for the
  hospital it names, and it can be revoked independently.

Transport rules: JSON over HTTPS; explicit connect and read timeouts on every call (Spring
`RestClient`); retries only for idempotent operations; booking calls carry an `Idempotency-Key`;
errors are problem details in both directions; each API is versioned (`/v1`).

## 8. AI receptionist workflow

Decision: [ADR-0010](adr/0010-ai-receptionist-tool-based-integration.md).

The conversation loop (speech or text, intent, dialogue state, LLM) lives in the Python
`ai-receptionist` service. Every fact it states and every action it takes goes through the
backend's receptionist tool API. The LLM never sees the database and never writes data.

```mermaid
sequenceDiagram
    actor P as Patient
    participant CH as Channel provider
    participant AI as ai-receptionist (FastAPI)
    participant BE as Backend /internal/v1/receptionist
    participant AP as appointment module
    participant N as notification module
    P->>CH: call / message
    CH->>AI: webhook (hospital resolved from the dialled number / channel)
    AI->>BE: start conversation (service JWT, hospital_id)
    BE-->>AI: conversationId, hospital info (name, hours, departments)
    loop dialogue
        P->>AI: "I need a cardiologist next Tuesday"
        AI->>AI: LLM: intent + slots
        AI->>BE: tool: find doctors (department, date)
        BE-->>AI: doctors + free slots
        AI->>P: offers slots
    end
    P->>AI: confirms slot, gives name + phone
    AI->>BE: tool: find-or-create patient (phone, name)
    AI->>BE: tool: book appointment (Idempotency-Key)
    BE->>AP: book (validates availability, locks slot)
    AP-->>BE: AppointmentBooked event
    BE-->>AI: confirmation
    AI->>P: confirmation read back
    AP--)N: AppointmentBooked → SMS/WhatsApp confirmation
    AI->>BE: end conversation (summary, outcome)
```

Guardrails:

- **Backend authority.** Slot availability, double-booking prevention, patient matching and all
  validation are enforced in the backend modules, never trusted from the AI.
- **Least privilege.** The receptionist scope allows only the listed tools, within one hospital.
  There are no generic CRUD endpoints.
- **Audit.** Every tool call is recorded in `receptionist_actions` with its outcome, linked to
  the conversation.
- **Human handoff.** Low confidence, an explicit request, or an emergency keyword ends the AI
  flow. The conversation is flagged for a receptionist (`status=HANDOFF`). The AI receptionist
  gives no medical advice.
- **Data minimisation.** Only the fields needed for the dialogue go to the LLM provider. Patient
  identifiers are not stored in prompts or logs. Transcript retention is configurable per hospital
  (to be decided).
- **Idempotency.** Booking requests carry an `Idempotency-Key`, so channel retries cannot
  double-book.

Open product questions (they block implementation, not design): channels and provider (voice
telephony, WhatsApp, web chat), supported languages, the LLM provider and data-processing
agreement, the patient identity verification policy, transcript retention, and which actions the
AI may take without staff confirmation.

## 9. Notifications

Decision: [ADR-0011](adr/0011-transactional-notification-outbox.md).

- Domain events are handled synchronously by writing an outbox row (`notifications`) in the
  publisher's transaction. A scheduled dispatcher delivers it with retries and backoff.
- `NotificationSender` is the provider interface: `log` for development, `smtp` for e-mail. A
  channel without a provider (SMS today) is recorded as `SKIPPED`.
- Templates are text files in `resources/notification-templates`. Rows hold no invite tokens, and
  template values are cleared after delivery. Provider credentials come only from the environment.

## 10. API conventions

- Public API: `/api/v1`. Internal service API: `/internal/v1`. Breaking changes require a new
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
| `prod` | Deployed environments | Structured JSON logs (ECS), forwarded-header strategy via env |

The full variable list is in [`backend/README.md`](../backend/README.md#configuration).

## 12. Testing, CI and operations

- **Tests:**
  - **Unit tests:** domain invariants, JWT, tenant context.
  - **`ModularityTests`:** module boundaries and the expected module list.
  - **`@IntegrationTest` suites:** real MySQL and Redis via Testcontainers. They are skipped
    locally without Docker and always run on CI.
- CI: GitHub Actions runs `./mvnw verify` on every change under `backend/`.
- Actuator: `health` (liveness and readiness; readiness includes DB and Redis) and `info` (build
  info). Details are hidden.
- Scheduled jobs must be idempotent, since every instance runs them. Current job: nightly purge
  of expired refresh tokens.

## 13. Roadmap and open items

Phase 1 (this document plus the foundation) is complete. Next, each item needs its product
requirements first:

1. Hospital onboarding: platform-admin endpoints for hospitals, and creating the first hospital
   admin.
2. Staff account management by hospital admins (identity).
3. Departments, doctors and schedules.
4. Patients.
5. Appointments: availability, booking rules, cancellation policy.
6. Service-to-service authentication and the receptionist tool API, then the `ai-receptionist`
   FastAPI service.
7. Notifications: channels and provider.
8. Frontend scaffold and staff UI.
9. Deployment target, production secrets and observability.
