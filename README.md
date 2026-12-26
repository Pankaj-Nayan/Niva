# Niva[ai receptionist]

Niva is a multi-tenant hospital platform with an AI receptionist. Each hospital manages its departments, doctors,
patients and appointments. Patients talk to the assistant in English, Hindi or Kannada on the hospital's website, on
WhatsApp and Telegram, or in a voice call from the browser. It finds a doctor and a free time, and books, moves or
cancels the appointment after the patient agrees. Anything urgent goes to staff at once.

**The model proposes, the code decides.** The assistant changes only appointments and times it looked up in this
conversation, and only after the caller says yes. It never diagnoses or advises on medicines. Facts about the hospital
come only from texts the hospital approved. An emergency phrase stops the assistant and alerts staff. If the model or
its key fails, the conversation goes to staff, who call back.

| Role | Can |
|---|---|
| Platform admin | Add and suspend hospitals, invite their admins |
| Hospital admin | Staff, departments, doctors, approved texts, assistant and messaging settings, access log, developer tools, and everything a receptionist can |
| Receptionist | Patients and appointments, the assistant, live conversations, the care queue, Blood Finder, sent messages |
| Nurse | The care queue (urgent conversations and handovers), medicine reminders |
| Doctor | Their own schedule and appointments, medicine reminders |
| Patient | Log in with phone and one-time code; talk to the assistant, book without it, see their next visit and queue token, medicine reminders, family members, Blood Finder |

Staff see phone numbers and birth dates masked. Showing one asks for a reason, and the access log records it.

## Architecture

```mermaid
flowchart LR
    browser["Browser and<br/>patient app"] --> web["frontend<br/>Next.js"]
    browser -->|"user or patient token"| api["backend<br/>Spring Boot"]
    twilio["WhatsApp (Twilio)<br/>Telegram"] -->|"signed webhooks"| api
    api -->|"conversation token"| ai["ai-receptionist<br/>FastAPI"]
    ai -->|"tool API"| api
    ai --> llm["Claude or an<br/>OpenAI-compatible model"]
    browser <-->|"WebRTC"| livekit["LiveKit"]
    voice["voice-agent<br/>FastAPI"] <--> livekit
    voice -->|"patient chat"| api
    voice --> speech["Sarvam AI<br/>speech"]
    api --> mysql[("MySQL")]
    api --> redis[("Redis")]
    ai --> redis
```

- The **backend** is a modular monolith and the only writer of business data. Module boundaries are checked on every build.
- **Tenants** share the database. The hospital comes only from the verified token, and every query is filtered by it.
- The **AI service** has no access to the database. It uses a small tool API with a token valid for one conversation
  and three minutes. Guards in code refuse a change the model wasn't allowed to make, and a checker replaces any
  reply that gives medical advice or claims an action that didn't happen.
- **Voice calls** run through a self-hosted LiveKit. The voice agent turns speech into text and back, and talks to the
  same patient chat. Only the transcript is kept, never audio.
- **Every outside account is optional.** Without its key, a feature runs in mock mode, and **Developer tools** shows
  "Key not set".

More in the [architecture overview](docs/architecture.md) and the [decision records](docs/adr/README.md). What is built
compared with the earlier NIVA-AI prototype, including what is partial or missing: [feature parity](docs/feature-parity.md).

| Directory | Contents |
|---|---|
| [`backend/`](backend/README.md) | REST API: Java 25, Spring Boot 4.2, Spring Modulith |
| [`ai-services/`](ai-services/README.md) | AI receptionist and voice agent: Python, FastAPI |
| [`frontend/`](frontend/README.md) | Web app for staff and the installable patient app: Next.js, TypeScript, Tailwind CSS |
| [`infrastructure/`](infrastructure/) | Docker Compose and the smoke test |
| [`docs/`](docs/) | Architecture, decisions, deployment, demo script, API and module documentation |

## Try the demo

Needs only Docker with Compose. No key is needed: a built-in mock model answers, and text messages and WhatsApp
messages are written to the backend's log.

```bash
cp infrastructure/.env.example infrastructure/.env      # then set NIVA_DEMO_PASSWORD in it
docker compose -f infrastructure/docker-compose.yml --profile app up -d --build --wait
```

Open <http://localhost:3000>. The first build takes several minutes. The demo accounts are `platform@`, `admin@`,
`reception@`, `nurse@` and `doctor@demo.test`, all with the password you chose. If you set none, find the generated one
with `docker compose -f infrastructure/docker-compose.yml logs backend | grep "demo hospital"`.

1. **`reception@demo.test`**: **Appointments** shows the day board, one column per doctor, with free times in green.
   Book a free time, then move or cancel it. Numbers are masked; show one by picking a reason.
