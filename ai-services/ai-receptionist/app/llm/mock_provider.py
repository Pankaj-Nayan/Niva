import json
import re
from datetime import date, datetime, timedelta
from itertools import count
from typing import Any

from app.language import (
    LANGUAGE_NAMES,
    InformationTopic,
    Intent,
    Language,
    detect_intent,
    format_time,
    information_topic,
    say,
)
from app.llm.base import PROPOSED, Message, Tool, ToolCall

_PHONE = re.compile(r"\+?\d[\d\s-]{7,16}\d")
_NAME = re.compile(r"(?:my name is|i am|i'm|name:|मेरा नाम|ನನ್ನ ಹೆಸರು)\s+([^\d,.;]+)", re.IGNORECASE)
_CHOICE = re.compile(r"(?<!\d)([1-3])(?!\d)")
_LANGUAGE = re.compile(r"Reply in (\w+)")
_TODAY = re.compile(r"Today is \w+, (\d{4}-\d{2}-\d{2})")


class MockProvider:
    """A deterministic stand-in for tests and demos.

    It has no state: every answer is derived from the messages since the caller last said what they
    want, so it exercises the same loop and tools as a real model. It answers in the language the
    system prompt names.
    """

    def __init__(self) -> None:
        self._ids = count(1)

    async def complete(self, system: str, messages: list[Message], tools: list[Tool]) -> Message:
        speak = _Speaker(system)
        start, intent = _current_request(messages)
        recent = messages[start:]
        said = [m.text for m in recent if m.role == "user"]
        failed = [r for r in recent[-1].tool_results if r.is_error]
        if failed:
            return speak("mock_failed", problem=failed[0].content)
        found = {
            r.name: json.loads(r.content)
            for m in recent
            for r in m.tool_results
            if not r.is_error and r.content.startswith("[")
        }
        today = _TODAY.search(system)
        first_day = (date.fromisoformat(today[1]) if today else date.today()) + timedelta(days=1)
        match intent:
            case Intent.BOOK:
                return self._book(speak, said, found, first_day)
            case Intent.CANCEL | Intent.RESCHEDULE:
                return self._change(speak, intent, said, found, first_day)
            case Intent.INFORMATION:
                return self._inform(said[-1], found, recent)
            case _:
                return speak("mock_hello")

    def _inform(self, question: str, found: dict[str, Any], recent: list[Message]) -> Message:
        """Answers with the line of a document that shares the most words with the question."""
        if "find_information" not in found:
            return self._call("find_information")
        read = [json.loads(r.content) for m in recent for r in m.tool_results if r.name == "read_information"]
        if found["find_information"] and not read:
            calls = [
                self._tool("read_information", document_id=d["id"]) for d in found["find_information"][:10]
            ]
            return Message(role="assistant", tool_calls=calls)
        asked = _stems(question)
        lines = [
            (d, line.strip()) for d in read for line in d["content"].splitlines() if len(line.strip()) >= 8
        ]
        document, line = max(lines, key=lambda x: len(asked & _stems(x[1])), default=(None, ""))
        if document is None or not asked & _stems(line):
            return self._call("request_callback", question=question)
        quote = line[:600]
        return self._call("answer_from_document", document_id=document["id"], quote=quote, answer=quote)

    def _book(self, speak: "_Speaker", said: list[str], found: dict[str, Any], first_day: date) -> Message:
        if "find_doctors" not in found:
            return self._call("find_doctors")
        doctor = _pick_doctor(found["find_doctors"], said)
        if doctor is None:
            if not found["find_doctors"]:
                return speak("mock_no_doctor")
            names = ", ".join(_describe(d) for d in found["find_doctors"])
            return speak("mock_which_doctor", names=names)
        if "get_slots" not in found:
            return self._slots(doctor["id"], first_day)
        slot = _pick_slot(found["get_slots"], said)
        if slot is None:
            return speak.offer(doctor["name"], found["get_slots"])
        name, phone = _name(said), speak.phone(said)
        if name is None or phone is None:
            return speak("mock_name" if speak.phone_verified else "mock_who")
        return self._call(
            "book_appointment",
            doctor_id=doctor["id"],
            start_at=slot["startAt"],
            patient_name=name,
            phone=phone,
        )

    def _change(
        self, speak: "_Speaker", intent: Intent, said: list[str], found: dict[str, Any], first_day: date
    ) -> Message:
        phone = speak.phone(said)
        if phone is None:
            return speak("mock_which_phone")
        if "find_appointments" not in found:
            return self._call("find_appointments", phone=phone)
        if not found["find_appointments"]:
            return speak("mock_none_found")
        appointment = found["find_appointments"][0]
        target = {"appointment_id": appointment["id"], "phone": phone}
        if intent is Intent.CANCEL:
            return self._call("cancel_appointment", **target)
        if "get_slots" not in found:
            return self._slots(appointment["doctorId"], first_day)
        slot = _pick_slot(found["get_slots"], said)
        if slot is None:
            return speak.offer(appointment["doctorName"], found["get_slots"])
        return self._call("reschedule_appointment", new_start_at=slot["startAt"], **target)

    def _slots(self, doctor_id: str, first_day: date) -> Message:
        last_day = first_day + timedelta(days=6)
        return self._call(
            "get_slots", doctor_id=doctor_id, from_date=first_day.isoformat(), to_date=last_day.isoformat()
        )

    def _call(self, name: str, **arguments: str) -> Message:
        return Message(role="assistant", tool_calls=[self._tool(name, **arguments)])

    def _tool(self, name: str, **arguments: str) -> ToolCall:
        return ToolCall(id=f"mock-{next(self._ids)}", name=name, arguments=arguments)

    async def close(self) -> None:
        pass


