# 0029. Patients talk to the assistant on WhatsApp and Telegram, after agreeing in the chat; Telegram needs their own number first

**Status:** Accepted · **Date:** 2026-12-24

## Context

[ADR-0028](0028-whatsapp-messages-with-sms-fallback.md) sends messages to patients on WhatsApp. Patients also want to
write back: to ask about timings or move an appointment, in the app they already use. The assistant that answers on the
hospital's website ([ADR-0016](0016-patient-chat-with-verified-phone.md)) should answer there too, with
the same rules: a caller reaches only their own appointments, and nothing reaches the AI before the caller agreed.

The two messengers prove different things. WhatsApp verified the sender's number when they registered, and Twilio tells
Niva that number. Telegram gives only a user id; a phone number comes only if the user shares their contact, and Telegram
marks whether it is their own (`contact.user_id` equals the sender).

Both providers call Niva over the internet, so a request may be forged, delivered twice, or arrive while the assistant is
slow.

## Decision

- **Signed webhooks, answered later.** Twilio signs with `X-Twilio-Signature` (HMAC-SHA1 of the public address and the
  sorted form, with the account's Auth Token: an API key can't sign). Telegram sends back the secret Niva gave it when
  registering the webhook (`X-Telegram-Bot-Api-Secret-Token`, one random secret per bot, encrypted). Anything else gets
  403. A valid message is only stored (`messenger_inbox`, text encrypted) and the webhook answers at once; a scheduled
  worker answers through the assistant, oldest first and one at a time per chat, then deletes the text. A repeated
  provider id (`MessageSid`, `update_id`) is ignored.
- **Which hospital:** the WhatsApp number that received the message (`messaging_channels`, switched on), or the bot
  whose address Telegram called. A number two hospitals claim reaches neither.
- **Consent in the chat.** The first message of a WhatsApp number or Telegram chat gets a notice: it is an AI, it can make
  mistakes, no medical advice, call 108 in an emergency, the hospital keeps the messages; reply YES. Until then nothing
  reaches the assistant. Each conversation records the consent with the notice version `messenger-2026-12`. STOP ends the
  conversation and the consent, and on WhatsApp also the patient's WhatsApp opt-in (ADR-0028). HINDI, KANNADA and
  ENGLISH change the language.
- **Same assistant, same limits.** Conversations are patient conversations (`channel PATIENT`, `medium WHATSAPP` or
  `TELEGRAM`), so every tool rule of the website applies, together with the website's rate limits per chat, number and
  hospital. Staff see them in the AI receptionist list with where they came from.
- **Telegram: share your own number first.** Until the user shares a contact that is their own, the conversation has no
  verified number: the assistant answers general questions, and every appointment tool and callback is refused. Replies
  carry the button that shares the number. A contact of somebody else is refused. Sharing ends the conversation without a
  number; the next one has it.
- **Delivery reports.** WhatsApp messages from ADR-0028 ask Twilio for status callbacks when Niva has a public address
  (`NIVA_WEBHOOK_BASE_URL`). Their values stay encrypted until the report, at most a day. `undelivered` or `failed`
  sends the same message by SMS, once; `delivered` forgets the values.
- **Telegram bot per hospital.** The admin enters the token from BotFather under Settings. Niva checks it with Telegram
  (`getMe`), keeps it encrypted, never shows it again, and registers the webhook. Exceptions never carry the token,
  although it is part of every address.
- **Simulator for development.** With `niva.messaging.simulator` (development profile only, production refuses it) a
  hospital admin writes as a patient under Settings. Messages take the same path from the inbox on; WhatsApp replies come
  from the log sender and Telegram replies from a simulated client, both kept in memory.

## Consequences

- Without `NIVA_WEBHOOK_BASE_URL` and `NIVA_TWILIO_AUTH_TOKEN`, nothing is received and every Twilio request is refused;
  WhatsApp messages are still sent. The Telegram check says `NO_WEBHOOK`.
- Signatures cover the address as Twilio sees it. Behind a proxy, `NIVA_WEBHOOK_BASE_URL` must be exactly that public
  address.
- Replies are free text, which WhatsApp allows within 24 hours of the patient's last message. A reply that can't be sent is
  lost, not repeated: repeating the question would make the assistant answer twice.
- When staff take over a messenger conversation, the patient is told that staff will call; staff can't write into
  WhatsApp or Telegram from Niva.
- A Telegram chat whose user never shared their number can't be linked to a patient: it is not exported or erased with
  one, and goes after `NIVA_MESSENGER_CHAT_RETENTION` (180 days without a message). Its transcript follows the transcript
  retention.
- With several backend instances, two messages of one chat can rarely be answered in parallel; the AI service then
  refuses the second (busy) and it is tried again.
- Group chats and channels are ignored. Voice notes and pictures get "I can only read text messages".