2. **As a patient**, in a private window: open <http://localhost:3000/care/demo>, choose a language and
   go to **Talk to Niva**. Tap one of the four made-up patients in the *Demo* panel, or enter an Indian mobile number.
   The code is in the backend's log:
   `docker compose -f infrastructure/docker-compose.yml --profile app logs backend | grep "dev SMS"`.
   In **Talk to Niva**, type `I want to book an appointment`, pick a time, give a name and say `yes`.
   Ask `What are the visiting hours?` for an answer with its source, and `Is there parking?` to see the promise of a call.
3. Type `my father has chest pain`. The assistant stops and says to call 112, and the conversation appears under
   **Care queue** for reception and `nurse@demo.test`, who take it over. **Live conversations** shows every ongoing
   conversation as it happens.
4. **`doctor@demo.test`**: their own schedule, and **Medicines**, where a reminder is entered for a patient. The
   patient sees today's doses on the start page of `/care/demo`.
5. **`admin@demo.test`**: import `docs/samples/blood-banks.csv` under **Blood Finder** (made-up rows), and see it as a
   patient. **Developer tools** shows which services are real or mock, the assistant's tool calls, and a simulator for
   WhatsApp and Telegram. **Access log** shows who viewed or changed patient data, and why numbers were shown.
6. **`platform@demo.test`**: add a second hospital. Its admin sees nothing of the first one.

With `NIVA_VOICE_ENABLED=true`, patients can also call the assistant from the chat.

For a five-minute presentation, which key makes each feature real, and what to do when something fails, see the
[demo script](docs/demo-script.md). To remove everything, including the data:
`docker compose -f infrastructure/docker-compose.yml --profile app down -v`.

## Develop

Needs JDK 25, Node.js 22+, Python 3.12+ and Docker. Start MySQL and Redis, then each service in its own terminal:

```bash
docker compose -f infrastructure/docker-compose.yml up -d

cd backend && SPRING_PROFILES_ACTIVE=dev,demo NIVA_DEMO_PASSWORD='<choose one>' ./mvnw spring-boot:run

cd ai-services/ai-receptionist && python -m venv .venv \
  && .venv/bin/pip install -r requirements-dev.txt \
  && .venv/bin/uvicorn --factory app.main:create_app --port 8000      # Windows: .venv\Scripts\

cd frontend && npm ci && npm run dev
```

Voice calls also need LiveKit and the voice agent: see [`ai-services/voice-agent/`](ai-services/voice-agent/README.md),
or use the compose stack above.

Web app: <http://localhost:3000>. API: <http://localhost:8080/api/v1>. Swagger UI (dev only):
<http://localhost:8080/swagger-ui/index.html>.

Settings are environment variables. The defaults suit local development. All are listed with their meaning in
[`backend/.env.example`](backend/.env.example), [`ai-services/ai-receptionist/.env.example`](ai-services/ai-receptionist/.env.example),
[`ai-services/voice-agent/.env.example`](ai-services/voice-agent/.env.example),
[`frontend/.env.example`](frontend/.env.example) and [`infrastructure/.env.example`](infrastructure/.env.example).

## Test

| Command | Checks |
|---|---|
| `cd backend && ./mvnw verify` | Rules, module boundaries, API and tenant isolation against real MySQL and Redis (needs Docker) |
| `cd ai-services/ai-receptionist && .venv/bin/python -m pytest` | Conversations, guards, tools, tokens, providers |
| `cd ai-services/ai-receptionist && .venv/bin/python -m pytest evals` | Safety evals: medicine questions, emergencies, other patients' data, prompt injection, the booking journey |
| `cd ai-services/voice-agent && .venv/bin/python -m pytest` | Calls, audio, speech providers, texts |
| `cd frontend && npm test` | Session, API client, roles, times |
| `cd frontend && npm run build && npm run e2e` | The web app in a browser, against a simulated backend |
| `NIVA_DEMO_PASSWORD=... python infrastructure/smoke_test.py` | All services of the running demo together |

GitHub Actions runs all of them on every pull request.

## Documentation

- [Architecture](docs/architecture.md), [decision records](docs/adr/README.md) and [smaller decisions](docs/decisions-log.md)
- [Feature parity](docs/feature-parity.md) with the earlier prototype: done, partial and missing
- [Demo script](docs/demo-script.md) and [deployment](docs/deployment.md)
- [Patient authentication](docs/auth/README.md) and the [security review of the patient pages](docs/security-review-patient-pages.md)
- [API](docs/api/README.md): OpenAPI and Postman
- [Backend modules](docs/modules/all-docs.adoc), generated from the code
