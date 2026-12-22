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
| `NIVA_SMS_SENDER` | `none` until a provider is implemented (`SmsSender`). The patient chat stays closed without one; `log` is refused |
| `NIVA_SMS_PREFIXES` | Countries that get verification codes, `+91` by default |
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

## AI receptionist

| Variable | Production value |
|---|---|
| `NIVA_AI_ENVIRONMENT` | `prod`, which refuses the mock provider |
| `NIVA_AI_LLM_PROVIDER` | `anthropic` or `openai` |
| `ANTHROPIC_API_KEY` or `OPENAI_API_KEY` | From the secret store |
| `NIVA_AI_BACKEND_URL` | Internal address of the backend |
| `NIVA_AI_REDIS_URL` | `rediss://...`. Conversations contain patient data, so protect this Redis like the database |

More in its [README](../ai-services/ai-receptionist/README.md).

## Logs

Both services write one JSON object per line to standard output in production. The backend logs every API request with
method, path, status and duration, never query strings, bodies, tokens or patient data.

Every request has a correlation id. It is taken from the `X-Correlation-Id` header or made up, returned in the
response, passed to the AI service and back to the tool API, and stored in the AI audit log. To follow one request
through all services, search for its `correlationId`.

## Demo data

The Spring profile `demo` adds a demo hospital at the first start: departments, doctors with working hours, patients,
appointments and four accounts. It can't run together with `prod`.
