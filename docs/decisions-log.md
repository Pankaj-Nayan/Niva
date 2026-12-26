# Decisions log

Smaller defaults chosen while building, newest step last. Decisions with architectural weight are
[ADRs](adr/README.md). Any entry here can be changed without a redesign.

## Step 1: onboarding and staff accounts (2026-12-22)

| Topic | Decision | Why |
|---|---|---|
| Public `/auth/register` | Not reintroduced, not even behind a property | [ADR-0008](adr/0008-account-provisioning-no-self-registration.md) had already removed it. An off switch for a missing endpoint would only add an anonymous path that fits no tenant. |
| Slug | The API field `slug` is stored in the existing `hospitals.code` column | Same concept; merged migrations are never edited. |
| Hospital time zone | Optional on creation, default `Asia/Kolkata` | Appointment times need one, and the first supported languages are English, Hindi and Kannada. |
| Creating the first admin invite | `hospital` publishes `HospitalOnboarded`; `identity` handles it synchronously in the same transaction | Keeps `hospital` free of a dependency on `identity`. A taken admin email rolls the hospital back. |
| Invite token | Generated when the message is delivered, never when the invite is created. Only its SHA-256 hash is stored | The raw token never rests in the database or an outbox. The API doesn't return it either, so an admin can't accept on someone's behalf. |
| Duplicate invites | One open invite per hospital and email; use resend or revoke | Avoids several valid links for one person. |
| Emails are unique platform-wide | An invite for an address that already has an account returns 409 | Follows the existing unique key. It does reveal to an admin that the address is in use. |
| Who invites whom | Platform admin: `HOSPITAL_ADMIN`. Hospital admin: `DOCTOR`, `RECEPTIONIST`. Nobody: `PLATFORM_ADMIN` | As specified. Hospital admins also can't deactivate each other. |
| Suspended hospital at login | 403 naming the suspension, but only after a correct password. Refresh returns 401 and ends the session | Useful message without disclosing anything to strangers. |
| Access tokens after deactivation or suspension | Stay valid until they expire (at most 15 minutes) | Accepted in [ADR-0003](adr/0003-self-issued-jwt-authentication.md). Changed later by [ADR-0015](adr/0015-immediate-access-revocation.md). |
| Bootstrap admin | Created only while no `PLATFORM_ADMIN` exists at all | As specified. Before, it checked only the configured email. |

## Step 2: notifications (2026-12-22)

| Topic | Decision | Why |
|---|---|---|
| Outbox | Own table and dispatcher instead of the Modulith event registry | [ADR-0011](adr/0011-transactional-notification-outbox.md) |
| Invite link | `/accept-invite#token=...` | A URL fragment is never sent to servers, so tokens stay out of access logs and `Referer` headers. |
| Message language | English only | Localised templates need a language preference per recipient, which isn't specified. Changed later, see "Closing the gaps, 3". |
| Mail health | Excluded from `/actuator/health` | A mail outage delays messages. It shouldn't take instances out of rotation. |

## Step 3: departments and doctors (2026-12-22)

| Topic | Decision | Why |
|---|---|---|
| Deleting | Allowed only while nothing refers to the row, otherwise 409 and "deactivate instead" | Keeps history intact. |
| Working hours | Stored as minutes after midnight in the hospital's time zone | Not affected by JDBC time zone conversion. |
| Time off versus existing appointments | Changing hours never touches booked appointments | Staff should decide whom to move. |
| Slot grid | Fixed from the start of each working period; time off drops touched slots | Slot times stay predictable. |
| `department_id` on an invite | Doctors only. On acceptance a profile is created in that department, 30-minute slots, department name as specialization | Gives the field a purpose and saves the admin a step. Without hours the doctor can't be booked. |
| Platform admins | No access to tenant endpoints | They run without a tenant filter and would see every hospital's rows. |
| Doctors' own schedule | Read-only for doctors; hospital admins edit | As specified ("HOSPITAL_ADMIN manages"). |

## Step 4: patients (2026-12-22)

