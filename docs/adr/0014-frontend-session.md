# 0014. Session handling in the frontend

**Status:** Accepted · **Date:** 2026-12-22

## Context

The backend issues short access tokens and rotates an HttpOnly refresh cookie. Presenting a refresh token that was
already exchanged revokes the whole session ([ADR-0003](0003-self-issued-jwt-authentication.md)). Staff keep several tabs open,
all sharing one cookie. Two refreshes at the same moment would log the user out.

## Decision

- The access token is held in memory only. A page load restores the session through `/auth/refresh`.
- Requests in one tab share a single refresh. Across tabs, refresh, login and logout run under one Web Lock.
- The tab that refreshed sends the new session to the other tabs over a `BroadcastChannel`. A tab that waited for the
  lock uses that token and sends nothing. Logout is announced the same way.
- Requests are made from the browser. Next.js serves pages only and never sees tokens.
- Network failures and 5xx answers during a refresh keep the session; only 401 and 403 end it.

## Consequences

- No token can be read from storage, and the reuse detection stays strict, without a grace period.
- Web Locks need HTTPS or localhost. On plain HTTP under another host name, tabs are not coordinated.
- Pages show a short loading state after a reload, because the server can't render user data.
- Alternatives: a grace period for reused tokens weakens theft detection; a backend-for-frontend in Next.js adds a
  second place that holds credentials.
