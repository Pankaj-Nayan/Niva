# Feature parity with NIVA-AI

Niva re-implements the features of the earlier NIVA-AI prototype
([github.com/Hardik-Khandelwal-0524/NIVA-AI](https://github.com/Hardik-Khandelwal-0524/NIVA-AI)). The prototype was
read for **behaviour only**: no code, prompts, assets, avatar or data were copied. This page maps each of its features
to what Niva has, with the honest status.

**Status:** **Done**: works end to end with tests. **Partial**: works, with a gap named in the notes. **Not done**: not built.
**Mode:** what runs without accounts, and what turns it real. "Mock" parts show a "Key not set" notice under
**Developer tools** ([ADR-0031](adr/0031-staff-workspace-masking-live-view-dev-tools.md)).
"Initial build" means it was built before pull requests were used (before #1).

## Patients

| Feature | Status | PR | Docs | Mode | Notes |
|---|---|---|---|---|---|
| Patient services hub (talk, messages, my care, blood) | Done | #14 | [ADR-0025](adr/0025-installable-patient-app.md) | No account needed | `/care`, one entry for every patient service. |
| Phone + one-time code login, stay signed in | Partial | #16 | [ADR-0020](adr/0020-patients-stay-signed-in-on-their-phones.md), [docs/auth](auth/) | SMS: development log sender; real with Twilio (`NIVA_SMS_SENDER=twilio` and Twilio keys) | Devices revocable under My Care. **Not done:** passkeys, a Lighthouse mobile run, tests in WebKit (CI runs Chromium only). |
| Chat with the AI receptionist (web widget and patient page) | Done | Initial build, #11, #6 | [ADR-0013](adr/0013-ai-receptionist-conversation-design.md), [ADR-0016](adr/0016-patient-chat-with-verified-phone.md) | Mock model by default; real with `NIVA_AI_LLM_PROVIDER=anthropic` or `openai` (also OpenAI-compatible endpoints) | English, Hindi, Kannada. Patients agree before the assistant answers. |
| Speak to the chat in the browser | Done | #5 | [decisions log](decisions-log.md) | The browser's own speech service | Behind a flag; depends on browser support. |
| Booking, moving and cancelling by chat | Done | Initial build, #18 | [ADR-0021](adr/0021-ai-changes-rest-on-looked-up-facts.md) | As the chat | The model proposes, code checks: only looked-up times and appointments, the caller confirms. |
| Booking without the assistant (My Care) | Done | #14, #16 | [ADR-0020](adr/0020-patients-stay-signed-in-on-their-phones.md) | No account needed | |
| Family members under one phone, with consent | Done | #23 | [ADR-0024](adr/0024-family-members-under-one-number.md) | No account needed | |
| Installable patient app (PWA), next visit, live queue token | Partial | #24 | [ADR-0025](adr/0025-installable-patient-app.md) | No account needed | **Not done:** Web Push; a closed app can't remind. |
| Medicine reminders | Partial | #25, #26 | [ADR-0026](adr/0026-medicine-reminders-entered-by-staff.md) | No account needed | Entered by doctors and nurses only; the AI never advises on medicines. **Not done:** a reminder that reaches a closed app (no push, no SMS per dose). |
| Blood Finder (blood banks, consenting donors) | Partial | #27 | [ADR-0027](adr/0027-blood-finder.md) | Blood banks from a verified file imported by an admin | A guided search with the nearest blood bank first, worked out on the device. Donor numbers only with consent, limited per day. A patient's export and erasure include their donor registration (#38). Staff see donor numbers masked; views and reveals are in the access log (#39). **Gaps:** a donor who isn't a patient can only withdraw, not be deleted; no stock levels and no alerts to donors. |
| Voice calls with the assistant | Partial | #30 | [ADR-0030](adr/0030-voice-calls.md) | LiveKit runs in compose; speech is mock (callers type) until `NIVA_VOICE_SPEECH_PROVIDER=sarvam` and `NIVA_VOICE_SARVAM_API_KEY`; the call button needs `NIVA_VOICE_ENABLED=true` | From the browser only: **no phone number** (no telephony). Sarvam has not been tried with a real key. Speech is found by loudness. Transcript only, no audio stored. |
| WhatsApp messages (confirmations, reminders) with SMS fallback | Done | #28 | [ADR-0028](adr/0028-whatsapp-messages-with-sms-fallback.md) | Log sender; real with `NIVA_WHATSAPP_SENDER=twilio`, Twilio keys and approved templates | Only to patients who opted in. |
| Conversations on WhatsApp and Telegram | Partial | #29 | [ADR-0029](adr/0029-conversations-on-whatsapp-and-telegram.md) | Simulator for development; real with `NIVA_WEBHOOK_BASE_URL`, `NIVA_TWILIO_AUTH_TOKEN` (WhatsApp) and a bot token per hospital (Telegram) | **Gaps:** after taking over, staff can't write back into WhatsApp or Telegram, so they phone the patient; Telegram chats without a shared number are not linked to a patient for export or erasure (they expire after 180 days). |

## Staff

| Feature | Status | PR | Docs | Mode | Notes |
|---|---|---|---|---|---|
| Appointments and the day board | Done | Initial build | [architecture](architecture.md) | No account needed | Booking can't double-book; idempotent requests. |
| Patient register and search | Done | Initial build, #9, #10 | [ADR-0019](adr/0019-encrypted-patient-details.md) | No account needed | Patient details encrypted in the database. |
| Doctor tools: own schedule, queue tokens, calling the next patient | Done | Initial build | [architecture](architecture.md) | No account needed | |
| Reception chat with the assistant (for callers on the phone) | Done | Initial build, #11 | [ADR-0013](adr/0013-ai-receptionist-conversation-design.md) | As the chat | The caller agrees before the assistant handles it. |
| Emergency fast track (urgency in every message, only rises) | Done | #19, #20, #21 | [ADR-0022](adr/0022-urgent-conversations-reach-staff-at-once.md) | Rules in English, Hindi, Kannada; no account needed | HIGH stops the assistant, tells the caller to call 112 and alerts staff live. |
| Care queue, escalation, handover history | Done | #22 | [ADR-0023](adr/0023-care-queue.md) | No account needed | Only staff clear an escalation. Live alerts are held in memory per backend instance. |
| Answers only from approved hospital documents, callback tasks | Partial | Initial build | [ADR-0018](adr/0018-answers-only-from-approved-documents.md) | No account needed | No source, no answer: a person calls back. **Different from the prototype:** no semantic (vector) search; the model reads whole documents, which fits the limit of 100 short texts per hospital. PDF and Word files are not read. |
| Live view of all AI conversations, take-over | Partial | #31 | [ADR-0031](adr/0031-staff-workspace-masking-live-view-dev-tools.md) | No account needed | Taking over stops the assistant; staff answer by phone (see WhatsApp and Telegram). |
| Response-time panel | Done | #31 | [ADR-0031](adr/0031-staff-workspace-masking-live-view-dev-tools.md) | No account needed | Care cases and callbacks; closed callbacks are deleted after a while, so their times cover recent ones. |
| Masked phone numbers and birth dates, reveal with a logged reason | Done | #31 | [ADR-0031](adr/0031-staff-workspace-masking-live-view-dev-tools.md) | No account needed | For every staff role, including the Blood Finder donor list. |
| Access log of patient data | Done | #9, #31 | [decisions log](decisions-log.md) | No account needed | Admins filter by person, action and reveal reason. |
| Sent messages (outbox) | Done | #28 | [ADR-0028](adr/0028-whatsapp-messages-with-sms-fallback.md) | As WhatsApp and SMS | |

## Administration and platform

| Feature | Status | PR | Docs | Mode | Notes |
|---|---|---|---|---|---|
| Staff accounts by invitation, roles | Done | Initial build | [ADR-0008](adr/0008-account-provisioning-no-self-registration.md) | Email: log sender; real with `NIVA_NOTIFICATION_SENDER=smtp` and `NIVA_SMTP_*` | Second login step for administrators ([ADR-0017](adr/0017-second-login-step-for-administrators.md)). |
| Departments, doctors, hospital documents, settings | Done | Initial build | [architecture](architecture.md) | No account needed | |
| Several hospitals on one installation | Done | Initial build | [ADR-0007](adr/0007-multi-tenancy-shared-schema.md) | No account needed | Every table has `hospital_id`, with cross-hospital tests. |
| Developer tools (service status, AI tool calls, simulator, API) | Done | #31 | [ADR-0031](adr/0031-staff-workspace-masking-live-view-dev-tools.md) | No account needed | Hospital admins only; keys are named, never shown. |
| AI safety evals and stack smoke test in CI | Done | #32 | [AI receptionist README](../ai-services/ai-receptionist/README.md) | Mock model, no network | 40 conversation evals over 5 rules; the smoke test starts every service with Docker Compose. |

## Not built

- **Web Push** for the patient app and medicine reminders (ADR-0025, ADR-0026).
- **Phone-number calls** (telephony or SIP); voice works from the browser only.
- **Staff replies inside WhatsApp and Telegram** after a take-over.
- **Passkeys** for patients, a **Lighthouse** mobile run and **WebKit** browser tests.
- **Semantic search** over hospital documents (left out by decision, ADR-0018).
- Live alerts **across several backend instances** (they are held in memory; Redis would carry them).
