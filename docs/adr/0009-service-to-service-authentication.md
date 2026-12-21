# 0009. Service-to-service authentication with asymmetric service JWTs

**Status:** Accepted (design; implemented with the receptionist tool API) · **Date:** 2026-12-21

## Context
The AI receptionist (Python) must call backend "tools" on behalf of a hospital, without a logged-in
user. The backend may also call AI services itself. Static shared API keys are easy to leak, can't
be scoped per tenant, and put a secret on both sides.

## Decision
- **AI service → backend:** each AI service owns an asymmetric key pair. For each call it signs a
  short-lived JWT, in the style of OAuth2 `private_key_jwt`, with:
  - `iss` = its service id;
  - `aud=niva-backend-internal`;
  - `hospital_id`;
  - `scope`;
  - a unique `jti`;
  - `exp` at most 60 s after issue.

  The backend verifies it against a registry of allowed services (public key or JWKS URL, and
  permitted scopes), binds the tenant scope from `hospital_id`, and authorises by scope. These
  endpoints live under `/internal/v1/**`, which stays **closed (`denyAll`)** until this is
  implemented.
- **Backend → AI service:** forward the user's access token for user-initiated calls. Use a
  short-lived backend-signed token with `aud=niva-ai` for system calls. AI services verify both
  through the backend's JWKS.

## Consequences
- No shared secrets. Each service's key can be rotated or revoked independently.
- Tenant isolation applies to machine calls exactly as it does to user calls.
- Each AI service must manage its key pair through the platform's secret store.
- `jti` replay protection needs a short-lived cache (Redis) on the backend.
