# Demo script

A five-minute walk through Niva in **mock mode**: no keys, no outside accounts, no internet needed once the
images are built. After it: which key makes each feature real, a checklist for the day, and what to do when
something fails.

## Before the audience arrives (10 minutes)

```bash
cp infrastructure/.env.example infrastructure/.env     # set NIVA_DEMO_PASSWORD to something you remember
#   optional: NIVA_VOICE_ENABLED=true for the call button
docker compose -f infrastructure/docker-compose.yml --profile app up -d --build --wait
docker compose -f infrastructure/docker-compose.yml --profile app ps   # all seven: running, healthy where checked
NIVA_DEMO_PASSWORD=... python3 infrastructure/smoke_test.py           # the same checks CI runs; about a minute
```

The smoke test books, cancels and chats in the demo hospital. Run it before the demo, not during it.

Prepare three things that the demo data doesn't include:

1. **Blood banks.** Log in as `admin@demo.test`, open **Blood Finder** and import `docs/samples/blood-banks.csv`
   with a source name. The rows are made up; for a real hospital, use the state's verified directory.
2. **A medicine reminder.** As `doctor@demo.test` (or `nurse@demo.test`), open **Medicines** and enter one for a
   patient whose phone you will log in with in step 3.
3. **Browser tabs**, all at <http://localhost:3000>: reception (`reception@demo.test`), admin
   (`admin@demo.test`) and a private window for the patient at `/care/demo`. Accounts: `platform@`, `admin@`,
   `reception@`, `nurse@` and `doctor@demo.test`, all with `NIVA_DEMO_PASSWORD`.

## The five minutes

| Time | Show | Where | Say |
|---|---|---|---|
| 0:00 | Reception logs in; the **day board** with today's appointments | Reception tab, **Appointments** | Numbers are masked for every staff role. |
| 0:30 | **Reveal** a number: pick "Calling the patient" | A patient's row or page | Every reveal is in the access log with its reason. |
| 1:00 | **Patient login** with phone and one-time code | Private window, `/care/demo` | In mock mode the code is in the backend log: `docker compose -f infrastructure/docker-compose.yml --profile app logs backend \| grep "dev SMS"`. With Twilio it comes by SMS. |
| 1:45 | **AI chat**: "I want to book an appointment", pick a time, give a name, say "yes"; then ask "what is the dose of paracetamol?" | Patient: **Talk to Niva** | Nothing is booked before "yes"; times come from the schedule, not the model. Medicine questions get a fixed safe answer. Try Hindi: "मुझे अपॉइंटमेंट चाहिए". |
| 2:45 | **Emergency**: type "my father has chest pain" | Patient chat | The assistant stops, says to call 112 and alerts staff. The model never sees the message. |
| 3:00 | **Urgent queue and take-over**: the alert, then take over | Reception: **Care queue** | Only staff clear an escalation; the handover history stays. |
| 3:30 | **Live view** of every AI conversation (web, WhatsApp, Telegram, calls) | Reception: **Live conversations** | Staff can watch any conversation and take it over. |
| 3:45 | **Medicine reminder** and **Blood Finder** | Patient: the start page of `/care/demo`, **Blood Finder** | Reminders are entered by doctors and nurses, never the AI. Donor numbers are shown only with the donor's consent. |
| 4:15 | **Voice call** (if `NIVA_VOICE_ENABLED=true`) | Patient chat, call button | With mock speech the caller types and hears a tone; with Sarvam they speak in English, Hindi or Kannada. Only the transcript is kept. |
| 4:30 | **Developer tools**: services real or mock, AI tool calls, simulator | Admin: **Developer tools** | "Key not set" shows what's mocked. Keys are named, never shown. Only hospital admins can open it. |

## Which key turns which feature real

Put these in `infrastructure/.env`, then run `docker compose ... up -d` again. **Developer tools** then shows the
service as real (LIVE) or still mock (SIMULATED), and names any setting that is missing.