| Topic | Decision | Why |
|---|---|---|
| Phone format | Normalised to E.164. Numbers without a country code get `NIVA_DEFAULT_COUNTRY_CODE` (`+91`) | Otherwise one number could be registered twice in different notations. |
| E-mail | Optional extra field | Confirmations need an address: e-mail is the only channel with a provider today. |
| Medical record number | Dropped from the planned schema | Booking doesn't need it (data minimisation). |
| Search | `POST /patients/search` with a JSON body | Names and phone numbers in a query string would end up in access logs. |
| Marking personal data | `@PersonalData` on fields. A test builds every marked record and checks that `toString` hides the values | Makes the "never log" rule checkable. |
| Database errors | Only the exception type is logged | MySQL's duplicate-key message quotes the value, for example a phone number. |
| Doctors | No access to patient records; they see name and phone on their own appointments | Least privilege until clinical features are specified. |
| One phone, several people | Not supported: phone is unique per hospital, as specified | Families sharing a phone are a known gap. |

## Step 5: appointments (2026-12-22)

| Topic | Decision | Why |
|---|---|---|
| Double booking | Pessimistic lock on the doctor, overlap check, and a unique key on a generated column | The lock covers overlaps, which a unique key can't express once slot lengths change. The key still holds if code is wrong. |
| Isolation | `READ_COMMITTED` for booking and rescheduling | With MySQL's default, a transaction that waited for the lock could check an old snapshot. |
| Booking outside working hours | Not possible, also for staff; add extra hours first | One rule for people and AI. |
| Rescheduling | Same doctor only. For another doctor, cancel and book again | Keeps the history of each doctor clear. |
| Idempotency key | Optional, per hospital. Same key with a different booking returns 409 | Standard semantics. The AI receptionist always sends one. |
| Closing | `COMPLETED` and `NO_SHOW` only after the start time; no undo | Simplest state machine. |
| Reminders | 24 hours before. Appointments booked later than that get none | The confirmation has only just been sent. |
| Patient channel | E-mail if known, otherwise an SMS row, which is `SKIPPED` until an SMS provider exists | Makes undelivered messages visible in the log. |

## Step 6: service authentication and AI tools (2026-12-22)

| Topic | Decision | Why |
|---|---|---|
| Who signs service tokens | The backend, one token per conversation turn | [ADR-0012](adr/0012-backend-issued-service-tokens.md) |
| Path | `/api/v1/ai-tools/**` as specified, instead of the planned `/internal/v1/receptionist` | The specification is newer than the design. |
| Changing appointments | The tool also needs the phone number | Stops a manipulated model from cancelling by id. |
| Audit entries | Phone masked to the last four digits, names dropped; written outside the tool's transaction | Useful for tracing without copying personal data. Rejected calls are recorded too. |
| Limits | 120 calls per hospital and minute, at most 40 slots per answer | Bounds cost and model context. |
| Rate limiter without Redis | Fails open with a warning, like the login throttle | Availability over strictness. |

## Step 7: AI receptionist (2026-12-22)

| Topic | Decision | Why |
|---|---|---|
| Conversation design | See [ADR-0013](adr/0013-ai-receptionist-conversation-design.md) | |
| Who may chat | RECEPTIONIST and HOSPITAL_ADMIN | A public widget needs abuse protection and identity checks that aren't specified. |
| Default provider | `mock` in dev, none in prod | The demo runs without a key; prod can't start by accident with canned answers. |
| Claude settings | Effort `low`, server-side refusal fallback on | Short dialogue turns need speed. A false-positive refusal shouldn't end a conversation. |
| Intent | Word lists plus the tool the model chose | No extra model call. It is informational only. |
| Idle conversations | End after 30 minutes | Shorter than the AI service's one hour, so its memory never vanishes mid-conversation. |
| Chat limit | 20 messages per user and minute | Bounds LLM cost. |
| `ai_audit_log` retention | Kept | It holds no names, only the last four digits of phone numbers. |

## Step 8: frontend (2026-12-22)

