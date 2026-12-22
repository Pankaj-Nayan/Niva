# AI services

Independent Python **FastAPI** services ([ADR-0006](../docs/adr/0006-python-fastapi-ai-services.md)).

| Service | Purpose |
|---|---|
| [`ai-receptionist`](ai-receptionist/) | Text conversations that book, move and cancel appointments |

## Conventions for every service

- One sub-directory per service with its own `pyproject.toml`, locked requirements, tests,
  `Dockerfile` and README.
- **Calling the backend:** only through `/api/v1/ai-tools`, with the short-lived token the backend
  hands over per request ([ADR-0012](../docs/adr/0012-backend-issued-service-tokens.md)).
- **Incoming calls:** verify the bearer token with the keys from
  `GET <backend>/.well-known/jwks.json`. Require `RS256`, `iss=niva-backend`, `aud=niva-ai` and the
  service's scope. Hospital and conversation come only from the token.
- **Data:** never access the backend's MySQL database. A service owns its own storage, if any.
- **API:** versioned paths (`/v1/...`), JSON, RFC 9457 problem details, `GET /health`, and
  `X-Correlation-Id` accepted, logged and passed on.
- Never log messages, tokens or personal data.
