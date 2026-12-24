# Voice agent

Voice calls with the hospital's assistant, from the patient's browser. Design:
[ADR-0030](../../docs/adr/0030-voice-calls.md).

The backend starts a call: it puts the patient and this service into a LiveKit room and tells this service
to join. Here the caller's speech becomes text, the text goes to the backend like a chat message, and the
answer is spoken. No audio is stored.

```
app/
├── main.py      HTTP API: POST /v1/calls starts a call
├── auth.py      verifies the backend's tokens through JWKS
├── call.py      one call: listening, barge-in, holding lines, silence and time limits
├── room.py      LiveKit: the caller's microphone in, the voice and screen messages out
├── audio.py     PCM, WAV and finding speech in the audio (by loudness)
├── speech.py    speech to text and back: Sarvam AI, or a mock that needs no key
├── backend.py   sends what the caller said to the backend's patient chat API
└── texts.py     what the voice says on its own (en, hi, kn), and the buttons
```

## Run

Needs Python 3.12+, a running backend and LiveKit (`docker compose up livekit`, see
[infrastructure](../../infrastructure/README.md)).

```bash
python -m venv .venv
.venv/bin/pip install -r requirements-dev.txt     # Windows: .venv\Scripts\pip
.venv/bin/uvicorn --factory app.main:create_app --port 8100
```

Settings are environment variables, listed in [`.env.example`](.env.example). The default speech provider
is `mock`: it understands nothing, so the caller types or taps on the screen, and the voice is a soft tone
as long as the answer. Everything else (holding lines, interrupting, limits) works as in a real call. For
real speech set `NIVA_VOICE_SPEECH_PROVIDER=sarvam` and `NIVA_VOICE_SARVAM_API_KEY`.

## API

| Method | Path | Auth |
|---|---|---|
| POST | `/v1/calls` | Token from the backend: `aud=niva-voice`, `scope=voice-call` |
| GET | `/health` | None |

`409`: this conversation is already in a call. `503`: all lines are busy.

## Messages in the room

On the topic `niva-call`, as JSON. From the caller's screen: `{"type":"text","text":…}`,
`{"type":"key","key":"yes"|"no"|"staff"|"repeat"}`, `{"type":"hangup"}`. To it: `ready`, `state`
(`listening`, `thinking`, `speaking`), `caption` (what was said, by `patient` or `assistant`), `unheard`
(no speech provider) and `ended` with a reason.

## Checks

```bash
ruff format --check . && ruff check . && mypy && pytest
```

The tests need no network, LiveKit or key. After changing dependencies in `pyproject.toml`:

```bash
uv pip compile --universal --python-version 3.12 --generate-hashes pyproject.toml -o requirements.txt
uv pip compile --universal --python-version 3.12 --generate-hashes --extra dev pyproject.toml -o requirements-dev.txt
```
