# 0015. Immediate access revocation

**Status:** Accepted, amends [0003](0003-self-issued-jwt-authentication.md) · **Date:** 2026-12-22

## Context

Access tokens were accepted until they expired. Someone whose account was deactivated, or whose hospital was suspended,
could keep reading patient data for up to 15 minutes.

## Decision

- Every account has a `token_version`, and every access token carries it in the claim `ver`. Deactivating the account and
  resetting its password raise the version.
- A filter behind the signature check asks on every request: is the account active, does it still have this version, is
  its hospital active? If not, the answer is the same 401 as for an expired token. Clients then try to refresh, which
  fails as well, and show the login page.
- The answer comes from MySQL, through two primary-key lookups. Nothing is cached.
- Service tokens of the AI receptionist belong to no account. The tool API already checks the hospital on every call.

## Consequences

- Revocation takes effect with the next request, on all instances.
- A denylist in Redis was the alternative. It would save two short queries, but entries can be lost when Redis restarts or
  is unreachable, and then access would silently come back or everybody would be locked out. If the queries ever matter, a
  cache of a few seconds can be put in front without changing the tokens.
- Tokens issued before this change have no `ver` and are refused once. Browsers refresh without the user noticing.
- After a suspension ends, access tokens that have not expired work again. After a deactivation they don't.
- A receptionist conversation that is just being answered when a staff member is deactivated may finish that one answer.
