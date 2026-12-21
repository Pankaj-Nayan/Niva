# Niva architecture

Status: living document. Last updated 2026-12-21.
Decisions and their rationale are recorded as [ADRs](adr/README.md); this document describes the
resulting system.

## 1. System overview

```mermaid
flowchart LR
    browser["Browser"] --> fe["Next.js frontend"]
    fe -->|"REST + Bearer JWT<br/>refresh cookie"| be["Backend<br/>Spring Boot modular monolith"]
    be -->|"REST + forwarded JWT"| ai["AI services<br/>Python FastAPI"]
    ai -.->|"GET /.well-known/jwks.json<br/>(verify JWTs locally)"| be
    be --> mysql[("MySQL 8.4")]
    be --> redis[("Redis 7.4")]
```

| Component | Responsibility | Tech |
|---|---|---|
| Frontend | UI, session handling in the browser | Next.js |
| Backend | System of record: users, auth, business modules, public REST API | Java 25, Spring Boot 4.2, Spring Modulith |
| AI services | Model inference / AI workflows, each an independent deployable | Python, FastAPI |
| MySQL | Primary relational store, owned by the backend | MySQL 8.4, Flyway |
| Redis | Ephemeral state: throttling counters, caching | Redis 7.4 |

Principles:

- **The backend is the system of record.** AI services never access the backend database; they
  receive what they need in requests and keep their own storage if they need any.
- **One identity provider.** The backend issues all JWTs. Every other component verifies them
  with the backend's public key (JWKS) and never needs a shared secret.
- **Modules before microservices.** Business capabilities start as modules inside the monolith.
  A module is extracted into a service only when there is a concrete scaling or ownership need.

## 2. Repository layout

```
Niva/
├── backend/          Spring Boot modular monolith
├── ai-services/      FastAPI services (one sub-directory per service)
├── frontend/         Next.js app
├── infrastructure/   docker-compose for local development (deployment config later)
├── docs/             this document + ADRs
└── .github/          CI workflows
```

## 3. Backend

### 3.1 Module structure

Packages are organised **by module (business capability)**, not by technical layer. Each direct
sub-package of `com.niva.backend` is a Spring Modulith application module.

```
com.niva.backend
├── NivaBackendApplication
├── shared/                 OPEN module: cross-cutting infrastructure only, no business logic
│   ├── config/             clock, OpenAPI, scheduling
│   ├── security/           security filter chain, JWT keys/encoder/decoder, CORS
│   └── web/                ApiException + global problem-details error handling
└── identity/               user accounts, credentials, JWT/refresh-token lifecycle
    ├── domain/             entities, enums, Spring Data repositories
    ├── application/        use-case services, token issuing, throttling, jobs
    └── web/                REST controllers and request/response records
```

New business modules follow the same `domain / application / web` shape.

Rules, enforced by `ModularityTests` (`ApplicationModules.verify()`) on every build:

1. A module may use another module only through that module's **base package** (its API).
   Sub-packages (`domain`, `application`, `web`, ...) are internal.
2. No dependency cycles between modules.
3. `shared` may be used by every module and must not depend on any business module.
4. No JPA associations across modules; reference other modules' data by ID only.
5. Prefer domain events (`ApplicationEventPublisher`, Spring Modulith) over direct calls when a
   module only needs to *react* to something that happened in another module.

The caller's identity reaches every module through the verified JWT: `sub` is the user's UUID
and `roles` holds their roles. Modules do not call into `identity` to find out who the caller is.

### 3.2 Persistence

- **MySQL 8.4**, schema managed only by **Flyway** (`src/main/resources/db/migration`).
  Hibernate runs with `ddl-auto=validate`, so startup fails if entities and schema drift apart.
- Migration naming: `V<n>__<module>_<description>.sql`, one global sequence.
  Never edit a migration after it is merged; add a new one.
- Table names are prefixed with the owning module (`identity_users`, `identity_refresh_tokens`).
- Primary keys are UUIDs generated in the application, stored as `BINARY(16)`.
- Timestamps are `Instant`, stored as `DATETIME(6)` in UTC.
- `spring.jpa.open-in-view=false`: all data loading happens inside application services.

### 3.3 Redis

Used only for ephemeral data that can be lost without breaking correctness. Currently: failed-login
counters (`identity:login-failures:*`). Key names are prefixed with the owning module. If Redis is
unavailable, login throttling fails open and logs a warning.

## 4. Authentication and authorization

Decision: [ADR-0003](adr/0003-self-issued-jwt-authentication.md).

| | Access token | Refresh token |
|---|---|---|
| Format | JWT signed with RS256 | Opaque 256-bit random value |
| Lifetime | 15 minutes | 14 days, rotated on every use |
| Client storage | Memory; sent as `Authorization: Bearer` | `HttpOnly; Secure; SameSite=Strict` cookie, path `/api/v1/auth` |
| Server storage | None (stateless) | SHA-256 hash in `identity_refresh_tokens` |
| Claims | `iss`, `aud`, `sub` (user id), `iat`, `exp`, `jti`, `roles` | n/a |

