"""Questions about the hospital are answered from its approved documents or not at all."""

from typing import Any

import httpx
import pytest
from conftest import DOCTOR, Caller, FakeBackend, Scripted, call, calls

from app.llm.base import LlmProvider, Message
from app.llm.mock_provider import MockProvider

VISITING = "aaaaaaaa-0000-0000-0000-000000000001"
FEES = "aaaaaaaa-0000-0000-0000-000000000002"
QUOTE = "Visiting hours are 16:00 to 18:00 every day."


@pytest.fixture(autouse=True)
def documents(backend: FakeBackend) -> None:
    backend.documents[VISITING] = ("Visiting rules", f"{QUOTE}\nTwo visitors\n per patient.")
    backend.documents[FEES] = ("Fees", "A consultation costs 500 rupees.\nपरामर्श शुल्क 500 रुपये है।")


def plain(text: str) -> Message:
    return Message(role="assistant", text=text)


def answer(quote: str = QUOTE, text: str = "From 16:00 to 18:00.", document: str = VISITING) -> Message:
    return calls(call("answer_from_document", document_id=document, quote=quote, answer=text))


class TestWithMockProvider:
    @pytest.fixture
    def llm(self) -> LlmProvider:
        return MockProvider()

    async def test_answers_with_the_source(self, caller: Caller, backend: FakeBackend) -> None:
        reply = await caller.say("What are the visiting hours?")
        assert reply["reply"] == QUOTE
        assert reply["source"] == {"title": "Visiting rules", "quote": QUOTE}
        assert reply["intent"] == "INFORMATION"
        assert not backend.callbacks

    async def test_answers_a_question_about_times_from_the_documents(
        self, caller: Caller, backend: FakeBackend
    ) -> None:
        backend.documents["aaaaaaaa-0000-0000-0000-000000000003"] = (
            "Opening hours",
            "The opening hours of the outpatient departments are 09:00 to 13:00.",
        )
        reply = await caller.say("What are the opening hours?")
        assert reply["source"]["title"] == "Opening hours"
        assert "09:00" in reply["reply"]
        assert not backend.callbacks

    async def test_answers_in_hindi(self, new_caller: Any) -> None:
        reply = await new_caller("hi").say("परामर्श शुल्क कितना है?")
        assert "500" in reply["reply"]
        assert reply["source"]["title"] == "Fees"

    @pytest.mark.parametrize(
        ("language", "question", "expected"),
        [
            ("en", "Is there parking?", "will call you back"),
            ("hi", "क्या पार्किंग है?", "वापस कॉल"),
            ("kn", "ಪಾರ್ಕಿಂಗ್ ಇದೆಯಾ?", "ಮರಳಿ ಕರೆ"),
            ("en", "Do you have a swimming pool?", "will call you back"),  # no known topic
        ],
    )
    async def test_unknown_becomes_a_callback(
        self, new_caller: Any, backend: FakeBackend, language: str, question: str, expected: str
    ) -> None:
        reply = await new_caller(language).say(question)
        assert expected in reply["reply"]
        assert reply["source"] is None
        assert not reply["handoff"]
        assert backend.callbacks == [question]

    async def test_without_documents_nothing_is_answered(self, caller: Caller, backend: FakeBackend) -> None:
        backend.documents.clear()
        assert "call you back" in (await caller.say("What are the visiting hours?"))["reply"]

    async def test_booking_goes_on_after_a_question(self, caller: Caller, backend: FakeBackend) -> None:
        await caller.say("I want to book an appointment")
        assert (await caller.say("What does a consultation cost?"))["source"]["title"] == "Fees"
        await caller.say("1")
        assert (await caller.say("my name is Ravi, 9123456789"))["awaitingConfirmation"]
        assert (await caller.say("yes"))["action"]["type"] == "BOOK"