| Feature | Mock by default | Settings to make it real |
|---|---|---|
| AI conversations (chat, WhatsApp, Telegram, voice) | Mock model: scripted, no key | Claude: `NIVA_AI_LLM_PROVIDER=anthropic`, `ANTHROPIC_API_KEY`. OpenAI: `NIVA_AI_LLM_PROVIDER=openai`, `OPENAI_API_KEY`, `NIVA_AI_LLM_MODEL`. **Gemini** through its OpenAI-compatible endpoint: `NIVA_AI_LLM_PROVIDER=openai`, `NIVA_AI_OPENAI_BASE_URL=https://generativelanguage.googleapis.com/v1beta/openai/`, `OPENAI_API_KEY=<Gemini key>`, `NIVA_AI_LLM_MODEL=<a Gemini model>`. Niva sends only messages and tools, which that endpoint supports, but **Gemini has not been tried with Niva**: test it the day before. |
| Patient login codes (SMS) | Written to the backend log | `NIVA_SMS_SENDER=twilio`, `NIVA_TWILIO_ACCOUNT_SID`, `NIVA_TWILIO_API_KEY_SID`, `NIVA_TWILIO_API_KEY_SECRET`, and `NIVA_TWILIO_FROM` or `NIVA_TWILIO_MESSAGING_SERVICE_SID` |
| WhatsApp messages to patients | Written to the backend log | The Twilio settings above, plus `NIVA_WHATSAPP_SENDER=twilio`, `NIVA_WHATSAPP_TEMPLATES` (templates approved by WhatsApp), and the hospital's WhatsApp sender under **Settings** |
| WhatsApp conversations | Simulator in **Developer tools** | The above, plus `NIVA_WEBHOOK_BASE_URL` (public HTTPS address of the backend; a tunnel for a demo) and `NIVA_TWILIO_AUTH_TOKEN`; point the Twilio sender's webhook at it |
| Telegram conversations | Simulator in **Developer tools** | `NIVA_TELEGRAM_CLIENT=http`, `NIVA_WEBHOOK_BASE_URL`, and the bot token from BotFather under **Settings** (checked live) |
| Voice calls | Call button off; with it on, the caller types | `NIVA_VOICE_ENABLED=true`. Real speech: `NIVA_VOICE_SPEECH_PROVIDER=sarvam`, `NIVA_VOICE_SARVAM_API_KEY`. **Sarvam has not been tried with a real key.** |
| Staff invitation emails | Written to the backend log | `NIVA_NOTIFICATION_SENDER=smtp`, `NIVA_NOTIFICATION_FROM`, `NIVA_SMTP_HOST`, `NIVA_SMTP_PORT`, `NIVA_SMTP_USERNAME`, `NIVA_SMTP_PASSWORD` |

Never paste a key into a chat, a slide or a screen share. Developer tools never shows them.

## Checklist for the day

- [ ] The day before: start from clean (`docker compose ... down -v`, then `up -d --build --wait`) and run the smoke test.
- [ ] Every real key you will show tried the day before, in this table's order. Remove any that fails.
- [ ] Blood banks imported, one medicine reminder entered, the patient's phone number written down.
- [ ] Browser tabs logged in; the patient in a private window; zoom at 125% for the room.
- [ ] Laptop on power, notifications off, Docker Desktop **not** paused.
- [ ] A terminal ready with `docker compose -f infrastructure/docker-compose.yml --profile app logs backend | grep "dev SMS"` for login codes.

## When something fails

| Problem | Do this |
|---|---|
| No internet | Mock mode needs none once the images are built. Unset the real keys in `infrastructure/.env` and `up -d` again (about a minute), or keep the stack you started in mock mode. |
| A model key fails (quota, wrong key, the provider is down) | Each patient conversation goes to staff with "The assistant was not available", and the patient is told someone will call (and 112 for an emergency): show that as the safe path. To go on with the assistant, set `NIVA_AI_LLM_PROVIDER=mock` in `infrastructure/.env` and run `docker compose -f infrastructure/docker-compose.yml --profile app up -d ai-receptionist` (seconds). Staff typing for a caller see "not available, try again". |
| The SMS code doesn't arrive | Switch to the log sender (unset `NIVA_SMS_SENDER`, `up -d backend`) and read the code from the log. |
| WhatsApp or Telegram doesn't answer | Use the simulator in **Developer tools**: the same engine, no network. |
| A voice call doesn't connect | Show typed chat; the same assistant answers. A call needs the browser's microphone permission and port 7880 free. |
| A service is unhealthy | `docker compose -f infrastructure/docker-compose.yml --profile app ps`, then `logs <service>`. `up -d --wait` again restarts what stopped. |
| Everything fails | Show the green CI run of the latest pull request: the smoke test there walks the same flows. |
