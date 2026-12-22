"""Checks that what the assistant says about the hospital rests on something it looked up.

The model is told the rules, but these checks don't rely on it following them.
"""

import re
import unicodedata

from app.language import InformationTopic, information_topic, is_question
from app.llm.base import Message

INFORMATION_TOOLS = frozenset({"find_information", "read_information", "answer_from_document"})

_NUMBER = re.compile(r"\d+")
_TIME = re.compile(r"(?<!\d)(\d{1,2}):\d{2}")
# Numbered choices, and the emergency number.
_ALWAYS_ALLOWED = frozenset({"1", "2", "3", "112"})


def squeeze(text: str) -> str:
    return " ".join(unicodedata.normalize("NFC", text).split())


def numbers(text: str) -> set[str]:
    """In any script and without leading zeros: 09:00 in Devanagari digits is the same as 9:00."""
    return {str(int(found)) for found in _NUMBER.findall(text)}


def is_quoted(quote: str, document: str) -> bool:
    return squeeze(quote) in squeeze(document)


def problem_with(
    reply: str, asked: str, turn: list[Message], history: list[Message], system: str
) -> str | None:
    """Why a plain reply must not be sent, or None. `turn` is what happened since the caller wrote."""
    used = {result.name for message in turn for result in message.tool_results if not result.is_error}
    looked_up = used - INFORMATION_TOOLS
    topic = information_topic(asked)
    if used & INFORMATION_TOOLS and not looked_up:
        return "Information about the hospital was looked up but not given with answer_from_document."
    if topic is InformationTopic.HOSPITAL or (topic is InformationTopic.TIMES and not looked_up):
        return "This is a question about the hospital."
    if not looked_up and is_question(asked):
        return "This is a question, and nothing was looked up to answer it."
    if numbers(reply) - _known_numbers(history, system):
        return "The reply has numbers that no tool returned."
    return None


def _known_numbers(history: list[Message], system: str) -> set[str]:
    texts = [system]
    for message in history:
        if message.role == "user":
            texts.append(message.text)
        texts += [r.content for r in message.tool_results if r.name not in INFORMATION_TOOLS]
    known = set(_ALWAYS_ALLOWED)
    for text in texts:
        known |= numbers(text)
        # 14:30 may be said as 2:30
        known |= {str(int(hour) - 12) for hour in _TIME.findall(text) if int(hour) > 12}
    return known
