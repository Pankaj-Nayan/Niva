# Niva backend

Spring Boot 4.2 · Java 25 · Maven · MySQL 8.4 · Redis 7.4 · Spring Modulith 2.2.
Architecture: [`../docs/architecture.md`](../docs/architecture.md).

## Running locally

```bash
docker compose -f ../infrastructure/docker-compose.yml up -d   # MySQL :3307, Redis :6379
./mvnw spring-boot:run                                          # dev profile by default, port 8080
```

Swagger UI: <http://localhost:8080/swagger-ui/index.html>. Use **Authorize** with an `accessToken`
from `POST /api/v1/auth/login`.

In the dev profile the JWT signing key is generated at startup, so tokens become invalid after
every restart.

## Tests

```bash
./mvnw verify
```

| Kind | Examples | Needs Docker |
|---|---|---|
| Unit | `JwtConfigTests` | No |
| Module boundaries | `ModularityTests` | No |
| Integration (`@IntegrationTest`) | `AuthFlowIntegrationTests`, `RefreshTokenCleanupJobTests`, `OpenApiDocsIntegrationTests` | Yes (skipped locally without Docker; always run on CI) |

## Configuration

All settings live in `src/main/resources/application.yml`, whose defaults are safe for production.
`application-dev.yml` overrides them for local work. Environment variables:

| Variable | Default | Purpose |
|---|---|---|
| `SPRING_PROFILES_ACTIVE` | `dev` | Set to `prod` (or leave empty and override) in deployed environments |
| `NIVA_DB_URL` | `jdbc:mysql://localhost:3306/niva?...` (dev: port 3307) | JDBC URL |
| `NIVA_DB_USERNAME` / `NIVA_DB_PASSWORD` | `niva` / *(empty; dev: `niva`)* | Database credentials |
| `NIVA_REDIS_HOST` / `NIVA_REDIS_PORT` | `localhost` / `6379` | Redis; set `SPRING_DATA_REDIS_PASSWORD` if needed |
| `NIVA_JWT_PRIVATE_KEY_LOCATION` | — | PKCS#8 PEM private key, e.g. `file:/run/secrets/jwt-private.pem` (**required outside dev/test**) |
| `NIVA_JWT_PUBLIC_KEY_LOCATION` | — | Matching X.509 PEM public key |
| `NIVA_CORS_ALLOWED_ORIGINS` | `http://localhost:3000` | Comma-separated frontend origins |

Generate a production key pair:

```bash
openssl genpkey -algorithm RSA -pkeyopt rsa_keygen_bits:2048 -out jwt-private.pem
openssl rsa -in jwt-private.pem -pubout -out jwt-public.pem
```

Keep the private key out of the repository (`*.pem` is git-ignored) and in a secret store.

Application settings (`niva.*`): token lifetimes and the refresh cookie (`niva.identity.*`),
login throttling (`niva.identity.login-attempts.*`), JWT issuer and audience
(`niva.security.jwt.*`), and scheduling (`niva.scheduling.enabled`).

## Code conventions

- One package per business module under `com.niva.backend`, with internal `domain`,
  `application` and `web` sub-packages. Modules talk to each other only through their base
  package or through events.
- Request and response DTOs are Java `record`s with Bean Validation annotations. Entities stay
  inside their module.
- Business errors extend `shared.web.ApiException` and are rendered as RFC 9457 problem details.
- Schema changes are Flyway migrations: `V<n>__<module>_<description>.sql`.
- Every endpoint carries springdoc `@Tag` and `@Operation` annotations. Public endpoints add an
  empty `@SecurityRequirements`.
- Inject `java.time.Clock` instead of calling `Instant.now()` in business logic.

## Endpoints (v1)

| Method | Path | Auth |
|---|---|---|
| POST | `/api/v1/auth/register` | Public |
| POST | `/api/v1/auth/login` | Public |
| POST | `/api/v1/auth/refresh` | Refresh cookie |
| POST | `/api/v1/auth/logout` | Refresh cookie |
| GET | `/api/v1/users/me` | Bearer |
| GET | `/.well-known/jwks.json` | Public |
| GET | `/actuator/health`, `/actuator/info` | Public |
