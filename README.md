# Niva — AI-Powered Hospital Management & Reception Platform

\<p align="center">   \<strong>One intelligent platform. Better hospital experiences.\</strong> \</p>

\<p align="center">   A multi-tenant hospital platform combining AI-powered reception, appointment management, patient services, voice interactions and secure clinical workflows. \</p>

\<p align="center">   \<a href="[https://github.com/Pankaj-Nayan/Niva](https://github.com/Pankaj-Nayan/Niva)">GitHub Repository\</a> •   \<a href="[https://github.com/Pankaj-Nayan/Niva/issues](https://github.com/Pankaj-Nayan/Niva/issues)">Issues\</a> •   \<a href="[https://github.com/Pankaj-Nayan/Niva/pulls](https://github.com/Pankaj-Nayan/Niva/pulls)">Pull Requests\</a> \</p>

---

## Overview

**Niva** is an AI-powered hospital management and patient engagement platform designed to simplify hospital operations and improve the patient experience.

Traditional hospital reception processes often involve long queues, repetitive phone calls, manual appointment scheduling and fragmented communication.

Niva brings these workflows together through an intelligent digital receptionist and a centralized hospital management platform.

Patients can interact with the AI receptionist, discover doctors, book appointments, access hospital information, receive reminders and communicate with hospital staff.

Hospital administrators and healthcare staff get dedicated workspaces to manage appointments, patients, doctors, departments, urgent cases and communication.

Niva supports multiple hospitals through a tenant-isolated architecture.

### Core Philosophy

> The model proposes. The code decides.

AI is used to understand conversations and assist with workflows, while the backend remains responsible for authorization, validation, business rules and persistent data.

The AI does not independently diagnose patients, prescribe medication or execute unconfirmed appointments.

---

## Key Features

### 1. AI Hospital Receptionist

- AI-powered patient conversations.
- Multilingual interactions in English, Hindi and Kannada.
- Doctor discovery and appointment assistance.
- Appointment booking, rescheduling and cancellation.
- Answers grounded in hospital-approved information.
- Patient consent before executing appointment changes.
- Human handoff when the assistant cannot safely resolve a request.
- Conversation history and auditing.

### 2. Browser-Based Voice Receptionist

- Voice interactions through the patient's browser.
- WebRTC-powered communication using LiveKit.
- Dedicated Python voice agent.
- Speech integration through Sarvam AI.
- Conversation captions and transcripts.
- Call controls, interruptions and handoff handling.
- Audio is not persistently stored.

Voice calling is browser-based; conventional telephone/SIP calling is not implemented.

### 3. Appointment Management

- Doctor availability management.
- Appointment scheduling.
- Rescheduling and cancellation.
- Appointment status tracking.
- Daily appointment board.
- Doctor-specific schedules.
- Queue token management.
- Protection against double-booking.

### 4. Patient Management

- Patient registration and directory.
- Patient search.
- Phone-based authentication with one-time codes.
- Patient appointment history.
- Family member management with consent.
- Medicine reminders.
- Privacy-aware access to patient information.

### 5. Blood Finder

- Blood bank directory.
- Blood bank data import through verified files.
- Blood group-based discovery.
- Location-aware search.
- Volunteer donor registration with consent.
- Masked donor contact information.
- Controlled contact-number reveal.
- Access logging for sensitive information.

*Some donor lifecycle and real-time availability capabilities remain incomplete.*

### 6. Emergency Detection & Staff Handoff

- Urgency detection in English, Hindi and Kannada.
- Emergency escalation.
- Immediate human handoff.
- Care queue for urgent conversations.
- Staff takeover of AI conversations.
- Handover history.
- Emergency guidance directing patients to call 112.

### 7. Medicine Reminders

- Doctors and nurses can create reminders.
- Patients can view their reminders.
- Dose-taking status tracking.
- Patient-facing medicine information.

Niva does not use AI to prescribe medicines or determine dosages.

### 8. Messaging & Notifications

- Appointment-related notifications.
- WhatsApp integration through Twilio.
- SMS fallback.
- Telegram conversation support.
- Staff notification workflows.
- Notification delivery tracking.
- Development simulators for external messaging providers.

Real external messaging requires provider credentials and configuration.

### 9. Hospital Administration

- Multi-hospital management.
- Hospital registration and suspension.
- Department management.
- Doctor management.
- Staff invitations and role management.
- Hospital-approved information management.
- AI receptionist configuration.
- Developer tools and service status.
- Audit logs and access history.