| Topic | Decision | Why |
|---|---|---|
| Session | See [ADR-0014](adr/0014-frontend-session.md) | |
| API client | `openapi-fetch` with types generated from the committed `docs/api/openapi.json` | No generated runtime code. A backend test fails if the file is out of date, CI fails if the types are. |
| Hospital name and time zone | New `GET /api/v1/hospital` for all staff | Times must be shown in the hospital's zone, and only platform admins could read it. |
| Response fields in the specification | All marked as required | springdoc marks none, which would make every field optional in TypeScript. |
| Role checks in the browser | Client-side, for display only | The backend enforces them; the server that renders pages has no session. |
| Languages | Interface in English; conversations in English, Hindi and Kannada | Only the receptionist was specified as multilingual. |
| Browser tests | Simulated backend with the real refresh token rules | Fast and independent. The real services are exercised together by the smoke test of step 9. |

## Step 9: deployment and hardening (2026-12-22)

| Topic | Decision | Why |
|---|---|---|
| Compose | One file. Without a profile it starts MySQL and Redis, with `--profile app` everything | The existing development command keeps working. |
| Ports | Bound to 127.0.0.1, the AI service not published at all | The compose file uses known development passwords. |
| Production safety | Required variables have no default, and `ProductionGuard` checks the effective settings | Environment variables can override any property, so a safe file isn't enough. |
| Backend image | Runs `prod` by default | Forgetting the profile must not start development mode. |
| Demo data | Module `demo` with its own Spring profile, written with SQL | A script over the API would need the invitation tokens. A Flyway migration could reach production. |
| Demo password | From `NIVA_DEMO_PASSWORD`, otherwise random and logged | No password in the repository. |
| Request log | One line per API request, without query string | Together with the correlation id enough to follow a request. |
| Verification | A smoke test drives all real services in CI | The unit and browser tests replace the neighbouring service. |
| Hosting | Not chosen | Nothing in the brief depends on it; the images run anywhere. |

## Step 10: documentation (2026-12-22)

| Topic | Decision | Why |
|---|---|---|
| Generated files | Committed, and the build fails if they are outdated | They can be read on GitHub and can't drift. |
| Postman collection | Generated by a small script of our own | The usual converter makes new ids on every run and doesn't handle the login. |

## Closing the gaps, 1: password reset (2026-12-22)

| Topic | Decision | Why |
|---|---|---|
| Account enumeration | 202 for every address, lookup in the background, limits count unknown addresses too | The answer, its duration and the 429 are the same with and without an account. |
| Token | Created when the message is delivered, like invites | The raw token is never in the database or the outbox. |
| Storage | `identity_password_resets` has no `hospital_id`; it belongs to an account, like refresh tokens | It is looked up before a tenant is known, and platform administrators have none. |
| Platform administrators | Mail is sent directly, without the outbox and its retries | The outbox belongs to hospitals. They can ask again. |
| After a reset | All sessions and all other links of the account end; the login throttle is cleared | Whoever knew the old password is out, and the owner gets in at once. |
| Deactivated accounts, suspended hospitals | No mail, same answer | They could not log in anyway. |
| If Redis is down | Requests are let through, like the login throttle | Consistent with the existing limits. |

## Closing the gaps, 2: immediate revocation (2026-12-22)

| Topic | Decision | Why |
|---|---|---|
| Mechanism | See [ADR-0015](adr/0015-immediate-access-revocation.md): token version checked in MySQL on every request | |
| Status code | 401, not 403 | Clients already handle an expired token this way and end at the login page. |
| Password reset | Also raises the version | A stolen session ends together with the old password. |

## Closing the gaps, 3: languages (2026-12-22)

| Topic | Decision | Why |
|---|---|---|
| Whose language | Patient's own, otherwise the hospital's; staff get the hospital's; platform administrators English | One optional field covers patients who differ, without asking everybody. |
| Existing hospitals | Take over the language chosen for the AI receptionist, otherwise English | The best guess available. |
| When it is fixed | When the message is queued | Date and texts of one message then always match. |
| New patients from a chat | Keep the language of the conversation | It is the language they understand. Existing records are not changed. |
| Romanised Hindi and Kannada | Added to the keyword lists ("raddu maadi", "seene mein dard") | Many people type that way. |
| Mock provider | Speaks all three languages | The demo works in each without an API key. |
| Staff interface | Stays in English | Only messages and the receptionist were asked for. |
| Quality of the texts | Written without a native speaker | They need a review before real use. |

## Closing the gaps, 4: patients on the website (2026-12-22)

Main decision: [ADR-0016](adr/0016-patient-chat-with-verified-phone.md).