```mermaid
sequenceDiagram
    participant C as Client
    participant B as Backend
    C->>B: POST /api/v1/auth/login {email, password}
    B-->>C: 200 {accessToken} + Set-Cookie niva_refresh
    C->>B: GET /api/v1/... Authorization: Bearer <access>
    B-->>C: 200
    Note over C,B: access token expires
    C->>B: POST /api/v1/auth/refresh (cookie)
    B-->>C: 200 {new accessToken} + new cookie (old token revoked)
```

- **Rotation and reuse detection.** Each login starts a token *family* (one session). Refreshing
  revokes the presented token and issues the next one in the same family. Presenting an
  already-revoked token revokes the whole family, so a stolen token stops working for both sides.
- **Throttling.** After 5 failed logins per email or 20 per client IP within 15 minutes, login
  returns `429`.
- **Passwords** are hashed with BCrypt through Spring Security's `DelegatingPasswordEncoder`.
  Passwords longer than 72 bytes are rejected.
- **Keys.** Production loads a PEM key pair from `NIVA_JWT_PRIVATE_KEY_LOCATION` /
  `NIVA_JWT_PUBLIC_KEY_LOCATION` and refuses to start without one. Dev and test generate a
  throwaway key at startup. The `kid` is the key's RFC 7638 thumbprint, which allows key rotation
  later.
- **Authorization.** `ROLE_*` authorities come from the `roles` claim. Everything outside the
  public auth, JWKS, health and (dev-only) API-docs endpoints requires authentication.
- **CSRF.** Disabled: the API is stateless and bearer-authenticated. The only cookie is
  `SameSite=Strict` and scoped to the auth endpoints.

## 5. Backend ↔ AI services

Decision: [ADR-0006](adr/0006-python-fastapi-ai-services.md).

- Calls go over synchronous REST/JSON using Spring's `RestClient`
  (`spring-boot-starter-restclient`), with explicit connect and read timeouts per service. Base
  URLs are configured as `niva.ai.<service>.base-url`.
- **User-initiated calls** forward the user's access token. The AI service verifies it against the
  backend's JWKS (`iss=niva-backend`, `aud=niva-api`) and uses `sub` as the user id.
- **Background calls** (not yet implemented) will use a short-lived token the backend issues for
  itself, with `aud=niva-ai`, so AI services can tell system calls from user calls.
- AI services are stateless with respect to backend data and never call the backend database.
- The client code lives in the backend module that owns the feature, behind an interface, so
  business logic never depends on HTTP details.

## 6. API conventions

- Base path `/api/v1`. Breaking changes require a new version.
- JSON with camelCase field names. IDs are UUID strings; timestamps are ISO-8601 in UTC.
- Errors use RFC 9457 **problem details** (`application/problem+json`): `status`, `title`,
  `detail`, plus `errors` (field → message) on validation failures.
- Validation uses Jakarta Bean Validation on request records. Business errors extend
  `shared.web.ApiException`, which carries its HTTP status.
- OpenAPI is generated by springdoc. Swagger UI is enabled in the dev profile only. Public
  operations are marked with an empty `@SecurityRequirements`.

## 7. Configuration and environments

| Profile | Purpose | Notes |
|---|---|---|
| *(base)* `application.yml` | Production-safe defaults | No secrets; everything sensitive comes from env vars |
| `dev` (default) | Local development | Docker Compose ports, ephemeral JWT key, Swagger on, non-`Secure` cookie |
| `test` | Automated tests | Testcontainers MySQL/Redis, ephemeral key, scheduling off |

Environment variables are prefixed with `NIVA_` to avoid clashing with other software on the
same machine. The full list is in [`backend/README.md`](../backend/README.md#configuration).

## 8. Testing strategy

Decision: [ADR-0005](adr/0005-testcontainers-integration-tests.md).

- **Unit tests** for pure logic (for example JWT signing and validation). No Spring context.
- **Module-boundary test**: `ModularityTests` checks the Spring Modulith rules.
- **Integration tests** (`@IntegrationTest`) run the full application against real MySQL and
  Redis containers through MockMvc. They are skipped locally when Docker is not running, and
  always run on CI (`CI=true`).
- CI runs `./mvnw verify` on every push and pull request touching `backend/`.

## 9. Operations

- Actuator exposes `health` (with liveness/readiness probes) and `info`. Details are hidden.
- Virtual threads are enabled, which suits the blocking I/O of JDBC and outbound REST calls.
- Scheduled jobs must be idempotent because every instance runs them. Current job: nightly purge
  of expired refresh tokens (03:30 UTC).
- Behind a reverse proxy, set `server.forward-headers-strategy` so login throttling sees the real
  client IP. Only do this when the proxy is trusted to overwrite `X-Forwarded-For`.

## 10. Open items

- Business modules beyond `identity`: to be defined by the product requirements.
- First AI service and its API contract.
- Service tokens for backend → AI background calls.
- Frontend scaffold (Next.js) and its authentication integration.
- Deployment target, production infrastructure and secret management.
