"""Speaks for the caller to the backend, through the same patient chat API the web page uses. So consent,
the verified number, limits, urgency checks and the transcript work as in the chat."""

import logging
from dataclasses import dataclass

import httpx

log = logging.getLogger(__name__)


@dataclass(frozen=True)
class Answer:
    reply: str
    awaiting_confirmation: bool
    status: str
    emergency: bool


class ConversationClosed(Exception):
    """The conversation ended, or staff took it over: the call can't continue."""


class BackendUnavailable(Exception):
    pass


class PatientChat:
    def __init__(self, http: httpx.AsyncClient, patient_token: str, timeout: float) -> None:
        self._http = http
        self._headers = {"Authorization": f"Bearer {patient_token}"}
        self._timeout = timeout

    async def send(self, message: str) -> Answer:
        try:
            response = await self._http.post(
                "/api/v1/patient-chat/messages",
                json={"message": message[:1000]},
                headers=self._headers,
                timeout=self._timeout,
            )
        except httpx.HTTPError as e:
            log.warning("backend could not be reached: %s", type(e).__name__)
            raise BackendUnavailable from None
        if response.status_code in (401, 409):
            raise ConversationClosed
        if response.status_code != 200:
            log.warning("backend refused a message: HTTP %s", response.status_code)
            raise BackendUnavailable
        try:
            body = response.json()
            return Answer(
                reply=str(body["reply"]),
                awaiting_confirmation=bool(body.get("awaitingConfirmation")),
                status=str(body.get("status")),
                emergency=bool(body.get("emergency")),
            )
        except (ValueError, KeyError, TypeError):
            raise BackendUnavailable from None
