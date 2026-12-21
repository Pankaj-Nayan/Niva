# AI services

Independent Python **FastAPI** services for Niva's AI functionality
([ADR-0006](../docs/adr/0006-python-fastapi-ai-services.md)). No service exists yet. The first one
will be created when the first AI feature is specified.

## Conventions for every service

- One sub-directory per service (`ai-services/<service-name>/`), each with its own
  `pyproject.toml`, tests, `Dockerfile` and README.
- **Authentication:** verify the `Authorization: Bearer` JWT locally with the backend's public
  keys from `GET <backend>/.well-known/jwks.json` (cache them). Require `alg=RS256`,
  `iss=niva-backend` and `aud=niva-api`. The user id is the `sub` claim.
- **Data:** never access the backend's MySQL database. Receive the inputs in the request. If the
  service needs its own storage, it owns it.
- **API:** versioned paths (`/v1/...`) and JSON bodies. Errors use RFC 9457 problem details, to
  match the backend. Expose `GET /health`.
- Document the service's API contract (FastAPI generates OpenAPI at `/docs`) and link it from the
  service README.
