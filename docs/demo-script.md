# Demo script

A five-minute walk through Niva in **mock mode**: no keys, no outside accounts, no internet needed once the
images are built. After it: which key makes each feature real, a checklist for the day, and what to do when
something fails.

## Before the audience arrives (10 minutes)

Run the commands from the repository folder. Every command is given for Windows PowerShell and for bash.

**The demo password** of every demo account is the value of `NIVA_DEMO_PASSWORD` in `infrastructure/.env`, the
file you make in the first step. Choose it there; it is never written in this document, in a slide or in a
terminal on screen. Without it the backend picks a random one and writes it to its log.

PowerShell:

```powershell
Copy-Item infrastructure\.env.example infrastructure\.env   # once; then set NIVA_DEMO_PASSWORD in it
notepad infrastructure\.env                                 # optional: NIVA_VOICE_ENABLED=true for the call button
docker compose -f infrastructure/docker-compose.yml --profile app up -d --build --wait
docker compose -f infrastructure/docker-compose.yml --profile app ps   # all seven: running, healthy where checked
# The same checks CI runs, about a minute. Reads the password from infrastructure\.env without showing it.
$env:NIVA_DEMO_PASSWORD = (Select-String -Path infrastructure\.env -Pattern '^NIVA_DEMO_PASSWORD=(.+)$').Matches[0].Groups[1].Value
python infrastructure\smoke_test.py
Remove-Item Env:NIVA_DEMO_PASSWORD
```

bash:

```bash
cp infrastructure/.env.example infrastructure/.env     # once; then set NIVA_DEMO_PASSWORD in it
#   optional: NIVA_VOICE_ENABLED=true for the call button
docker compose -f infrastructure/docker-compose.yml --profile app up -d --build --wait
docker compose -f infrastructure/docker-compose.yml --profile app ps   # all seven: running, healthy where checked
NIVA_DEMO_PASSWORD="$(sed -n 's/^NIVA_DEMO_PASSWORD=//p' infrastructure/.env | tr -d '\r')" python3 infrastructure/smoke_test.py
```

The smoke test books, cancels and chats in the demo hospital. Run it before the demo, not during it.

