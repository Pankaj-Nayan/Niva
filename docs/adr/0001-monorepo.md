# 0001. Single monorepo

**Status:** Accepted · **Date:** 2026-12-21

## Context
Niva consists of a Java backend, Python AI services and a Next.js frontend, developed by a small
team. Changes often cut across components, for example a new API field together with the
frontend change that uses it.

## Decision
Keep all components in one Git repository (`backend/`, `ai-services/`, `frontend/`,
`infrastructure/`, `docs/`). Each component keeps its own build tool, `.gitignore` and CI workflow,
and CI workflows run only when their own paths change.

## Consequences
- A cross-cutting change can land in one pull request, with one place for issues, docs and CI.
- Local infrastructure (Docker Compose) and documentation are shared.
- CI must filter by path so unrelated components don't rebuild.
- If a component later needs separate ownership or a separate release cadence, it can be split
  out with `git filter-repo`.
