# Security review of the patient pages

2026-12-22. By reading the code and by tests; no penetration test by a third party.

## Every endpoint a patient can reach

| Endpoint (`/api/v1`) | Needs | Whose data |
|---|---|---|
| `GET /public/hospitals/{slug}` | Nothing | Name and language of a hospital whose chat is open; otherwise 404 |
| `POST …/verifications` | Nothing | None. The answer is the same for patients and strangers |
| `POST …/verifications/{id}/confirm` | The code | None. Gives a token for one conversation, and with `remember` the device cookie |
| `POST …/session/resume`, `…/session/end` | The device cookie of this hospital | None. A new token for the device's number, or signing it out |
| `GET /patient-chat/conversation` | Patient token | The token's conversation |
| `GET /my-care/devices`, `DELETE /my-care/devices/{id}` | Patient token | Devices of the verified number at this hospital. Others answer 404 |
| `POST /patient-chat/messages`, `/end` | Patient token | The token's conversation. The tools refuse every other number and patient, whatever the model asks for |
| `GET /my-care/appointments` | Patient token | The patient with the verified number |
| `GET /my-care/messages` | Patient token | Kind, channel, time and outcome of messages about own appointments. Neither texts nor addresses |
| `GET /my-care/doctors`, `/doctors/{id}/slots` | Patient token | The hospital's doctors and free times, no patients |
| `POST /my-care/appointments`, `/{id}/reschedule`, `/{id}/cancel` | Patient token | Own appointments. Others answer 404, as if they didn't exist |

The number is read from the conversation on the server and never taken from the request. The hospital comes from the
token. User tokens don't work here, and patient tokens work nowhere else: each kind has its own audience and filter chain.

## Limits

| What | Limit |
|---|---|
| Codes | 1 per number and minute; 3 per number and 10 per address in 15 minutes; 10 per number and day; 100 per hospital and hour, 500 per day; `+91` only |
| Remembered devices | 10 per number and hospital; 30 days after the last use; a reused token signs the device out |
| Guesses | 5 per code, so at most 50 per number and day out of a million |
| Requests without a token | 120 per address and minute |
| Chat messages | 10 per conversation and minute; 100 per number and hour; 1000 per hospital and hour |
| My appointments | 60 requests per conversation and minute; 20 changes per number and hour; 5 upcoming appointments |

## Found and fixed

Each has a test that failed before.

| Finding | Effect | Change |
|---|---|---|
| No daily limit of codes per number | 288 messages a day to somebody else's phone | 10 per day, across all hospitals |
| Message limits only per conversation and hospital | One person with three conversations could close a hospital's chat for everybody within the hour, at the hospital's cost | 100 per number and hour. Messages in ended conversations no longer count for the hospital |
| Changes limited per conversation | Each new code gave 20 more changes, each with an SMS | Counted per number |
| Parallel bookings with different doctors | More than 5 upcoming appointments | Bookings by one patient wait for each other |
| No limit on trying codes and looking up hospitals | Free load on the database | 120 per address and minute |

## Known and accepted

- Whoever has the phone has the appointments: relatives sharing a number, or a number given to a new owner.
- Somebody can use up the 10 daily codes of another person's number. That person then has to call the hospital.
- Somebody with many addresses can use up the 100 codes of a hospital per hour. A CAPTCHA is the next step if it happens.
- Patients of one mobile network can share an address, and then also its 10 codes in 15 minutes. Raise
  `niva.receptionist.patient-chat.codes-per-ip` if real patients are refused.
- After a handover to staff, My appointments stays open until the token expires (at most 60 minutes), since the
  conversation has not ended. The token is only in the memory of the page.
- If Redis is down, no codes are sent or accepted. Requests of patients who are already verified are not limited then.