| Topic | Decision | Why |
|---|---|---|
| Default | The chat is off until a hospital admin switches it on | Opening a public channel is the hospital's choice. |
| Tenant before verification | Public hospital code in the address | A visitor has no token yet. It selects only name, language and whether the chat is open. |
| Existing patients | A new booking uses the record with the verified number, whatever name is typed | One number belongs to one patient per hospital. Relatives remain a known gap. |
| Handoff | Stays open for staff, with the verified number; the patient can't close it | Somebody has to call back. |
| Staff in a patient's conversation | Can read, can't write | They would otherwise speak as the patient. |
| Which websites may show the chat | Every HTTPS site | The page holds no login. A list per hospital can follow. |
| Errors in the widget | Own texts in three languages, by kind of error | The backend's messages are in English. |
| Reading the code in the smoke test | From the log of the development sender | No provider is needed. |

## Production readiness, 1: changing the password (2026-12-22)

| Topic | Decision | Why |
|---|---|---|
| Other sessions | All end; the caller gets new tokens | Somebody may change the password because it leaked. |
| Wrong current password | 400, and counts as a failed login | 401 means "log in again" to clients. The shared limit stops guessing with a stolen session. |

## Production readiness, 3: security hardening (2026-12-22)

Second login step: [ADR-0017](adr/0017-second-login-step-for-administrators.md).

Review of the account lockout (5 failures per address, 20 per client, 15 minutes):

| Finding | Change |
|---|---|
| Attempts were counted after the password check, so parallel requests could exceed the limit | Counted before the check, and taken back after a successful login |
| A crash between two Redis commands could leave a counter without expiry, a permanent lockout | One atomic script, for all rate limits |
| The second step could have been used to reset the count | A login counts as failed until it is complete |
| Somebody can lock out others by failing on purpose | Kept: the lock is short, and resetting the password by e-mail ends it. Attempts on a locked address don't count against a shared client address |
| Without Redis there is no lockout | Kept: a cache outage must not stop a hospital. Logged as a warning |
| Behind a proxy all users could share one address | `NIVA_FORWARD_HEADERS_STRATEGY`, see `deployment.md` |

| Topic | Decision | Why |
|---|---|---|
| Development and demo | No second step unless `NIVA_MFA_REQUIRED_ROLES` is set; a key from the source code encrypts | Logging in to a demo should stay simple. `prod` refuses both. |
| Policy for scripts in the frontend | A nonce per response instead of `unsafe-inline`; pages are rendered per request | Injected markup can't run scripts. The pages have no static content worth caching. |
| Inline styles | Still allowed | React needs them. They can't run code. |
| Vulnerability scans | Fail on HIGH and CRITICAL with a fix available, on every push and weekly | Findings without a fix can't be acted on. |
| Package tools | Removed from the runtime images | npm and pip had the only findings, and nothing uses them there. |

## Patient pages, 3: approved answers (2026-12-22)

How answers are kept to the documents: [ADR-0018](adr/0018-answers-only-from-approved-documents.md).

| Topic | Decision | Why |
|---|---|---|
| Uploading | A `.txt` or `.md` file fills in the form; the admin checks and saves it | What patients are told should have been read by a person. PDF text extraction is unreliable for Indic scripts. |
| Who can read and change | Admins change, the front desk reads | Approval is the admin's job. Staff on the phone need the same answers. |
| Language of documents | Any; the model translates, and the quote stays as written | One text per fact can't contradict its translations. |
| Repeated question | One task per question and conversation, at most 5 open | Staff should not be flooded. After that, they take over the conversation. |
| Source in the transcript | Title and quote are copied | The document may change later; the record shows what the patient was told. |

## Patient pages, 4: My Care and queue tokens (2026-12-22)