def _current_request(messages: list[Message]) -> tuple[int, Intent | None]:
    """Where the caller's current request starts. A confirmed or declined change ends a request; one that
    was refused or not confirmed, recognisable by the note, starts it over."""
    start: int | None = None
    for i in range(len(messages) - 1, -1, -1):
        if messages[i].role != "user":
            continue
        text, note, _ = messages[i].text.partition("[System note:")
        answered = i >= 2 and any(r.content == PROPOSED for r in messages[i - 2].tool_results)
        if answered and not note:
            break
        if note and start is None:
            start = i
        intent = detect_intent(text)
        if intent is None and information_topic(text) is InformationTopic.TIMES:
            intent = Intent.INFORMATION  # "What are the opening hours?"
        if intent is Intent.INFORMATION and i != _last_question(messages):
            continue  # answered already
        if intent is not None:
            return (i if start is None else start), intent
    return 0, None


def _last_question(messages: list[Message]) -> int:
    return max(i for i, m in enumerate(messages) if m.role == "user")


_COMMON = {"what", "when", "wher", "whic", "does", "have", "your", "hosp", "the", "are", "for", "how", "much",
           "with", "is", "you", "do", "there", "ther", "and", "can"}  # fmt: skip


def _stems(text: str) -> set[str]:
    words = (w.strip(".,:;!?।()\"'") for w in text.lower().split())
    return {w[:4] for w in words if len(w) > 2} - _COMMON


def _pick_doctor(doctors: list[dict[str, Any]], said: list[str]) -> dict[str, Any] | None:
    text = " ".join(said).lower()
    for doctor in doctors:
        words = f"{doctor['name']} {doctor.get('specialization', '')}".lower().split()
        if any(len(w) > 2 and w.strip(".") != "dr" and w in text for w in words):
            return doctor
    return doctors[0] if len(doctors) == 1 else None


def _pick_slot(slots: list[dict[str, Any]], said: list[str]) -> dict[str, Any] | None:
    for text in reversed(said):
        choice = _CHOICE.search(_PHONE.sub("", text))
        if choice and int(choice[1]) <= len(slots):
            slot: dict[str, Any] = slots[int(choice[1]) - 1]
            return slot
    return None


def _phone(said: list[str]) -> str | None:
    found = [m[0] for m in map(_PHONE.search, said) if m]
    return found[-1] if found else None


def _name(said: list[str]) -> str | None:
    found = [m[1].removesuffix(" है").strip() for m in map(_NAME.search, said) if m]
    return re.split(r"\s+and\s+", found[-1])[0] if found else None


def _describe(doctor: dict[str, Any]) -> str:
    specialization = doctor.get("specialization")
    return f"{doctor['name']} ({specialization})" if specialization else str(doctor["name"])


class _Speaker:
    def __init__(self, system: str) -> None:
        named = _LANGUAGE.search(system)
        by_name = {name: language for language, name in LANGUAGE_NAMES.items()}
        self._language = by_name[named[1]] if named else Language.ENGLISH

        self.phone_verified = "phone number is verified" in system

    def phone(self, said: list[str]) -> str | None:
        return "verified" if self.phone_verified else _phone(said)  # the tools replace it

    def __call__(self, key: str, **values: str) -> Message:
        return Message(role="assistant", text=say(key, self._language, **values))

    def offer(self, doctor: str, slots: list[dict[str, Any]]) -> Message:
        if not slots:
            return self("mock_no_time", doctor=doctor)
        times = (format_time(datetime.fromisoformat(s["localStart"]), self._language) for s in slots[:3])
        return self("mock_offer", doctor=doctor, times="; ".join(f"{i}) {t}" for i, t in enumerate(times, 1)))
