# 0030. Patients talk with the assistant on a voice call from the browser, through self-hosted LiveKit

**Status:** Accepted · **Date:** 2026-12-24

## Context

Many patients would rather speak than type, in English, Hindi or Kannada. The patient chat already lets the browser turn
speech into text ([decisions log, Patient pages 5](../decisions-log.md#patient-pages-5-voice-2026-12-22)), but that
depends on the browser maker's service, does not work in every browser or language, and is not a conversation: the
patient presses a button, checks the text and sends it.

A call needs a media server, speech to text and text to speech in all three languages, and has to behave like a phone
line: the patient can interrupt, is never left in silence while the assistant works, and a call can't hang on forever.
Health data is involved, so where audio goes matters.

## Decision

- **Browser calls only.** A patient who verified their number and agreed to the assistant can start a call from the chat
  (`POST /api/v1/patient-chat/calls`). No phone number and no telephony account: the keypad of a phone line becomes
  on-screen buttons (yes and no when the assistant asks, repeat, talk to a person) and the message field, which goes to the
  call while it lasts.
- **Self-hosted LiveKit** carries the audio (WebRTC), next to Niva, so audio doesn't pass through another company's cloud.
  The backend signs LiveKit tokens itself (HS256 with the API secret): one room per conversation (`call-{sessionId}`), the
  microphone and data only, five minutes to join for the patient.
- **A separate voice agent** (`ai-services/voice-agent`, Python) joins the room when the backend asks with a service token
  (`aud niva-voice`, `scope voice-call`). It finds speech by loudness, turns it into text, and sends the text through the
  **patient chat API** with a token of its own for that conversation, so consent, the verified number, the tool guards,
  rate limits, urgency checks and the transcript work exactly as in the chat. It speaks the answer and sends both texts to
  the screen as captions.
- **Speech providers behind one interface.** Sarvam AI (India; `saaras` for speech to text, `bulbul` for text to speech,
  `en-IN`, `hi-IN`, `kn-IN`) is the first real one. The default is a mock that needs no key: it hears nothing, so the patient
  types or taps, and the voice is a tone as long as the answer; the screen says that speech is simulated. Production
  refuses the mock.
- **Phone-line behaviour.** Speaking interrupts the voice (barge-in). After 1.5 s without an answer a holding line plays
  ("one moment, please"), then another every 8 s. 20 s of silence gets "are you still there?", another 20 s ends the call.
  A call lasts at most 15 minutes, with a warning a minute before. Speech, backend and connection waits all have limits;
  a failed provider gets an apology and the call goes on.
- **Transcript only.** Audio stays in memory until it is transcribed and is never stored or logged; only the text, as chat
  messages, with the chat's retention and erasure.
- **Off unless set up.** Without `NIVA_LIVEKIT_URL` the backend offers no calls. The page shows the call button only with
  `NIVA_VOICE_ENABLED` (which also allows the microphone) and when the backend offers calls; the page may connect to the
  LiveKit address only then.

## Consequences

- Production needs LiveKit reachable by browsers over `wss://` with UDP (or TCP 7881, or TURN) open; see
  [deployment](../deployment.md#voice-calls). The secret must have 32 characters or more.
- Sarvam receives the patients' speech and the answers' text. That needs the hospital's agreement with Sarvam, like the
  LLM provider ([ADR-0013](0013-ai-receptionist-conversation-design.md)).
- Speech detection by loudness is simple; a noisy room needs louder speech, and very quiet speakers may be missed. The
  message field is always there.
- A call is part of a conversation: when staff take over, or the conversation ends, the call ends too.
- Calls are limited per conversation (6 an hour) and per agent (20 at once by default; more get "all lines are busy").
- No phone line: patients without a smartphone still call the hospital's own number.
