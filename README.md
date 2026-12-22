# Niva

Niva is a **multi-tenant hospital platform** with an **AI receptionist**. It covers hospitals,
departments, doctors, patients and appointments, and patients can book through a conversational
assistant.

It is built as a **modular monolith** (Java / Spring Boot) with **independent Python FastAPI
services** for AI functionality and a **Next.js** frontend, all kept in this monorepo.

| Directory | Contents | Status |
|---|---|---|
| [`backend/`](backend/README.md) | Spring Boot 4.2 / Java 25 modular monolith (REST API, auth, business modules) | Active |
| [`ai-services/`](ai-services/README.md) | Python FastAPI services for AI features | Planned |
| [`frontend/`](frontend/README.md) | Next.js web application | Staff and admin UI |
| [`infrastructure/`](infrastructure/) | Local development infrastructure (Docker Compose: MySQL, Redis) | Active |
| [`docs/`](docs/architecture.md) | Architecture documentation and decision records (ADRs) | Active |

## Quick start (backend)

Prerequisites: JDK 25, Docker Desktop.

```bash
# 1. Start MySQL (localhost:3307) and Redis (localhost:6379)
docker compose -f infrastructure/docker-compose.yml up -d

# 2. Run the backend (dev profile is the default). The first run creates your admin account.
cd backend
NIVA_BOOTSTRAP_ADMIN_EMAIL=admin@niva.local NIVA_BOOTSTRAP_ADMIN_PASSWORD='<your password>' ./mvnw spring-boot:run
```

- API: <http://localhost:8080/api/v1>
- Swagger UI (dev only): <http://localhost:8080/swagger-ui/index.html>
- Health: <http://localhost:8080/actuator/health>

See [`backend/README.md`](backend/README.md) for configuration, testing and conventions.

## Documentation

- [Architecture overview](docs/architecture.md)
- [Architecture decision records](docs/adr/README.md)

## Continuous integration

GitHub Actions ([`.github/workflows/backend-ci.yml`](.github/workflows/backend-ci.yml)) builds the
backend and runs all tests, including Testcontainers-based integration tests, on every push and pull
request that touches `backend/`.