### 10. Security & Privacy

- Role-based access control.
- JWT-based authentication.
- Refresh-token lifecycle management.
- Hospital-level tenant isolation.
- Encrypted patient details.
- Masked phone numbers and birth dates.
- Reason-based sensitive-data access.
- Audit logging.
- Restricted AI tool execution.
- Consent-based workflows.

---

## System Architecture

Niva uses a modular monolith for its core business backend, supported by independently deployable AI services.

```mermaid
flowchart TB
    P[Patients] --> FE[Next.js Frontend]
    S[Hospital Staff] --> FE

    FE --> BE[Spring Boot Backend]

    BE --> DB[(MySQL)]
    BE --> R[(Redis)]

    BE --> AI[AI Receptionist - FastAPI]
    BE --> VA[Voice Agent - FastAPI]

    AI --> LLM[LLM Provider]
    AI --> BE

    P <-->|WebRTC| LK[LiveKit]
    VA <-->|Audio| LK
    VA --> SP[Speech Provider]
    VA --> BE

    BE --> MSG[WhatsApp / Telegram / SMS]
```

### Architectural Principles

1. **Backend as the system of record:** All business data and business decisions belong to the Spring Boot backend.
2. **Tenant isolation:** Hospital-owned data is restricted to the authenticated hospital.
3. **Controlled AI execution:** AI services interact with backend functionality through restricted APIs.
4. **Modular architecture:** Business capabilities are organized into Spring Modulith modules.
5. **Independent AI services:** AI receptionist and voice processing run as separate FastAPI services.
6. **Privacy by design:** Sensitive information is protected through masking, encryption and audit logging.

### Technology Stack

| Layer               | Technologies                                      |
| ------------------- | ------------------------------------------------- |
| Frontend            | Next.js, React, TypeScript                        |
| UI                  | Tailwind CSS                                      |
| Backend             | Java 25, Spring Boot 4.2.1                        |
| Architecture        | Spring Modulith                                   |
| AI Services         | Python, FastAPI                                   |
| AI Models           | Anthropic / OpenAI-compatible providers / Mock    |
| Voice               | LiveKit, WebRTC, Sarvam AI                        |
| Database            | MySQL 8.4                                         |
| Caching             | Redis 7.4                                         |
| ORM                 | Spring Data JPA, Hibernate                        |
| Database Migrations | Flyway                                            |
| Authentication      | Spring Security, JWT                              |
| API Documentation   | Springdoc OpenAPI                                 |
| Testing             | JUnit, Testcontainers, Pytest, Vitest, Playwright |
| Containerization    | Docker, Docker Compose                            |
| CI/CD               | GitHub Actions                                    |

---

## Repository Structure

```text
Niva/
│
├── backend/
│   ├── src/
│   │   ├── main/
│   │   │   ├── java/
│   │   │   │   └── com/niva/backend/
│   │   │   │       ├── identity/
│   │   │   │       ├── hospital/
│   │   │   │       ├── department/
│   │   │   │       ├── doctor/
│   │   │   │       ├── patient/
│   │   │   │       ├── appointment/
│   │   │   │       ├── receptionist/
│   │   │   │       ├── medicine/
│   │   │   │       ├── blood/
│   │   │   │       ├── notification/
│   │   │   │       ├── audit/
│   │   │   │       ├── knowledge/
│   │   │   │       ├── demo/
│   │   │   │       └── shared/
│   │   │   └── resources/
│   │   └── test/
│   └── pom.xml
│
├── ai-services/
│   ├── ai-receptionist/
│   │   ├── app/
│   │   ├── evals/
│   │   └── requirements.txt
│   │
│   └── voice-agent/
│       ├── app/
│       └── requirements.txt
│
├── frontend/
│   ├── src/
│   ├── public/
│   ├── e2e/
│   └── package.json
│
├── infrastructure/
│   ├── docker-compose.yml
│   ├── .env.example
│   └── smoke_test.py
│
├── docs/
│   ├── adr/
│   ├── architecture.md
│   ├── deployment.md
│   ├── demo-script.md
│   ├── feature-parity.md
│   └── api/
│
├── .github/
│   └── workflows/
│
└── README.md
```

---

## Getting Started

### Prerequisites

Install the following:

- Git
- Docker Desktop with Docker Compose
- JDK 25
- Node.js 22 or newer
- Python 3.12 or newer

Docker Compose is sufficient to run the complete demo stack.

### 1. Clone the Repository

```bash
git clone https://github.com/Pankaj-Nayan/Niva.git
cd Niva
```

### 2. Configure Environment Variables

Create the local infrastructure environment file:

```bash
cp infrastructure/.env.example infrastructure/.env
```

On Windows PowerShell:

```powershell
Copy-Item infrastructure/.env.example infrastructure/.env
```

Configure your demo password in `infrastructure/.env`:

```env
MYSQL_USER=niva
MYSQL_PASSWORD=niva
MYSQL_ROOT_PASSWORD=niva-root

BACKEND_PROFILES=dev,demo

NIVA_DEMO_PASSWORD=your-secure-local-demo-password

NIVA_AI_LLM_PROVIDER=mock
NIVA_VOICE_ENABLED=false
NIVA_VOICE_SPEECH_PROVIDER=mock
```

The mock configuration allows the application to run without external AI or speech-provider credentials.

**Important:** These are local development defaults. Never reuse development credentials in production.

### 3. Start the Complete Application

Run:

```bash
docker compose -f infrastructure/docker-compose.yml --profile app up -d --build --wait
```

Docker Compose starts the application services:

- Frontend
- Spring Boot backend
- AI receptionist
- Voice agent
- LiveKit
- MySQL
- Redis

### 4. Access Niva