The demo hospital comes with approved hospital information: opening and visiting hours, fees, the address and
phone numbers, departments, parking and how to book. It is made up (the numbers can't be dialled). A demo
database made by an older version gets it at the next start if it has no hospital information at all; one where
an admin has kept or edited some texts is left alone.

In mock mode the assistant knows a hospital question by its words. These are answered from the approved texts:
"What are the visiting hours?", "What are the opening hours?", "What is the address?", "Is there parking?" and
"How much is the consultation fee?". Others, such as "Which departments do you have?", get "a member of our staff
will call you back": the safe path, and a real model (see below) looks them up. Don't ask "What is the emergency
number?": the word *emergency* starts the emergency path, on purpose.

Prepare three things that the demo data doesn't include:

1. **Blood banks.** Log in as `admin@demo.test`, open **Blood Finder** and import `docs/samples/blood-banks.csv`
   with a source name. The rows are made up; for a real hospital, use the state's verified directory.
2. **A medicine reminder**, unless you show Devraj Thakur, who has one. As `doctor@demo.test` (or `nurse@demo.test`), open **Medicines** and enter one for a
   patient whose phone you will log in with in step 3.
3. **Browser tabs**, all at <http://localhost:3000>: reception (`reception@demo.test`), admin
   (`admin@demo.test`) and a private window for the patient at `/care/demo`. Accounts: `platform@`, `admin@`,
   `reception@`, `nurse@` and `doctor@demo.test`, all with the password in `infrastructure/.env`.

**Patients without a code.** **Talk to Niva**, **My Care** and **Messages** at `/care/demo` have a panel marked *Demo*
with four made-up patients. A tap signs in as one of them and signs the last one out:

| Patient | What there is to see |
|---|---|
| Meenakshi Kulkarni | A visit ahead, to move or cancel |
| Devraj Thakur | Medicines to mark as taken, on **Home** (Vitamin C, twice a day) |
| Savitri Bhat | Her daughter Ananya under her own number, with a visit |
| Nikhil Fernandes | Registered, nothing booked: book the first visit |

Restarting the backend gives them a new visit or reminder when the last one is over. The panel exists only with the
`demo` profile, and every use of it is in the access log: filter **Access log** by *Demo sign-in, without a code*.

**Login codes.** To show the real way in, enter a phone number instead. In mock mode the patient's one-time code is in the backend log. Keep a terminal ready with:

```powershell
docker compose -f infrastructure/docker-compose.yml --profile app logs backend | Select-String "dev SMS"
```

```bash
docker compose -f infrastructure/docker-compose.yml --profile app logs backend | grep "dev SMS"
```

The last line is the newest code.

## The five minutes

| Time | Show | Where | Say |
|---|---|---|---|
| 0:00 | Reception logs in; the **day board** with today's appointments | Reception tab, **Appointments** | Numbers are masked for every staff role. |
| 0:30 | **Reveal** a number: pick "Calling the patient" | A patient's row or page | Every reveal is in the access log with its reason. |
| 1:00 | **Patient login** with phone and one-time code (or tap a patient in the *Demo* panel) | Private window, `/care/demo` | In mock mode the code is in the backend log (see **Login codes** above). With Twilio it comes by SMS. |
| 1:45 | **AI chat**: "I want to book an appointment with Dr. Meera Rao", pick a time (1, 2 or 3), "My name is …", say "yes"; then ask "What are the visiting hours?" and "what is the dose of paracetamol?" | Patient: **Talk to Niva** | Nothing is booked before "yes"; times come from the schedule, not the model. Hospital questions are answered only from texts the admin approved, with the source shown (admin: **Hospital information**). Medicine questions get a fixed safe answer. Try Hindi: "मुझे अपॉइंटमेंट चाहिए". |
| 2:45 | **Emergency**: type "my father has chest pain" | Patient chat | The assistant stops, says to call 112 and alerts staff. The model never sees the message. |
| 3:00 | **Urgent queue and take-over**: the alert, then take over | Reception: **Care queue** | Only staff clear an escalation; the handover history stays. |
| 3:30 | **Live view** of every AI conversation (web, WhatsApp, Telegram, calls) | Reception: **Live conversations** | Staff can watch any conversation and take it over. |
| 3:45 | **Medicine reminder** and **Blood Finder** | Patient: the start page of `/care/demo`, **Blood Finder** | Reminders are entered by doctors and nurses, never the AI. Donor numbers are shown only with the donor's consent. |
| 4:15 | **Voice call** (if `NIVA_VOICE_ENABLED=true`) | Patient chat, call button | With mock speech the caller types and hears a tone; with Sarvam they speak in English, Hindi or Kannada. Only the transcript is kept. |
| 4:30 | **Developer tools**: services real or mock, AI tool calls, simulator | Admin: **Developer tools** | "Key not set" shows what's mocked. Keys are named, never shown. Only hospital admins can open it. |

## Which key turns which feature real

Put these in `infrastructure/.env`, then run `docker compose -f infrastructure/docker-compose.yml --profile app up -d` again (the same in PowerShell and bash). **Developer tools** then shows the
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

- [ ] The day before: rehearse on a fresh database and run the smoke test (see **A fresh rehearsal** below).
  Don't run `down -v` on the stack you demo with: it deletes its database volume (`niva_mysql-data`).
- [ ] Every real key you will show tried the day before, in this table's order. Remove any that fails.
- [ ] Blood banks imported, one medicine reminder entered, the patient's phone number written down.
- [ ] Browser tabs logged in; the patient in a private window; zoom at 125% for the room.
- [ ] Laptop on power, notifications off, Docker Desktop **not** paused.
- [ ] A terminal ready with the **Login codes** command.

## When something fails

| Problem | Do this |
|---|---|
| No internet | Mock mode needs none once the images are built. Unset the real keys in `infrastructure/.env` and `up -d` again (about a minute), or keep the stack you started in mock mode. |
| "What are the visiting hours?" gets "someone will call you back" | The hospital has no approved text that answers it. As `admin@demo.test`, open **Hospital information** and check the visiting rules are there. |
| A model key fails (quota, wrong key, the provider is down) | Each patient conversation goes to staff with "The assistant was not available", and the patient is told someone will call (and 112 for an emergency): show that as the safe path. To go on with the assistant, set `NIVA_AI_LLM_PROVIDER=mock` in `infrastructure/.env` and run `docker compose -f infrastructure/docker-compose.yml --profile app up -d ai-receptionist` (seconds). Staff typing for a caller see "not available, try again". |
| The SMS code doesn't arrive | Switch to the log sender (unset `NIVA_SMS_SENDER`, `docker compose -f infrastructure/docker-compose.yml --profile app up -d backend`) and read the code with the **Login codes** command. |
| WhatsApp or Telegram doesn't answer | Use the simulator in **Developer tools**: the same engine, no network. |
| A voice call doesn't connect | Show typed chat; the same assistant answers. A call needs the browser's microphone permission and port 7880 free. |
| A service is unhealthy | `docker compose -f infrastructure/docker-compose.yml --profile app ps`, then `docker compose -f infrastructure/docker-compose.yml --profile app logs <service>`. `up -d --wait` again restarts what stopped. |
| Everything fails | Show the green CI run of the latest pull request: the smoke test there walks the same flows. |

## A fresh rehearsal, next to your own stack

A second stack under another project name has its own containers and volumes, so removing it can't touch the
database of the stack you demo with. It needs other ports: put them in a separate env file, here
`rehearsal.env` in the repository folder (git ignores `*.env` files; delete it afterwards):

```text
NIVA_DEMO_PASSWORD=<another password, only for the rehearsal>
MYSQL_HOST_PORT=3317
REDIS_HOST_PORT=6389
BACKEND_HOST_PORT=8090
LIVEKIT_HOST_PORT=7890
LIVEKIT_TCP_PORT=7891
LIVEKIT_UDP_PORT=7892
FRONTEND_HOST_PORT=3010
NIVA_VOICE_ENABLED=true
```

PowerShell:

```powershell
$compose = "docker compose -p niva-rehearsal --env-file rehearsal.env -f infrastructure/docker-compose.yml --profile app"
Invoke-Expression "$compose up -d --build --wait"
$env:API_URL = "http://localhost:8090"; $env:WEB_URL = "http://localhost:3010"
$env:BACKEND_LOG_COMMAND = "$compose logs backend"; $env:VOICE_LOG_COMMAND = "$compose logs voice-agent"
$env:PS_COMMAND = "$compose ps --all --format json"
$env:NIVA_DEMO_PASSWORD = (Select-String -Path rehearsal.env -Pattern '^NIVA_DEMO_PASSWORD=(.+)$').Matches[0].Groups[1].Value
python infrastructure\smoke_test.py
Invoke-Expression "$compose down -v"   # removes only niva-rehearsal and its volumes
Remove-Item Env:API_URL, Env:WEB_URL, Env:BACKEND_LOG_COMMAND, Env:VOICE_LOG_COMMAND, Env:PS_COMMAND, Env:NIVA_DEMO_PASSWORD
```

bash:

```bash
compose="docker compose -p niva-rehearsal --env-file rehearsal.env -f infrastructure/docker-compose.yml --profile app"
$compose up -d --build --wait
API_URL=http://localhost:8090 WEB_URL=http://localhost:3010 \
  BACKEND_LOG_COMMAND="$compose logs backend" VOICE_LOG_COMMAND="$compose logs voice-agent" \
  PS_COMMAND="$compose ps --all --format json" \
  NIVA_DEMO_PASSWORD="$(sed -n 's/^NIVA_DEMO_PASSWORD=//p' rehearsal.env | tr -d '\r')" python3 infrastructure/smoke_test.py
$compose down -v   # removes only niva-rehearsal and its volumes
```

The rehearsal stack is at <http://localhost:3010>. To keep using your own data, never add `-v` to a command
without `-p niva-rehearsal`.