| Topic | Decision | Why |
|---|---|---|
| Access to My Care | The token of the phone verification, until the conversation ends or 60 minutes pass | One proof, one place to revoke it. No patient accounts or passwords. |
| Relatives sharing a number | They share one patient record, as in the chat | The number is the only proof there is. Staff can register relatives with their own numbers. |
| Limit | 5 upcoming appointments per number when booked by the patient, by chat or in My Care; 20 changes per number and hour | One person can't take all free times. Staff have no limit. |
| Token numbers | Given out per doctor and day in the order of the appointments, when the queue is first looked at; later bookings get the next one | No nightly job that can fail. A number never changes during the day. |
| Who is next | The earliest appointment that is waiting, not the lowest number | Someone who booked late for a gap at noon should not wait until the evening. "Ahead" counts the same way. |
| Status of a token | Derived from the call and the appointment, not stored | Token and appointment can't contradict each other. Completing one completes the other, even before the start time if the patient was called. |
| Arrival | Not recorded | Not asked for. Staff call again, or mark that the patient did not come. |

## Patient pages, 5: voice (2026-12-22)

| Topic | Decision | Why |
|---|---|---|
| Technology | The browser's own speech functions, off unless `NIVA_VOICE_ENABLED=true` | No audio reaches Niva, so none can be stored or leak. Some browsers send it to their maker: the hospital decides, and patients read it next to the button. |
| What is heard | Goes into the message field, not to the assistant | Names and dates are misheard. The patient checks before sending. |
| Reading aloud | Off until the patient turns it on; only with voices installed on the device | A waiting room should not hear the appointments. For other voices the browser sends the text away, and that text is personal. |
| Missing support | The buttons are not shown; typing always works | Firefox can't recognize speech, and many computers have no Kannada voice. |
| Reading the switch | When the server starts, not when it is built | One image and one test build for both. |

## Access trail (2026-12-22)

| Topic | Decision | Why |
|---|---|---|
| What counts as a view | Every patient, appointment or conversation in a response to staff, also in lists | "Who has seen this patient" must include people who only searched for the name. |
| Repeated views | One entry per person, record and hour | The day board refreshes every minute. Each refresh would add a row per appointment. |
| If recording fails | The request fails | An unrecorded view can't be found out later. The table is in the same database, so this is not a new way to fail. |
| Content | Ids, never what was changed, searched or read | The log must not become a second copy of patient data. |
| Patients viewing their own data | Not recorded; their changes are | It is their data. Changes explain why an appointment moved. |
| What the AI reads | Stays in `ai_audit_log` | It is there already, per tool call. Its changes are in both. |
| Retention | 365 days, `NIVA_AUDIT_RETENTION` | Long enough to look into complaints. Check it against the rules that apply to the hospital. |
| Protection against administrators of the database | None | Would need a separate, write-only store. |

## Patient data: copies and deletion (2026-12-22)

| Topic | Decision | Why |
|---|---|---|
| Who does it | Hospital admins, for a patient who asks | Somebody has to check who is asking. A phone number alone isn't enough for all data. |
| Deleting | Anonymizes: the row stays without personal data | Appointments count in the hospital's history, and doctors' past schedules stay right. |
| Upcoming appointments | Must be cancelled first | The patient would come, and nobody could tell who they are. |
| Other modules' data | They implement `PatientDataSource` | The patient module can't know them. New kinds of data are added in the module that stores them. |
| Conversations that staff ran | Not included | They aren't linked to a patient. They disappear with the retention period. |
| Conversations with a former phone number | Not included | Only the current number is known. They disappear with the retention period, too. |
| Backups | Still contain the data until they expire | After restoring one, deletions since then must be repeated: see `ANONYMIZED` in the access log of the newer database. |

## Patient services at `/care` (2026-12-22)

| Topic | Decision | Why |
|---|---|---|
| Addresses | `/care/<code>/<service>`; `/patient/<code>` redirects | The back button of a phone works, and a hospital can link to one service. Former links keep working. |
| Where the state lives | In the layout above the services | The token and the conversation stay in memory only, as before, and survive moving between services. |
| Messages | Kind, channel, time and outcome per appointment, with the appointment's current time | The texts are deleted once sent. Showing them again would need a new copy of patient data. |
| Messages that failed | Shown as such | A patient who waits for a message should know that none will come. |
| Blood Finder | A link to e-RaktKosh until Niva has verified data (since 2026-12-24: verified data, see ADR-0027) | A search without data would mislead people in need. |
| Chat on hospitals' websites | Unchanged | It is small, and framed by other sites. |

## Consent to the AI receptionist (2026-12-22)

