# 0003. Self-issued JWT authentication

**Status:** Accepted, amended by [0008](0008-account-provisioning-no-self-registration.md) (no public registration) and [0015](0015-immediate-access-revocation.md) (immediate revocation) · **Date:** 2026-12-21

## Context
Users authenticate with email and password. The backend, the Next.js frontend and the Python AI
services all need to know who the caller is. The alternative considered was an external identity
provider (Keycloak, Auth0, Cognito). It was rejected for now because of the operational and cost
overhead, and because there is no need for SSO or federation yet.

## Decision
The backend's `identity` module issues its own tokens:

- **Access token:** a JWT signed with **RS256**, valid for 15 minutes. Claims: `iss`, `aud`,
  `sub`, `iat`, `exp`, `jti`, `roles`. It is returned in the response body, and the client keeps it
  in memory.
- **Refresh token:** an opaque random value valid for 14 days, stored only as a SHA-256 hash. It
  is rotated on every use, and reusing an old token revokes the whole token family. It is sent in
  an `HttpOnly; Secure; SameSite=Strict` cookie scoped to `/api/v1/auth`.
- The public key is published at `/.well-known/jwks.json`, so other services verify tokens without
  holding any secret.
- Failed logins are throttled per email and per IP using Redis.
- Spring Security's OAuth2 resource-server support (Nimbus) is used for signing and verification.
  No extra dependencies are needed.

## Consequences
- No external service, cost or vendor lock-in. The backend owns credential security.
- An asymmetric key means a compromised AI service cannot mint tokens.
- Access tokens cannot be revoked before they expire. The 15-minute lifetime bounds the risk, and
  a `jti` deny-list can be added later if needed.
- Production must provide a key pair; the app refuses to start without one.
- Moving to an external identity provider later only changes token issuance. Verifiers already
  rely on a JWKS URL.
