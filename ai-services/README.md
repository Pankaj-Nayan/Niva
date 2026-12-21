# AI services

Independent Python **FastAPI** services for Niva's AI functionality
([ADR-0006](../docs/adr/0006-python-fastapi-ai-services.md)). The first planned service is
`ai-receptionist`. Its workflow and backend contract are designed in
[architecture §7–8](../docs/architecture.md#7-java--python-communication) and
[ADR-0010](../docs/adr/0010-ai-receptionist-tool-based-integration.md). It will be built once its
open product questions (channels, LLM provider, languages, retention) are answered.

## Conventions for every service

- One sub-directory per service (`ai-services/<service-name>/`), each with its own
  `pyproject.toml`, tests, `Dockerfile` and README.
- **Calling the backend:** only through the documented tool API under `/internal/v1`. Authenticate
  with a short-lived service JWT signed by the service's own key
  ([ADR-0009](../docs/adr/0009-service-to-service-authentication.md)). Never use the backend's
  database or a user's password.
- **Authentication of incoming calls:** verify the `Authorization: Bearer` JWT locally with the backend's public
  keys from `GET <backend>/.well-known/jwks.json` (cache them). Require `alg=RS256`,
  `iss=niva-backend` and `aud=niva-api`. The user id is the `sub` claim.
- **Data:** never access the backend's MySQL database. Receive the inputs in the request. If the
  service needs its own storage, it owns it.
- **API:** versioned paths (`/v1/...`) and JSON bodies. Errors use RFC 9457 problem details, to
  match the backend. Expose `GET /health`.
- Document the service's API contract (FastAPI generates OpenAPI at `/docs`) and link it from the
  service README.