| Topic | Decision | Why |
|---|---|---|
| When | Before the first message of every conversation | The caller may be somebody else each time. The backend enforces it, not only the page. |
| Declining | Patients manage appointments themselves on the same page | Consent isn't free if there is no other way. |
| Conversations that staff run | Staff ask the caller and confirm it when they start one | The caller can't click anything. The record names who asked. |
| What is stored | Time, version of the text, conversation, and staff who asked | The conversation has the phone number, for as long as it is kept. A second copy would outlive it. |
| Changing the text | A new version in `Consent` and `patient-chat-texts.ts` | Shows what somebody agreed to. An open page with the old text is rejected. |
| Wording | Needs a legal review, and native speakers for Hindi and Kannada | It must fit the hospital, the AI provider and the law that applies. |

## Mobile login for patients (2026-12-23)

| Topic | Decision | Why |
|---|---|---|
| Staying signed in | Opt-in, a rotating device cookie per hospital, 30 days after the last visit | A code for every visit costs money and patience. Opt-in, because many phones are shared. See [0020](adr/0020-patients-stay-signed-in-on-their-phones.md). |
| Signing out | Checked on every request | A lost phone must lose access at once, not after an hour. |
| The conversation after a reload | Goes on, if it is open and not idle | Phones drop pages in the background. |
| Country code | In front of the field, `+91` unless the hospital allows more | Patients type the number as they know it. |
| SMS format | Ends with `@host #code` | Phones offer the code on Niva's page only, which also helps against phishing pages. |
| Resend | After 60 s; a failed send doesn't count | Impatience shouldn't use up the other limits. |
| Cost | 500 codes per hospital and day | One hospital under attack can't run up an unlimited bill. |
| Passkeys | Not yet | The flag and the flow need a review of their own. |

## Text messages through Twilio (2026-12-22)