| Service           | URL                                                                                                |
| ----------------- | -------------------------------------------------------------------------------------------------- |
| Frontend          | [http://localhost:3000](http://localhost:3000)                                                     |
| Backend API       | [http://localhost:8080/api/v1](http://localhost:8080/api/v1)                                       |
| Swagger UI        | [http://localhost:8080/swagger-ui/index.html](http://localhost:8080/swagger-ui/index.html)         |
| Backend health    | [http://localhost:8080/actuator/health](http://localhost:8080/actuator/health)                     |
| Backend readiness | [http://localhost:8080/actuator/health/readiness](http://localhost:8080/actuator/health/readiness) |

### 5. Check Docker Containers

```bash
docker compose -f infrastructure/docker-compose.yml --profile app ps
```

View backend logs:

```bash
docker compose -f infrastructure/docker-compose.yml --profile app logs -f backend
```

View AI receptionist logs:

```bash
docker compose -f infrastructure/docker-compose.yml --profile app logs -f ai-receptionist
```

View voice-agent logs:

```bash
docker compose -f infrastructure/docker-compose.yml --profile app logs -f voice-agent
```

Stop the application:

```bash
docker compose -f infrastructure/docker-compose.yml --profile app down
```

This preserves database volumes. Use `down -v` only when intentionally deleting the local database and other named volumes.

---

## Demo Accounts

The demo profile creates sample accounts for different roles.

| Role                   | Demo account          |
| ---------------------- | --------------------- |
| Platform Administrator | `platform@demo.test`  |
| Hospital Administrator | `admin@demo.test`     |
| Receptionist           | `reception@demo.test` |
| Nurse                  | `nurse@demo.test`     |
| Doctor                 | `doctor@demo.test`    |

All demo accounts use the password configured through `NIVA_DEMO_PASSWORD`.

If it is generated automatically, inspect the backend logs for the generated demo password.

Never publish demo credentials in a production environment.

### Patient Demo

Open:

```text
http://localhost:3000/care/demo
```

Use the built-in Demo patient panel to explore patient workflows without needing an external SMS provider.

---

## Voice Calling Configuration

Niva supports browser-based voice calls through LiveKit.

To enable the patient-facing call interface:

```env
NIVA_VOICE_ENABLED=true
```

For actual speech recognition and synthesis, configure Sarvam AI:

```env
NIVA_VOICE_SPEECH_PROVIDER=sarvam
NIVA_VOICE_SARVAM_API_KEY=your-sarvam-api-key
```

The mock voice provider does not provide real speech recognition. It allows the call workflow to be demonstrated with text input and simulated audio output.

After changing environment variables, recreate the affected application containers.

---

## AI Provider Configuration

The AI receptionist supports a mock provider by default.

For Anthropic:

```env
NIVA_AI_LLM_PROVIDER=anthropic
ANTHROPIC_API_KEY=your-api-key
```

For OpenAI:

```env
NIVA_AI_LLM_PROVIDER=openai
OPENAI_API_KEY=your-api-key
```

OpenAI-compatible endpoints can also be configured using `NIVA_AI_OPENAI_BASE_URL`.

Provider credentials must remain in local environment files or a proper secrets manager. Never commit API keys.

---

## Testing

Niva includes automated tests across the frontend, backend and AI services.

### Backend

```bash
cd backend
./mvnw verify
```

Checks backend functionality, module boundaries, API behaviour and database-related tests.

### AI Receptionist

```bash
cd ai-services/ai-receptionist
python -m pytest
```

Safety evaluations:

```bash
python -m pytest evals
```

These evaluate emergency handling, medical safety, patient isolation, prompt injection and appointment confirmation.

### Voice Agent

```bash
cd ai-services/voice-agent
python -m pytest
```

### Frontend

```bash
cd frontend
npm ci
npm run lint
npm run typecheck
npm test
npm run build
npm run e2e
```

### Full-Stack Smoke Test

With the Docker stack running:

```bash
python infrastructure/smoke_test.py
```

GitHub Actions runs automated checks as part of the pull-request workflow.

---

## Security Considerations

Niva handles sensitive healthcare-related information, so security is a core architectural concern.

Implemented safeguards include:

- Role-based authorization.
- Hospital-level data isolation.
- Backend-controlled JWT issuance and validation.
- Restricted AI service permissions.
- Encrypted patient details.
- Masked patient contact information.
- Logged access to sensitive records.
- Consent before appointment changes.
- Emergency escalation rules.
- Protection against unsupported AI actions.

**Niva is a development project and should not be treated as a certified clinical or production healthcare system without an appropriate security, privacy, legal and operational review.**

---

## Current Limitations

Transparency matters. The following capabilities are partial or not implemented yet:

| Capability                                    | Current state                                                                 |
| --------------------------------------------- | ----------------------------------------------------------------------------- |
| AI text receptionist                          | Implemented; mock provider by default                                         |
| Browser voice calling                         | Partial; feature flag and speech-provider configuration required              |
| Real speech through Sarvam                    | Integration available; real-key validation still required                     |
| Phone-number/SIP calling                      | Not implemented                                                               |
| WhatsApp messaging                            | Provider integration available; requires configuration and approved templates |
| WhatsApp/Telegram staff replies after handoff | Incomplete                                                                    |
| Blood Finder                                  | Partial; donor lifecycle and stock/alert features have gaps                   |
| Medicine reminders                            | Implemented; no closed-app push delivery                                      |
| Patient PWA                                   | Partial; Web Push not implemented                                             |
| Semantic search over hospital documents       | Not implemented                                                               |
| WebKit browser testing                        | Not implemented                                                               |

See [Feature Parity](docs/feature-parity.md) for the detailed status of individual features.

---

## Documentation

More detailed engineering documentation is available in the repository:

- [System Architecture](docs/architecture.md)
- [Deployment Guide](docs/deployment.md)
- [Demo Script](docs/demo-script.md)
- [Feature Parity](docs/feature-parity.md)
- [Architecture Decision Records](docs/adr/README.md)
- [API Documentation](docs/api/README.md)
- [Backend Documentation](backend/README.md)
- [Frontend Documentation](frontend/README.md)
- [AI Receptionist Documentation](ai-services/ai-receptionist/README.md)
- [Voice Agent Documentation](ai-services/voice-agent/README.md)

---

## Contributing

Contributions, bug reports and suggestions are welcome.

1. Fork the repository.
2. Create a feature branch.
3. Implement your changes with appropriate tests.
4. Run the relevant checks.
5. Submit a pull request describing the changes.

Please avoid committing secrets, credentials, environment files or real patient information.

---

## Future Scope

Potential areas for continued development include:

- Reliable production voice infrastructure.
- Patient push notifications.
- Improved hospital knowledge retrieval.
- Cross-instance real-time event delivery.
- Expanded patient authentication options.
- Improved multilingual speech capabilities.
- More complete donor management and availability workflows.
- Production deployment and observability improvements.

---

## License

Add the repository's chosen license here once it has been formally selected.

---

\<p align="center">
&#x20; \<strong>Niva — Making hospital interactions simpler, safer and smarter.\</strong>
\</p>

\<p align="center">
&#x20; Built with Java, Spring Boot, Python, FastAPI, Next.js and AI.
\</p>
