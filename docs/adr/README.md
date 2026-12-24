# Architecture decision records

Each ADR records one significant decision: its context, the decision itself, and its consequences.
ADRs are immutable once accepted. To change a decision, add a new ADR that supersedes the old one.

| # | Decision | Status |
|---|---|---|
| [0001](0001-monorepo.md) | Single monorepo for backend, AI services, frontend and infrastructure | Accepted |
| [0002](0002-modular-monolith-spring-modulith.md) | Backend as a modular monolith, enforced with Spring Modulith | Accepted |
| [0003](0003-self-issued-jwt-authentication.md) | Self-issued RS256 JWTs with rotating refresh tokens | Accepted (amended by 0008, 0015) |
| [0004](0004-flyway-schema-migrations.md) | Flyway owns the database schema; Hibernate only validates | Accepted |
| [0005](0005-testcontainers-integration-tests.md) | Integration tests against real MySQL/Redis via Testcontainers | Accepted |
| [0006](0006-python-fastapi-ai-services.md) | AI functionality in independent Python FastAPI services | Accepted |
| [0007](0007-multi-tenancy-shared-schema.md) | Multi-tenancy: shared schema, `hospital_id` + Hibernate `@TenantId`, fail closed | Accepted |
| [0008](0008-account-provisioning-no-self-registration.md) | Accounts are provisioned; no public self-registration | Accepted |
| [0009](0009-service-to-service-authentication.md) | Service-to-service auth with asymmetric service JWTs | Superseded by 0012 |
| [0010](0010-ai-receptionist-tool-based-integration.md) | AI receptionist acts only through backend tools | Accepted (design) |
| [0011](0011-transactional-notification-outbox.md) | Transactional outbox for notifications | Accepted |
| [0012](0012-backend-issued-service-tokens.md) | Backend-issued, conversation-scoped service tokens | Accepted |
| [0013](0013-ai-receptionist-conversation-design.md) | AI receptionist conversation design | Accepted |
| [0014](0014-frontend-session.md) | Session handling in the frontend | Accepted |
| [0015](0015-immediate-access-revocation.md) | Access tokens are checked against the account on every request | Accepted |
| [0016](0016-patient-chat-with-verified-phone.md) | Patients chat on the website with a verified phone number | Accepted (amended by 0020) |
| [0017](0017-second-login-step-for-administrators.md) | Second login step (TOTP) for administrators | Accepted |
| [0018](0018-answers-only-from-approved-documents.md) | Answers about the hospital only from approved documents | Accepted |
| [0019](0019-encrypted-patient-details.md) | Patient details are encrypted in the database | Accepted |
| [0020](0020-patients-stay-signed-in-on-their-phones.md) | Patients stay signed in on their own phones | Accepted |
| [0021](0021-ai-changes-rest-on-looked-up-facts.md) | The AI receptionist's changes rest on looked-up facts, and its replies are checked | Accepted |
| [0022](0022-urgent-conversations-reach-staff-at-once.md) | Urgent conversations reach staff at once, and only staff end them | Accepted |
| [0023](0023-care-queue.md) | Urgent conversations become cases that only staff move on and close | Accepted |
| [0024](0024-family-members-under-one-number.md) | Family members are reached through one verified number, with consent | Accepted |
| [0025](0025-installable-patient-app.md) | The patient services are an installable app that stores no personal data on the phone | Accepted |
| [0026](0026-medicine-reminders-entered-by-staff.md) | Medicine reminders are entered by doctors and nurses only; the AI never advises on medicines | Accepted |
| [0027](0027-blood-finder.md) | Blood Finder lists blood banks from a verified file and reaches donors only with their consent | Accepted |
| [0028](0028-whatsapp-messages-with-sms-fallback.md) | WhatsApp messages go only to patients who opted in, through Twilio, with SMS when WhatsApp can't deliver | Accepted |
| [0029](0029-conversations-on-whatsapp-and-telegram.md) | Patients talk to the assistant on WhatsApp and Telegram, after agreeing in the chat; Telegram needs their own number first | Accepted |
| [0030](0030-voice-calls.md) | Patients talk with the assistant on a voice call from the browser, through self-hosted LiveKit; Sarvam AI or a mock for speech; transcript only | Accepted |
| [0031](0031-staff-workspace-masking-live-view-dev-tools.md) | Staff see contact details masked until they say why; the front desk watches AI conversations live; admins get developer tools | Accepted |

Template: `# NNNN. Title` followed by **Status**, **Date**, **Context**, **Decision**, **Consequences**.
