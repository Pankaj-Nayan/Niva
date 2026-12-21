# 0007. Multi-tenancy: shared schema with Hibernate tenant discriminator

**Status:** Accepted · **Date:** 2026-12-21

## Context
Niva serves many hospitals. Each hospital's data (patients, appointments, and so on) must be
invisible to every other hospital. The options were:
1. a database per tenant;
2. a schema per tenant;
3. a shared schema with a tenant column.

Separate databases or schemas give the strongest physical isolation, but multiply operational work
(migrations, connection pools, onboarding) for every hospital.

## Decision
Use a **shared schema with a `hospital_id` column** on every tenant-owned table, enforced in
layers:
- The tenant comes only from the verified JWT (`hospital_id` claim). It is bound for the request in
  `TenantContext`, a Java 25 `ScopedValue`, by `TenantContextFilter`. A tenant-role token without
  a valid hospital is rejected with 403.
- Tenant-owned entities use Hibernate `@TenantId`, with a `CurrentTenantIdentifierResolver` that
  reads `TenantContext`. Hibernate filters every query and stamps inserts automatically.
- **Fail closed.** An unbound context resolves to a sentinel that matches nothing. Platform admins
  run as Hibernate's root tenant (unfiltered).
- Foreign keys to `hospitals`, and composite `(hospital_id, id)` foreign keys between tenant
  tables, guard integrity in the database.

## Consequences
- One schema, one migration path, cheap onboarding. Tenant filtering is not left to each
  developer.
- Native SQL bypasses the filter and must add the predicate explicitly, with review.
- Background work must bind a tenant scope explicitly. Forgetting to returns no data instead of
  leaking data.
- A hospital needing physical isolation (regulatory) could later move to a dedicated deployment,
  since the code is unchanged.
- `TenantIsolationIntegrationTests` guards the mechanism end to end.
