"""Verifies the short-lived tokens with which the backend starts calls."""

import asyncio
import time
from dataclasses import dataclass
from uuid import UUID

import httpx
import jwt

AUDIENCE = "niva-voice"
SCOPE = "voice-call"


class InvalidToken(Exception):
    pass


class KeysUnavailable(Exception):
    pass


@dataclass(frozen=True)
class Principal:
    hospital_id: UUID
    session_id: UUID


class TokenVerifier:
    """Keeps the backend's public keys and fetches them again when a token names an unknown one."""

    _MAX_AGE = 600.0
    _MIN_REFRESH_INTERVAL = 10.0

    def __init__(self, http: httpx.AsyncClient, issuer: str) -> None:
        self._http = http
        self._issuer = issuer
        self._keys: dict[str, jwt.PyJWK] = {}
        self._fetched_at = float("-inf")
        self._lock = asyncio.Lock()

    async def verify(self, token: str) -> Principal:
        try:
            kid = jwt.get_unverified_header(token).get("kid")
            if not isinstance(kid, str):
                raise InvalidToken
            claims = jwt.decode(
                token,
                await self._key(kid),
                algorithms=["RS256"],
                audience=AUDIENCE,
                issuer=self._issuer,
                leeway=10,
                options={"require": ["exp", "iat", "iss", "aud", "sub"]},
            )
            if SCOPE not in str(claims.get("scope", "")).split():
                raise InvalidToken
            return Principal(UUID(claims["hospital_id"]), UUID(claims["session_id"]))
        except (jwt.PyJWTError, KeyError, ValueError, AttributeError, TypeError) as e:
            raise InvalidToken from e

    async def _key(self, kid: str) -> jwt.PyJWK:
        async with self._lock:
            age = time.monotonic() - self._fetched_at
            if age > self._MAX_AGE or (kid not in self._keys and age > self._MIN_REFRESH_INTERVAL):
                await self._refresh()
        if kid not in self._keys:
            raise InvalidToken
        return self._keys[kid]

    async def _refresh(self) -> None:
        try:
            response = await self._http.get("/.well-known/jwks.json")
            response.raise_for_status()
            keys = jwt.PyJWKSet.from_dict(response.json()).keys
        except (httpx.HTTPError, jwt.PyJWTError, ValueError) as e:
            raise KeysUnavailable from e
        self._keys = {key.key_id: key for key in keys if key.key_id}
        self._fetched_at = time.monotonic()
