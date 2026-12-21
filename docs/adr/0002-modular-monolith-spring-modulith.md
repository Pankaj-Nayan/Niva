# 0002. Modular monolith with Spring Modulith

**Status:** Accepted · **Date:** 2026-12-21

## Context
Microservices from day one would add distributed-systems cost (network failures, distributed
data, deployment overhead) before any scaling need exists. A plain monolith tends to decay into
tangled dependencies.

## Decision
Build the backend as one Spring Boot application organised into business modules (package by
module, internal `domain` / `application` / `web` sub-packages). Enforce boundaries with
**Spring Modulith 2.2**: `ApplicationModules.verify()` runs as a test on every build. Use a single
`shared` OPEN module for cross-cutting infrastructure only. Modules own their tables (prefixed with
the module name) and reference each other's data by ID only.

## Consequences
- One deployable, one database, local transactions, simple operations.
- A boundary violation fails the build instead of getting through code review.
- Each module is a candidate for later extraction, because it owns its data and exposes a
  narrow API.
- `shared` must stay small. Anything with business meaning belongs in a module.
