# Niva[ai receptionist]

Niva is a multi-tenant hospital management platform with an AI receptionist. Each hospital manages its departments,
doctors, patients and appointments. Staff can also let the AI receptionist handle a conversation in English, Hindi or
Kannada: it finds a doctor and a free time, and books, moves or cancels the appointment after the caller has agreed.

| Role | Can |
|---|---|
| Platform admin | Add and suspend hospitals, invite their admins |
| Hospital admin | Manage staff, departments, doctors and AI settings, and do everything a receptionist can |
| Receptionist | Register patients, book, move and cancel appointments, use the AI receptionist |
| Doctor | See their own schedule and close their own appointments |

## Architecture

```mermaid
flowchart LR
    browser["Browser"] --> web["frontend<br/>Next.js"]
    browser -->|"user token"| api["backend<br/>Spring Boot"]
    api -->|"conversation token"| ai["ai-receptionist<br/>FastAPI"]
    ai -->|"tool API"| api
    ai --> llm["Claude or an<br/>OpenAI-compatible model"]
    api --> mysql[("MySQL")]
    api --> redis[("Redis")]
    ai --> redis
```

- The **backend** is a modular monolith and the only writer of business data. Module boundaries are checked on every build.
- **Tenants** share the database. The hospital comes only from the verified token, and every query is filtered by it.
- The **AI service** has no access to the database. It uses a small tool API with a token that is valid for one
  conversation and three minutes. The model can only propose a change; the code asks the caller and carries it out.

More in the [architecture overview](docs/architecture.md) and the [decision records](docs/adr/README.md).

| Directory | Contents |
|---|---|
| [`backend/`](backend/README.md) | REST API: Java 25, Spring Boot 4.2, Spring Modulith |
| [`ai-services/`](ai-services/README.md) | AI receptionist: Python, FastAPI |
| [`frontend/`](frontend/README.md) | Web app: Next.js, TypeScript, Tailwind CSS |
| [`infrastructure/`](infrastructure/) | Docker Compose and the smoke test |
| [`docs/`](docs/) | Architecture, decisions, deployment, API and module documentation |

## Try the demo

Needs only Docker with Compose. No key for a language model is needed: by default a built-in mock answers.

```bash
cp infrastructure/.env.example infrastructure/.env      # then set NIVA_DEMO_PASSWORD in it
docker compose -f infrastructure/docker-compose.yml --profile app up -d --build --wait
```

Open <http://localhost:3000>. The first build takes several minutes. All demo accounts have the password you chose. If
you set none, find the generated one with
`docker compose -f infrastructure/docker-compose.yml logs backend | grep "demo hospital"`.

1. **`reception@demo.test`**: The day board shows one column per doctor, with free times in green. Go to the next weekday,
   click a free time, find "Asha", and book. Click the appointment to move or cancel it.
2. Open **AI receptionist**, start a conversation and type:
   - `I want to book an appointment with Dr. Meera Rao`
   - `1 please, my name is Ravi Kumar and my phone is 9123456789`
   - `Yes`

   The booking is now on the day board. Start another conversation with `I have severe chest pain` to see it handed to a person.
3. **`doctor@demo.test`**: Dr. Rao sees only her own appointments and hours.
4. **`admin@demo.test`**: Add time off for a doctor and watch the free times disappear. Invite a colleague: the message with
   the link is printed in the backend's log. **Access log** shows who viewed or changed patient data.
5. **`platform@demo.test`**: Add a second hospital. Its admin sees nothing of the first one.

**As a patient:** open <http://localhost:3000/patient/demo>, choose a language and enter an Indian mobile number. The code
is printed in the backend's log instead of being sent by SMS. Other hospitals switch this on in the settings of the AI
receptionist. Ask `What are the visiting hours?` to get an answer with its source, and `Is there parking?` to see the
promise of a call: the question is then listed under **AI receptionist** for staff. Admins change the approved texts under
**Information**.

Under **My appointments**, patients book, move and cancel without the assistant. On the day they see their token and how
many patients are before them. Staff call patients with **Call next** on the day board.

With `NIVA_VOICE_ENABLED=true`, patients can also speak and have answers read aloud, as far as their browser supports
their language. Niva receives only the text.

To use a real model, set `NIVA_AI_LLM_PROVIDER` and the API key in `infrastructure/.env`
([details](ai-services/ai-receptionist/README.md)). To remove everything, including the data:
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

Web app: <http://localhost:3000>. API: <http://localhost:8080/api/v1>. Swagger UI (dev only):
<http://localhost:8080/swagger-ui/index.html>.

Settings are environment variables. The defaults suit local development. All are listed with their meaning in
[`backend/.env.example`](backend/.env.example), [`ai-services/ai-receptionist/.env.example`](ai-services/ai-receptionist/.env.example),
[`frontend/.env.example`](frontend/.env.example) and [`infrastructure/.env.example`](infrastructure/.env.example).

## Test

| Command | Checks |
|---|---|
| `cd backend && ./mvnw verify` | Rules, module boundaries, API and tenant isolation against real MySQL and Redis (needs Docker) |
| `cd ai-services/ai-receptionist && .venv/bin/python -m pytest` | Conversations, tools, tokens, providers |
| `cd frontend && npm test` | Session, API client, roles, times |
| `cd frontend && npm run build && npm run e2e` | The web app in a browser, against a simulated backend |
| `NIVA_DEMO_PASSWORD=... python infrastructure/smoke_test.py` | All services of the running demo together |

GitHub Actions runs all of them.

## Documentation

- [Architecture](docs/architecture.md), [decision records](docs/adr/README.md) and [smaller decisions](docs/decisions-log.md)
- [Deployment](docs/deployment.md)
- [Security review of the patient pages](docs/security-review-patient-pages.md)
- [API](docs/api/README.md): OpenAPI and Postman
- [Backend modules](docs/modules/all-docs.adoc), generated from the code
