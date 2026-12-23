# 0025. The patient services are an installable app that stores no personal data on the phone

**Status:** Accepted · **Date:** 2026-12-24

## Context

Patients reach a hospital's services at `/care/{hospital}`, mostly on their phones and often on weak
networks. They want to open them like an app, see their next visit and today's token without searching,
and hear when it is their turn. Phones are often shared within a family.

## Decision

- **One app per hospital.** `/care/{hospital}/manifest.webmanifest` names the hospital (looked up by the
  frontend server, `NIVA_INTERNAL_API_URL`; "Hospital care" if it can't) and scopes the app to its pages.
  Icons are drawn by the server (`/app-icon/{180,192,512,maskable-512}`), not kept as files.
- **A service worker for `/care/` keeps pages and files only**: the app's pages as last loaded (network
  first) and its hashed scripts and styles (cache first), plus an `/offline` note in three languages. It
  never stores what the backend answers. Appointments, tokens and messages come from another address and
  stay in memory. Offline, the app opens and says it needs the network; it shows no stale visit.
- **Installing**: Android's offer is shown as a button of our own; an iPhone gets directions (Share, Add to
  Home Screen) and is told that the installed app asks for the number once more. On an iPhone, an installed
  app has its own cookies, apart from Safari. The device cookie (ADR-0020) is `SameSite=Strict` and only goes
  to the backend's session path, which keeps working when opened from the home screen.
- **Next visit and token**: the start page shows the visit of today or tomorrow, with the token, patients
  before it and when it is called, every 20 seconds (also in the background, so that it can alert).
- **Reminders and notifications** within what works without push: the next-visit card, the SMS or email
  reminder the hospital already sends before the visit, a count of new messages from the hospital (the
  phone keeps only when they were last read), and a notification when it is the patient's turn while the
  app is open in the background, if the patient allows it. The notification names no one.

## Consequences

- No Web Push yet: a closed app can't remind. Push needs a subscription per device stored by the backend, a
  VAPID key pair, and the consent of the patient; it is left for a decision.
- Installed-mode behaviour is tested in Chromium with iPhone and Android screens and user agents. Safari
  itself (WebKit) is not tested in CI.
