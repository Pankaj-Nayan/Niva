# 0005. Integration tests with Testcontainers

**Status:** Accepted · **Date:** 2026-12-21

## Context
The backend depends on MySQL-specific SQL, Flyway migrations, Hibernate schema validation and
Redis. An in-memory database (H2) would hide dialect differences, and mocks would not cover the
migrations at all.

## Decision
Integration tests (meta-annotation `@IntegrationTest`) start the full application against real
**MySQL 8.4** and **Redis 7.4** containers, using Testcontainers with Spring Boot
`@ServiceConnection`. All of them share one cached Spring context. Locally they are skipped when
Docker is not running. On CI (`CI=true`) they always run, so a missing Docker daemon fails the build.

## Consequences
- Tests exercise the same database engine and migrations as production.
- Running integration tests locally requires Docker. A full run takes about a minute, mostly
  container start-up.
- The skip-without-Docker behaviour keeps local unit tests fast. CI remains the authority.
