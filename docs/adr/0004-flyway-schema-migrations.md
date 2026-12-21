# 0004. Flyway owns the database schema

**Status:** Accepted · **Date:** 2026-12-21

## Context
Letting Hibernate create or update the schema (`ddl-auto=update`) is unpredictable, cannot express
data migrations, and is unsafe on a shared or production database.

## Decision
All schema changes are versioned SQL migrations run by **Flyway** at startup
(`db/migration/V<n>__<module>_<description>.sql`). Hibernate runs with `ddl-auto=validate`.
MySQL-specific SQL is allowed (`flyway-mysql`).

## Consequences
- The schema is reviewable and reproducible in every environment, including Testcontainers.
- Any drift between entities and schema fails at startup and in CI.
- Merged migrations are never edited. Fixes are made in new migrations.
- Breaking changes on large tables need expand/contract migrations once there is production data.