| Topic | Decision | Why |
|---|---|---|
| Provider | Twilio, behind `SmsSender` | Works in India and elsewhere without registration to start with. An Indian provider can be added as another implementation. |
| Library | None, one HTTP call | One endpoint doesn't justify the SDK and its dependencies. |
| Validity | 5 minutes for codes, 10 hours (Twilio's maximum) for other messages | A code that arrives after it expired only confuses. |
| Refused numbers | Not tried again; patients are told | Not a mobile number, or opted out: the next attempt fails, too. |
| Other errors | Tried again by the outbox, not by the sender | After a timeout the message may have been sent. The outbox may send one twice, which is better than none. |
| Unknown provider names | Stop the start in `prod` | A typing error would silently close the patient chat. |

## AI receptionist guards (ADR-0021)

| Question | Choice | Why |
|---|---|---|
| Where guards run | In the tool box, before the backend is called | The model gets the reason in the same turn and can correct itself. |
| Guarding names | No | Transliteration between scripts; the backend matches by phone. |
| Checking replies | Word lists per language | Deterministic and testable; a second model would be slower, cost more, and also make mistakes. |
| After a withheld reply | One note to the model, then a fixed text | Usually corrected once; never loops. |
| Claims after `find_appointments` | Allowed | "You have Tuesday booked" is then a report, not a claim. |
| Retrying cancel and move | Yes, like other calls | Both give the same answer again (backend), so a lost answer no longer reads as a failure. |

## Conversations on WhatsApp and Telegram (ADR-0029, 2026-12-24)

| Question | Choice | Why |
|---|---|---|
| Webhooks answer | At once, after storing the message; a worker answers it | Twilio and Telegram retry slow webhooks, and an answer can take a minute. |
| Signature for Twilio | Auth Token, HMAC-SHA1 | Twilio signs only with it; API keys can't. |
| Secret for Telegram | Random per bot, set with `setWebhook`, encrypted | Telegram sends it back in a header; the bot token stays out of the address. |
| Consent | A notice and YES in the chat, before the first message reaches the AI | The same rule as on the website; the first message itself is not kept. |
| Telegram number | Only a contact that is the sender's own | Telegram marks it; a typed number is not proof. |
| Undelivered WhatsApp | Delivery report, then SMS once | `SENT` only means accepted; patients must get the message. |
| Lost replies | Not sent again | Answering the question again would make the assistant repeat itself. |
| Staff takeover | Patient is told staff will call | Writing into WhatsApp or Telegram from Niva is a feature of its own. |
| Webhooks in OpenAPI | Hidden | Only Twilio and Telegram call them, with signatures no client can make. |

## Voice calls (ADR-0030, 2026-12-24)

| Question | Choice | Why |
|---|---|---|
| Where patients call from | The browser or installed app, no phone number | No telephony account; the chat already has a verified number and consent. |
| Media server | Self-hosted LiveKit | Audio stays on the hospital's infrastructure. |
| Speech provider | Sarvam AI first, a mock by default | Built for Indian languages including Kannada, hosted in India; the mock needs no key. |
| What the agent speaks with | The patient chat API, with a token for that conversation | Every rule of the chat applies; nothing new to guard. |
| What is kept | Text only | Recordings would be more personal data with no use for the hospital. |
| Keypad | On-screen buttons and the message field | There is no phone keypad in a browser call. |
| Finding speech | By loudness above the room's noise | Simple, no model to ship; the message field is the fallback. |
| Call button | Only with `NIVA_VOICE_ENABLED` and LiveKit set up | The microphone and the LiveKit address are allowed only then. |


## Staff workspace (ADR-0031, 2026-12-24)

| Question | Choice | Why |
|---|---|---|
| Who sees contact details masked | All staff; reveal per patient, caller or callback | The last digits are enough to tell patients apart; a full number is needed only to call or check. |
| Where masking happens | On the server | The browser never holds a value it didn't ask for, so the reveal log means something. |
| What a reveal asks | A reason from a short list | Quick at a busy desk; the access log can be filtered by it. |
| What stays full | Create, change and export responses | Staff just typed the values, or the patient asked for their data. |
| Live view | All ongoing AI conversations, live transcript, take over | The front desk can step in before a conversation goes wrong. |
| Live events | Name the conversation only | Same rule as urgent alerts: details are loaded with logged access. |
| Response times | Median and nine in ten, per day, week or month | Means hide the long waits; counts only, no patient data. |
| Developer tools | Admins only: services, AI tool calls, simulator, API | One place to see what is real; keys are named, never shown. |

## When the assistant fails (2026-12-24)

| Question | Choice | Why |
|---|---|---|
| What a patient gets when the model or the AI service fails | The conversation goes to staff (status HANDOFF, reason "The assistant was not available"), with a fixed text in the patient's language: staff will call, and 112 in an emergency | A wrong key, a used-up quota or a provider outage must not leave a patient with "try again". Staff see it like any other handoff: in the conversation list and the live view. |
| Which conversations | A patient's own, with a number they proved: website, WhatsApp, Telegram after sharing the number, calls | Staff can call them back. A Telegram chat without a shared number keeps the retries and "try again later": nobody could call back. |
| Staff typing for a caller | Unchanged: an error, try again | A member of staff is already there. |
| After the first failure, or after several | The first | The AI service already retries the model once; a handoff costs a call, a lost patient costs more. |
| Urgency | Not assessed: the rules run in the AI service | The text names 112 for an emergency; the message is in the transcript for staff. |

## Blood Finder in a patient's export and erasure (2026-12-24)

| Question | Choice | Why |
|---|---|---|
| How a donor is matched to a patient | By the patient's own number in the same hospital | Donors are kept by number, not by patient record. Family members have no number of their own, so nothing is found for them. |
| What the export has | The donor registration, when the number was given out, and when the patient got a donor's number | It is all about them. Who got their number, and which donors they reached, are other people's data and are left out. |
| What erasure deletes | The donor and the record of each time their number was given out | Nothing about them as a donor stays. |
| Records of numbers the patient got | Kept, with the patient's number hash replaced by a marker | The donor's daily limit still counts them; they no longer lead to the patient. |
| Donors who are not patients | Not covered: they can withdraw | Erasure starts from a patient record. Deleting such a donor on request stays a follow-up. |

## Donor numbers for staff (2026-12-24)

| Question | Choice | Why |
|---|---|---|
| What staff see in the donor list | Numbers masked, the last four digits | The same rule as for patients (ADR-0031): a full number only to call. |
| How staff get a number | Show it with a reason from the same list | One habit for every masked number; the access log can be filtered by the reason. |
| What is logged | Viewing the list (each donor shown, once an hour per person) and every reveal, as record type DONOR | Donors are personal data like patients; donors who aren't patients have no patient record to log against. |
| What stays full | The response right after registering a donor | The receptionist just typed the number. |

## Signing in as a demo patient (2026-12-26)

| Question | Choice | Why |
|---|---|---|
| Where it works | Only with the `demo` profile, only at the demo hospital, only as four listed patients | Without the profile the list of patients isn't part of the application, so there is nobody to sign in as: 404. `prod` can't be combined with `demo`. |
| What the request names | A short id from the list, never a phone number | No other patient can be reached this way, not even another one of the demo hospital. |
| What the visitor gets | The same session as after a code, kept in the device cookie | Every rule of the patient pages applies unchanged; a reload keeps the patient. |
| Who was signed in before | Signed out at once | One phone, one patient; nothing of the last one stays on the page or in its memory. |
| Access log | An entry per sign-in, `DEMO_SIGN_IN`, in the same transaction | No sign-in without a trace. The actor is the conversation, like for any patient. |
| How it is marked | A *Demo* badge, and a line that the patients are made up | Nobody should take it for how patients really sign in. |
| Language of the page | Stays as chosen; the panel shows the one the hospital writes to the patient in | Changing the page under the visitor would be a surprise. |

## The staff menu and the reference look (2026-12-26)

| Question | Choice | Why |
|---|---|---|
| How the menu gets its counts | A new endpoint, `GET /api/v1/receptionist/workload`, with numbers only | Reading the lists writes "viewed" into the access log. Asked every 30 seconds on every page, they would fill it with conversations nobody opened. |
| Which pages the menu shows | It only arranges the pages of `roles.ts`; a page a role may not open is left out | One list decides, and the backend checks every request on its own. |
| How the page knows it is a demo | `demo` in `GET /api/v1/hospital`, true only with the demo profile | Staff must not take invented patients for real ones. |
| Whether the AI model is real | Hospital admins only, from the developer tools data | It is the same data under the same role check; keys are never in it. |
| "Book a visit" and "Appointments" | One page, `/appointments`; the first adds `?book` and says how to book | No second booking page to keep in step. |
| Fonts | Onest, Bricolage Grotesque, Noto Sans Kannada and Devanagari instead of Anek | Closest to the reference; all under the SIL Open Font License, served by Niva. |

## Niva from the waist up (2026-12-26)

| Question | Choice | Why |
|---|---|---|
| Where the picture ends | Just below the hips, measured from the model's own bones | Her top reaches lower than that, so no legs show in any arch. The still and the model share the frame. |
| How the top became blue | A tint of the material while drawing | The model file stays as pixiv made it, apart from the compressed textures. |
| The headset | Basic shapes in code, on the head bone, outside the hair | No other model or licence needed, and it doesn't cut into the hair. |
| What she looks at | The pointer or the last tap, for a few seconds, then the visitor | Always following would be tiring. With reduced motion there is only the still, also when it is switched on while she is there. |
| A slow device | Fewer pixels first, from 2 down to 1 per point | Smooth movement matters more than the last bit of sharpness. |

## A calmer look and one way to react (2026-12-26)

| Question | Choice | Why |
|---|---|---|
| The doors on the start page | Removed, with their opening animation. The Niva sign keeps its arch | They stood between the visitor and the page. The arch in the sign is the logo. |
| Fonts | Still Bricolage Grotesque and Onest; section headings are now in Bricolage too | The reference site's own font files carry these two names. Both are under the SIL Open Font License. |
| The headline's gradient | Navy to a sky blue of 3.3:1 on the wall, not lighter | WCAG AA for large bold text along the whole word. A test measures it. |
| Niva at rest | Arms along her sides, elbows slightly bent, palms inward, fingers curled | Arms held away from the body looked stiff. |
| The phone on Talk to Niva | It grows with its content and the page scrolls; only a long chat scrolls on its own | The consent was cut off in a scroll box inside the phone. |
| Niva in the call card | Large above the call button; beside it, smaller, once there are messages | First she welcomes, then the conversation needs the room. |
| What reacts to the pointer | One `lift` for cards, colour changes for buttons, menus and table rows, 180 ms | One place to change it. With reduced motion nothing moves, and no information appears only on hover. |
