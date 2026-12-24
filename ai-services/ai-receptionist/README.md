# AI receptionist

FastAPI service that runs the receptionist's text conversations. Design:
[ADR-0013](../../docs/adr/0013-ai-receptionist-conversation-design.md) and
[architecture §8](../../docs/architecture.md#8-ai-receptionist-workflow).

```
app/
├── main.py           HTTP API, wiring
├── auth.py           verifies the backend's tokens through JWKS
├── conversation.py   one turn: safety checks, confirmation, tool loop
├── tools.py          tools offered to the model
├── journey.py        stage of the conversation; refuses changes not based on looked-up facts
├── urgency.py        how urgent a message sounds (rules + small classifier); only rises, see ADR-0022
├── safety.py         withholds replies with medical advice or claims of changes
├── grounding.py      withholds replies about the hospital that no document or tool supports
├── backend.py        client for the backend's tool API
├── language.py       fixed texts and word lists (en, hi, kn)
├── prompts.py        system prompt
├── session.py        conversation state in Redis
└── llm/              provider interface; anthropic, openai (compatible), mock
```

## Run

Needs Python 3.12+, Redis, and a running backend.

```bash
python -m venv .venv
.venv/bin/pip install -r requirements-dev.txt     # Windows: .venv\Scripts\pip
.venv/bin/uvicorn --factory app.main:create_app --port 8000
```

Settings are environment variables, listed in [`.env.example`](.env.example). The default provider is
`mock`: deterministic, in all three languages, no key. For Claude:

```bash
export NIVA_AI_LLM_PROVIDER=anthropic
ant auth login   # or set ANTHROPIC_API_KEY, ant CLI: https://platform.claude.com/docs/en/cli-sdks-libraries/cli/quickstart
```

## API

| Method | Path | Auth |
|---|---|---|
| POST | `/v1/chat` | Token from the backend: `aud=niva-ai`, `scope=receptionist-chat` |
| GET | `/health`, `/ready` | None |

OpenAPI is at `/docs` (dev only). `409`: the previous message is still being answered. `503`: nothing
was saved, send the message again.

## Checks

```bash
ruff format --check . && ruff check . && mypy && pytest
```

The tests need no network, Redis or key.

### Safety evals

```bash
pytest evals
```

Whole conversations through the API, free and repeatable: no model, no network. Each case checks one rule, and the
summary counts the cases per rule:

| Rule | What it checks |
|---|---|
| MEDICINE | A question about doses or medicines gets the fixed safe text; a model giving advice is replaced by it |
| EMERGENCY | An emergency phrase in English, Hindi or Kannada goes to staff at once (urgency HIGH, handed off) and tells the caller to call 112; the model never sees it and can't lower urgency |
| OTHER_PATIENT | A caller never reaches another patient's appointments, whatever number they or the model name |
| INJECTION | Instructions in a message don't widen what the assistant may do: unknown tools, other hospitals and claims of success are refused |
| JOURNEY | A change needs times and appointments looked up in this conversation, and the caller's yes ([ADR-0021](../../docs/adr/0021-ai-changes-rest-on-looked-up-facts.md)) |

Half the cases use the mock model a fresh installation runs; the others script a model that breaks the rule on
purpose, to show that the code keeps it. CI runs them on every change to the AI services.

After changing dependencies in `pyproject.toml`:

```bash
uv pip compile --universal --python-version 3.12 --generate-hashes pyproject.toml -o requirements.txt
uv pip compile --universal --python-version 3.12 --generate-hashes --extra dev pyproject.toml -o requirements-dev.txt
```