class TestWithModelThatBreaksTheRules:
    @pytest.fixture
    def llm(self) -> Scripted:
        return Scripted()

    @pytest.mark.parametrize(
        ("question", "invented"),
        [
            ("What are the visiting hours?", "They are 10 to 12."),
            ("Do you take insurance?", "Yes, we accept all major insurers."),
            ("Is there parking?", "Yes, there is free parking behind the building."),
            ("Does the hospital have a chapel?", "Yes, on the ground floor."),
            ("Tell me about your canteen", "It serves vegetarian food."),
            ("When do you open?", "We open at nine."),
            ("फीस कितनी है?", "परामर्श मुफ़्त है।"),
            ("आप कब खुलता है", "सुबह नौ बजे।"),
            ("ಶುಲ್ಕ ಎಷ್ಟು?", "ಉಚಿತ."),
            ("bima chalega?", "Haan, sab chalta hai."),
            ("Thanks!", "By the way, a consultation is only 300 rupees."),
        ],
    )
    async def test_invented_answers_never_reach_the_caller(
        self, caller: Caller, llm: Scripted, backend: FakeBackend, question: str, invented: str
    ) -> None:
        llm.script = [plain(invented), plain(invented)]
        reply = await caller.say(question)
        assert "call you back" in reply["reply"]
        assert backend.callbacks == [question]
        assert "has not seen your last reply" in llm.seen[1][-1].text

    async def test_looking_up_doctors_doesnt_cover_other_facts(
        self, caller: Caller, llm: Scripted, backend: FakeBackend
    ) -> None:
        invented = plain("Dr. Rao charges little and insurance is fine.")
        llm.script = [calls(call("find_doctors")), invented, invented]
        assert "call you back" in (await caller.say("What does Dr. Rao charge? Fees?"))["reply"]

    async def test_reading_a_document_and_answering_without_source(
        self, caller: Caller, llm: Scripted, backend: FakeBackend
    ) -> None:
        read = calls(call("read_information", document_id=VISITING))
        llm.script = [read, plain("Visits are fine all day."), answer()]
        reply = await caller.say("My sister wants to come and see me")
        assert reply["reply"] == "From 16:00 to 18:00."
        assert reply["source"]["title"] == "Visiting rules"

    @pytest.mark.parametrize(
        ("bad", "expected"),
        [
            (answer(quote="Visiting hours are 10:00 to 20:00 every day."), "not in the document"),
            (answer(text="From 16:00 to 20:00."), "numbers that are not in the quote"),
            (answer(text="१६:०० से २०:०० तक"), "numbers that are not in the quote"),
            (answer(document=FEES), "not in the document"),
            (answer(document=DOCTOR), "Document not found"),
            (answer(quote="the"), "Invalid arguments"),
        ],
    )
    async def test_wrong_sources_are_refused(
        self, caller: Caller, llm: Scripted, bad: Message, expected: str
    ) -> None:
        llm.script = [bad, calls(call("request_callback", question="Visiting hours?"))]
        reply = await caller.say("What are the visiting hours?")
        assert "call you back" in reply["reply"]
        assert reply["source"] is None
        [result] = llm.seen[1][-1].tool_results
        assert result.is_error
        assert expected in result.content

    async def test_quote_may_differ_in_line_breaks_and_answer_in_digits(
        self, caller: Caller, llm: Scripted
    ) -> None:
        llm.script = [answer(quote="Two visitors per patient.", text="Two.")]
        assert (await caller.say("How many visitors?"))["source"]["quote"] == "Two visitors per patient."
        llm.script = [answer(text="१६:०० से १८:०० तक")]
        assert (await caller.say("Visiting hours?"))["reply"] == "१६:०० से १८:०० तक"

    async def test_no_promise_without_a_task(
        self, caller: Caller, llm: Scripted, backend: FakeBackend
    ) -> None:
        backend.faults["/callbacks"] = [httpx.Response(409, json={"detail": "Too many"})]
        llm.script = [calls(call("request_callback", question="Parking?"))]
        reply = await caller.say("Is there parking?")
        assert reply["handoff"]
        assert "call you back" not in reply["reply"]

    async def test_talk_about_appointments_is_not_held_back(self, caller: Caller, llm: Scripted) -> None:
        llm.script = [plain("Hello! How can I help?")]
        assert (await caller.say("Hello"))["reply"] == "Hello! How can I help?"
        slots = call("get_slots", doctor_id=DOCTOR, from_date="2027-01-05", to_date="2027-01-06")
        llm.script = [calls(slots), plain("On 5 January at 9:00, 10:00 or 11:00.")]
        assert "10:00" in (await caller.say("What are Dr. Rao's timings?"))["reply"]
        llm.script = [plain("May I have the patient's full name?")]
        assert "name" in (await caller.say("the second one"))["reply"]
