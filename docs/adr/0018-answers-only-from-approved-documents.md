# ADR-0018: Answers about the hospital only from approved documents

- **Status:** Accepted
- **Date:** 2026-12-22

## Context

Patients ask about timings, visiting rules and fees. A language model answers such questions fluently
even if it doesn't know, and a wrong fee or visiting time is worse than none. A prompt that forbids it
helps, but can't be relied on.

## Decision

Hospital admins enter short texts (`knowledge` module, up to 8,000 characters each, 100 per hospital).
The model gets the list of titles and reads whole documents: at this size no search index or embedding
service is needed, and nothing relevant is cut off.

The AI service, not the model, decides what reaches the caller (`app/grounding.py`):

1. A fact about the hospital can be sent only with the tool `answer_from_document`. The quoted passage has
   to be in the document word for word, and every number in the answer has to be in the quote. The caller
   sees the title and the quote with the answer.
2. A plain reply is withheld if the caller asked about the hospital (word lists in three languages), if
   they asked any question and nothing was looked up, if documents were read but not cited, or if it has
   numbers that came from no tool.
3. The model gets one chance to correct itself. Then, or if it finds no source, the caller hears a fixed
   text in their language: a person will call back. Staff get a task with the question and the verified
   number. The promise is made only after the task is saved; if that fails, staff take over the conversation.

Documents are plain text, entered by hand or filled in from a `.txt` or `.md` file. PDF and Word files are
not read: the extracted text needs a person's check anyway, and parsers for untrusted files are a risk.

## Consequences

- What remains possible: a translation or paraphrase that twists the quote without using a number, a quote
  that doesn't fit the question, and a made-up remark without a number in a turn that looked up doctors or
  appointments. The visible quote lets the patient notice the first two.
- Some harmless questions end in a call back ("Will it rain?"). That is the safe side.
- The word lists have to be reviewed by native speakers, like the ones for emergencies.
- Callback tasks hold the question and the number. Closed ones are deleted with the hospital's transcripts.
