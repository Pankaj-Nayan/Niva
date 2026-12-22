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
| Access tokens after deactivation or suspension | Stay valid until they expire (at most 15 minutes) | Accepted in [ADR-0003](adr/0003-self-issued-jwt-authentication.md). |
| Bootstrap admin | Created only while no `PLATFORM_ADMIN` exists at all | As specified. Before, it checked only the configured email. |

## Step 2: notifications (2026-12-22)

| Topic | Decision | Why |
|---|---|---|
| Outbox | Own table and dispatcher instead of the Modulith event registry | [ADR-0011](adr/0011-transactional-notification-outbox.md) |
| Invite link | `/accept-invite#token=...` | A URL fragment is never sent to servers, so tokens stay out of access logs and `Referer` headers. |
| Message language | English only | Localised templates need a language preference per recipient, which isn't specified. |
| Mail health | Excluded from `/actuator/health` | A mail outage delays messages. It shouldn't take instances out of rotation. |
