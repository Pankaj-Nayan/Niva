# 0006. AI functionality in independent Python FastAPI services

**Status:** Accepted · **Date:** 2026-12-21

## Context
The AI and ML ecosystem (model SDKs, data tooling) is strongest in Python. AI workloads also have
different scaling, dependency and release characteristics from the core backend.

## Decision
AI functionality runs in independent **Python FastAPI** services under `ai-services/`, one
deployable per service. The backend calls them over REST/JSON using Spring `RestClient`, with
explicit timeouts. User-initiated calls forward the user's access token, which AI services verify
locally against the backend's JWKS. AI services never access the backend database.

## Consequences
- Each side uses the best ecosystem for its work, and AI services can scale and deploy separately.
- Network calls can fail, so backend callers need timeouts and error handling, and retries where
  the operation is idempotent.
- The API contract between backend and each AI service must be versioned and documented.
- Service-to-service tokens for background calls are still to be designed. See the
  architecture doc's open items.
