# Architecture decision records

Each ADR records one significant decision: its context, the decision itself, and its consequences.
ADRs are immutable once accepted. To change a decision, add a new ADR that supersedes the old one.

| # | Decision | Status |
|---|---|---|
| [0001](0001-monorepo.md) | Single monorepo for backend, AI services, frontend and infrastructure | Accepted |
| [0002](0002-modular-monolith-spring-modulith.md) | Backend as a modular monolith, enforced with Spring Modulith | Accepted |
| [0003](0003-self-issued-jwt-authentication.md) | Self-issued RS256 JWTs with rotating refresh tokens | Accepted |
| [0004](0004-flyway-schema-migrations.md) | Flyway owns the database schema; Hibernate only validates | Accepted |
| [0005](0005-testcontainers-integration-tests.md) | Integration tests against real MySQL/Redis via Testcontainers | Accepted |
| [0006](0006-python-fastapi-ai-services.md) | AI functionality in independent Python FastAPI services | Accepted |

Template: `# NNNN. Title` followed by **Status**, **Date**, **Context**, **Decision**, **Consequences**.
