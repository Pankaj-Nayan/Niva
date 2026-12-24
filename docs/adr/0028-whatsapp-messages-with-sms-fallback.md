# 0028. WhatsApp messages go only to patients who opted in, through Twilio, with SMS when WhatsApp can't deliver

**Status:** Accepted · **Date:** 2026-12-24

## Context

Most patients in India read WhatsApp before SMS, and SMS from changing short codes look like spam. But a message
about an appointment must arrive: a patient who waits for a confirmation should not get nothing. WhatsApp only lets a
business start a conversation with a template that WhatsApp approved, and only with people who agreed to it. Niva
already sends SMS through one platform-wide Twilio account (deployment guide, *Text messages*).

This is the outbound half of the messaging channels. Conversations that patients start on WhatsApp or Telegram
follow in a second step (inbound webhooks, simulator), on top of this one.

## Decision

- **Provider: Twilio**, the account Niva already uses for SMS, rather than Meta's Cloud API directly. One account and one
  key for both channels; Twilio adds a fee per message. `NIVA_WHATSAPP_SENDER` is `none`, `twilio` or `log`
  (development, the default there); production refuses `log`.
- **Each hospital sends from its own number.** Its admin sets the number under Settings (`messaging_channels`) and can
  check it live: Niva asks Twilio's Senders API whether the number is listed and online. Without a key the check says so
  ("Key not set") and nothing reaches patients.
- **Only patients who opted in.** A patient chooses WhatsApp under Messages, with their verified number
  (`PUT /api/v1/my-care/whatsapp`), and can stop there. The choice is per hospital, stored as a SHA-256 of the number
  (`whatsapp_opt_ins`), exported and erased with the holder of the number. Staff can't opt patients in.
- **Only approved templates.** Messages are Content templates, configured as `TEMPLATE:LANGUAGE=HX...` in
  `NIVA_WHATSAPP_TEMPLATES`, with the placeholders `{{1}}` patient, `{{2}}` doctor, `{{3}}` time, `{{4}}` hospital.
  Free text is never sent.
- **SMS when WhatsApp can't deliver.** In the dispatcher, a WhatsApp message goes by SMS instead (a new outbox row with
  `fallback_of`, same template and values, in the same transaction) when the hospital switched WhatsApp off, there is no
  approved template for the message and language, Twilio says the number can't get it (21211, 21610, 21614, 63016), or
  after `NIVA_WHATSAPP_MAX_ATTEMPTS` (2) failed attempts. Opted-in patients without e-mail are reached on WhatsApp first,
  then by SMS; WhatsApp comes before e-mail because the patient chose it.
- **Staff see the outbox.** `GET /api/v1/messaging/outbox` (receptionists, admins) lists messages to patients, newest
  first, with masked numbers (`+91 •••••210`), status, attempts and the last error; SMS sent instead of WhatsApp are
  marked. Invitations and password resets for staff are not listed.

## Consequences

- Delivery isn't confirmed: `SENT` means Twilio accepted the message. A WhatsApp message that is accepted but not
  delivered later doesn't fall back to SMS yet. Twilio's status callbacks (signed webhooks) come with the inbound half.
- The templates must be created and approved per language before WhatsApp is used; until then everything goes by SMS.
- Whether a number is on WhatsApp is only learned by trying. Error codes beyond those above were not confirmed from
  Twilio's documentation, so other failures are tried again once and then sent by SMS.
- Twilio's sender list is read up to 100 senders, enough for one platform.
