# Frontend

The web application for patients, hospital staff and platform admins: Next.js (App Router), TypeScript and Tailwind CSS.

The start page asks "I'm a patient" or "I'm hospital staff". `/care` asks for the hospital's code or link, and
`/care/<code>` is the address a hospital gives to its patients, with a page per service: `/talk`, `/messages`, `/my-care` and
`/blood`. `/patient/<code>`, the former address, leads there. These pages have no staff login, are in English, Hindi and
Kannada, and keep only the chosen language on the device, and, if the patient chooses to stay signed in, a cookie
that only the backend can read. See [docs/auth](../docs/auth/README.md).

| Role | Pages |
|---|---|
| Patient (phone number confirmed by SMS) | `/care/<code>`, and the chat with My Care on the hospital's own website through `public/widget.js` |
| Platform admin | Hospitals: add, suspend, invite admins |
| Hospital admin | Everything a receptionist has, plus doctors (hours, time off), departments, approved information for patients, tokens of the day, staff and invitations, AI receptionist settings |
| Receptionist | Appointments (day board or list: book, move, cancel, close), patients, AI receptionist |
| Doctor | Own appointments, weekly hours and time off |

## Run it

Needs Node.js 22 or newer and the backend on port 8080.

```bash
npm ci
cp .env.example .env.local
npm run dev            # http://localhost:3000
```

`NEXT_PUBLIC_API_URL` is compiled in, so build again after changing it. `NIVA_VOICE_ENABLED=true` turns on speech in
the patient chat and is read at the start. The frontend and
the backend must be on the same site (`app.example.com` and `api.example.com`), because the session cookie is
`SameSite=Strict`, and the backend must list the frontend's origin in `NIVA_CORS_ALLOWED_ORIGINS`.

Patients can install a hospital's services (`/care/{hospital}`) as an app ([ADR-0025](../docs/adr/0025-installable-patient-app.md)).
The service worker (`public/care-sw.js`) is registered only by a production build. `NIVA_INTERNAL_API_URL` is the
backend as this server reaches it, used for the app's name; without it, `NEXT_PUBLIC_API_URL`.

## Check it

```bash
npm run lint
npm run typecheck
npm test                                              # unit tests
npx playwright install --only-shell chromium          # once
npm run build && npm run e2e                          # browser tests against a simulated backend
```

## How it works

- **API types** in `src/lib/api/schema.d.ts` are generated from [`docs/api/openapi.json`](../docs/api/openapi.json) by
  `npm run api:types`. CI fails if they are out of date. `src/lib/api/types.ts` adds what the specification can't
  say: which response fields can be null.
- **Session** (`src/lib/auth/session.ts`): the access token lives in memory only. The backend ends a session when a
  refresh token is used twice, so refreshes never overlap: requests in one tab share a refresh, tabs take turns with
  a Web Lock, and the tab that refreshed gives the others its token. Logging out reaches all tabs. See
  [ADR-0014](../docs/adr/0014-frontend-session.md).
- **Errors** are the backend's problem details, turned into `ApiError`. Forms show field errors next to the field.
- **Pages by role** are listed in `src/lib/auth/roles.ts`. This only decides what is shown; the backend enforces
  permissions.
- **Times** are shown in the hospital's time zone, not the computer's.

Fonts (Anek, one family for Latin, Devanagari and Kannada) are served by the app itself. Green always means "free" or
"done", brown means "a person has to look at this".
