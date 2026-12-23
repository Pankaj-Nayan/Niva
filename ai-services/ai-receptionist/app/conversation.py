"""One turn of a conversation: urgency and safety checks, pending confirmation, then the tool-calling loop."""

import logging
from uuid import UUID

from pydantic import BaseModel

from app.backend import Appointment, BackendRejected, BackendTools, BackendUnavailable
from app.grounding import problem_with
from app.journey import caller_texts
from app.language import (
    LANGUAGE_NAMES,
    Answer,
    Intent,
    Language,
    classify_answer,
    detect_intent,
    format_time,
    say,
)
from app.llm.base import LlmProvider, Message, Refused
from app.prompts import system_prompt
from app.safety import Unsafe, asks_about_medicine, unsafe
from app.session import Pending, PendingBooking, PendingCancel, PendingReschedule, Session
from app.tools import (
    CallbackRequest,
    Emergency,
    Handoff,
    Outcome,
    Source,
    SourcedAnswer,
    ToolBox,
    confirmation_question,
)
from app.urgency import Urgency, assess, higher

log = logging.getLogger(__name__)


class CompletedAction(BaseModel):
    type: Intent
    appointment_id: UUID


class Reply(BaseModel):
    text: str
    intent: Intent
    awaiting_confirmation: bool = False
    handoff_reason: str | None = None
    action: CompletedAction | None = None
    source: Source | None = None
    urgency: Urgency = Urgency.NONE
    urgency_signs: list[str] = []
    urgency_summary: str | None = None
    """For staff, when urgency rose in this turn. Has the caller's words."""


_NOTE_UNGROUNDED = (
    "[System note: The caller has not seen your last reply. {problem} Look it up with a tool in this turn, "
    "use answer_from_document for facts about the hospital, or call request_callback.]"
)
_NOTE_UNSAFE = {
    Unsafe.MEDICAL: (
        "[System note: The caller has not seen your last reply. It named a condition, a medicine or a "
        "dose. You are not a clinician: don't do that. You may suggest a department or doctor and offer "
        "an appointment.]"
    ),
    Unsafe.CLAIM: (
        "[System note: The caller has not seen your last reply. It said that something was booked, moved "
        "or cancelled, but nothing was changed. Only the system confirms changes, after the caller says "
        "yes. Call the tool for the change, or tell the caller what you still need.]"
    ),
}
# Said instead when the model repeats the problem after the note.
_FALLBACK = {Unsafe.MEDICAL: "no_medical_advice", Unsafe.CLAIM: "nothing_changed"}
_MAX_QUESTION = 500
_MAX_SIGNS = 10
_SUMMARY_MESSAGES = 3
_SUMMARY_MESSAGE_LENGTH = 200


async def start_session(backend: BackendTools, language: Language, phone_verified: bool = False) -> Session:
    hospital = await backend.hospital()
    system = system_prompt(hospital, language, phone_verified)
    return Session(system=system, time_zone=hospital.time_zone, language=language)


