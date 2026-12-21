# Frontend

The **Next.js** web application. It hasn't been scaffolded yet; that happens when the first UI
work is scheduled.

## Integration contract with the backend

- API base URL: `http://localhost:8080/api/v1` in development. CORS allows
  `http://localhost:3000` by default (`NIVA_CORS_ALLOWED_ORIGINS`).
- **Login and register** return `{ accessToken, tokenType, expiresIn, user }` and set the
  `niva_refresh` cookie. Keep the access token **in memory only**, never in `localStorage`.
- Send `Authorization: Bearer <accessToken>` on API calls.
- When a call returns 401 or the token is about to expire, call `POST /api/v1/auth/refresh` with
  `credentials: "include"` so the HttpOnly cookie is sent. It returns a new access token and
  rotates the cookie. A 401 from refresh means the session is over: send the user to login.
- Log out with `POST /api/v1/auth/logout` (`credentials: "include"`).
- Errors are RFC 9457 problem details. Validation errors include an `errors` map of field to
  message.