class Conversation:
    """Changes only the session it is given; the caller saves it if the turn succeeded."""

    def __init__(
        self,
        session: Session,
        session_id: UUID,
        backend: BackendTools,
        llm: LlmProvider,
        max_tool_rounds: int,
        max_turns: int,
        verified_phone: str | None = None,
    ) -> None:
        self._session = session
        self._session_id = session_id
        self._backend = backend
        self._llm = llm
        self._max_tool_rounds = max_tool_rounds
        self._max_turns = max_turns
        self._verified_phone = verified_phone

    async def answer(self, text: str) -> Reply:
        session = self._session
        session.turns += 1
        before = session.urgency
        assessment = assess(text)
        self._raise_urgency(assessment.urgency, assessment.signs)
        if assessment.urgency is Urgency.HIGH:
            reply = self._emergency(text)
        else:
            reply = await self._answer(text)
        return self._with_urgency(reply, before)

    async def _answer(self, text: str) -> Reply:
        session = self._session
        detected = detect_intent(text)
        if session.handed_off is not None:
            return self._hand_off(text, session.handed_off, session.intent)
        if detected is Intent.HUMAN:
            return self._hand_off(text, "The caller asked for a person", Intent.HUMAN)
        if session.turns > self._max_turns:
            return self._hand_off(text, "The conversation got too long", session.intent)
        if session.pending is None and asks_about_medicine(text):
            # Answered by this service, not by the model: doses come only from the doctor.
            return self._say(text, say("medicine_question", session.language))

        note = None
        if session.pending is not None:
            match classify_answer(text, session.pending.kind):
                case Answer.YES:
                    reply, note = await self._carry_out(text, session.pending)
                    if reply is not None:
                        return reply
                case Answer.NO:
                    session.pending = None
                    session.journey.finished(changed=False)
                    return self._say(text, say("declined", session.language))
                case Answer.OTHER:
                    session.pending = None
                    session.journey.finished(changed=False)
                    note = "The caller did not confirm, so nothing was changed."
        if detected is not None:
            session.intent = detected
        # The note comes from this service. The caller can't forge it into anything that matters:
        # changes always need a new confirmation.
        session.messages.append(
            Message(role="user", text=f"{text}\n\n[System note: {note}]" if note else text)
        )
        return await self._converse(text)

    async def _converse(self, asked: str) -> Reply:
        session = self._session
        turn_start = len(session.messages)
        corrected = False
        toolbox = ToolBox(
            self._backend,
            session.time_zone,
            self._verified_phone,
            session.journey,
            session.messages,
            self._raise_urgency,
        )
        for _ in range(self._max_tool_rounds):
            try:
                message = await self._llm.complete(session.system, session.messages, toolbox.definitions)
            except Refused:
                return self._hand_off(None, "The assistant could not continue", session.intent)
            if not message.tool_calls:
                if not message.text:
                    return self._hand_off(None, "The assistant had no answer", session.intent)
                turn = session.messages[turn_start:]
                session.messages.append(message)
                reported = any(
                    r.name == "find_appointments" and not r.is_error for m in turn for r in m.tool_results
                )
                danger = unsafe(message.text, reported)
                if danger is not None:
                    log.info("reply withheld: %s", danger)
                    if corrected:
                        return self._say(None, say(_FALLBACK[danger], session.language))
                    corrected = True
                    session.messages.append(Message(role="user", text=_NOTE_UNSAFE[danger]))
                    continue
                problem = problem_with(message.text, asked, turn, session.messages, session.system)
                if problem is None:
                    return Reply(text=message.text, intent=session.intent)
                log.info("ungrounded reply withheld")
                if corrected:
                    return await self._promise_callback(asked)
                corrected = True
                note = _NOTE_UNGROUNDED.format(problem=problem)
                session.messages.append(Message(role="user", text=note))
                continue

            session.messages.append(message)
            results = []
            end: Outcome | None = None
            for call in message.tool_calls:
                result, outcome = await toolbox.run(call)
                if isinstance(outcome, Handoff) or end is None:
                    end = outcome
                elif outcome is not None:
                    result.is_error = True
                    result.content = "Only one thing at a time. Try again in the next turn."
                results.append(result)
            session.messages.append(Message(role="tools", tool_results=results))
            match end:
                case None:
                    continue
                case Emergency():
                    return self._emergency(None)
                case Handoff():
                    return self._hand_off(None, end.reason, Intent.HUMAN)
                case SourcedAnswer():
                    session.intent = Intent.INFORMATION
                    reply = self._say(None, end.text)
                    reply.source = end.source
                    return reply
                case CallbackRequest():
                    return await self._promise_callback(end.question)
                case _:
                    session.pending = end
                    session.intent = end.kind
                    session.journey.asked_to_confirm()
                    return self._say(None, confirmation_question(end, session.language), True)
        return self._hand_off(None, "The assistant got stuck", session.intent)

    async def _promise_callback(self, question: str) -> Reply:
        """The promise is made only once staff have the task."""
        self._session.intent = Intent.INFORMATION
        try:
            await self._backend.request_callback(question[:_MAX_QUESTION])
        except (BackendRejected, BackendUnavailable):
            return self._hand_off(None, "A question without an approved answer", Intent.INFORMATION)
        return self._say(None, say("callback", self._session.language))

    async def _carry_out(self, text: str, pending: Pending) -> tuple[Reply | None, str | None]:
        """Returns a reply, or a note for the model if the backend refused the change."""
        session = self._session
        try:
            appointment = await self._execute(pending)
        except BackendRejected as e:
            session.pending = None
            session.journey.finished(changed=False)
            return None, f"The change was refused: {e}. Nothing was changed. Offer an alternative."
        except BackendUnavailable:
            pending.failures += 1
            if pending.failures > 1:
                session.pending = None
                return self._hand_off(text, "A confirmed change could not be completed", pending.kind), None
            # Stays pending: a repeated booking uses the same idempotency key.
            return self._say(text, say("try_again", session.language), awaiting_confirmation=True), None
        session.pending = None
        session.journey.finished(changed=True)
        key = {Intent.BOOK: "done_book", Intent.RESCHEDULE: "done_reschedule", Intent.CANCEL: "done_cancel"}
        time = format_time(appointment.local_start, session.language)
        done = say(key[pending.kind], session.language, doctor=appointment.doctor_name, time=time)
        reply = self._say(text, done)
        reply.action = CompletedAction(type=pending.kind, appointment_id=appointment.id)
        return reply, None

    async def _execute(self, pending: Pending) -> Appointment:
        match pending:
            case PendingBooking():
                key = f"{self._session_id}:{pending.id}"
                if pending.relationship is not None:  # the caller agreed when confirming
                    member = await self._backend.add_family_member(
                        pending.phone, pending.name, pending.relationship
                    )
                    patient_id = member.id
                else:
                    patient = await self._backend.find_or_create_patient(pending.name, pending.phone)
                    patient_id = patient.member_named(pending.name) or patient.id
                return await self._backend.book(
                    patient_id, pending.doctor_id, pending.start_at, pending.reason, key
                )
            case PendingReschedule():
                return await self._backend.reschedule(pending.appointment_id, pending.phone, pending.start_at)
            case PendingCancel():
                return await self._backend.cancel(pending.appointment_id, pending.phone, pending.reason)

    def _say(self, text: str | None, reply: str, awaiting_confirmation: bool = False) -> Reply:
        if text is not None:
            self._session.messages.append(Message(role="user", text=text))
        self._session.messages.append(Message(role="assistant", text=reply))
        return Reply(text=reply, intent=self._session.intent, awaiting_confirmation=awaiting_confirmation)

    def _raise_urgency(self, urgency: Urgency, signs: list[str]) -> None:
        """Never lowers it."""
        session = self._session
        if urgency is Urgency.NONE:
            return
        session.urgency = higher(session.urgency, urgency)
        new = [sign for sign in signs if sign not in session.urgency_signs]
        session.urgency_signs = (session.urgency_signs + new)[:_MAX_SIGNS]

    def _with_urgency(self, reply: Reply, before: Urgency) -> Reply:
        session = self._session
        reply.urgency = session.urgency
        reply.urgency_signs = list(session.urgency_signs)
        if session.urgency is before:
            return reply
        log.info("urgency raised: %s %s", session.urgency, session.urgency_signs)
        reply.urgency_summary = self._summary()
        if session.urgency is Urgency.MEDIUM and reply.handoff_reason is None:
            reply.text = f"{reply.text}\n\n{say('urgent_notice', session.language)}"
            last = session.messages[-1] if session.messages else None
            if last is not None and last.role == "assistant":
                last.text = reply.text
        return reply

    def _summary(self) -> str:
        """Written by code, not by the model, so that it can't leave out what the caller said."""
        session = self._session
        said = caller_texts(session.messages)[-_SUMMARY_MESSAGES:]
        quoted = " / ".join(text[:_SUMMARY_MESSAGE_LENGTH] for text in said)
        signs = ", ".join(session.urgency_signs) or "raised by the assistant"
        return (
            f"Urgency {session.urgency}: {signs}. Language: {LANGUAGE_NAMES[session.language]}. "
            f"The caller wrote: {quoted}"
        )

    def _emergency(self, text: str | None) -> Reply:
        return self._hand_off(text, "Possible emergency", Intent.EMERGENCY, "emergency")

    def _hand_off(self, text: str | None, reason: str, intent: Intent, key: str = "handoff") -> Reply:
        log.info("handoff: intent=%s", intent)
        self._session.handed_off = reason
        self._session.pending = None
        self._session.journey.handed_off()
        self._session.intent = intent
        reply = self._say(text, say(key, self._session.language))
        reply.handoff_reason = reason
        return reply
