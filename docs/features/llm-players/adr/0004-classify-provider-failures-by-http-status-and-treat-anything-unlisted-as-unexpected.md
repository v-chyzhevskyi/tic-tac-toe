---
status: Accepted
owner: "candidate (take-home author)"
reviewers: ["Tech Lead", "Security Lead"]
updated_at: "2026-12-23"
feature_size: "M"
ticket: "llm-players"
---

# 0004 — Classify provider failures by HTTP status, and treat anything unlisted as unexpected

- **Status:** Accepted
- **Date:** 2026-12-23
- **Deciders:** candidate (take-home author), during the `design` Socratic walk

## Context

Every provider answer must lead to exactly one of four outcomes:
- an answer for the reader to judge;
- a temporary failure, which uses one attempt (AC-08);
- a permanent refusal, which ends the session as errored and names which one (AC-09);
- an unexpected failure, which also ends it as errored (AC-10b).

Spec §6 requires 100% of the classes to be classified "as listed in design". Spec §1 notes that a status alone may not be enough, because a rate limit and exhausted credit can share one. Together AI's documentation (read 2026-12-23) gives them distinct statuses: 429 for rate limiting, 402 for the credit cut-off. Its error body has `type` and `code` fields, but their values for 401, 402 and 429 are not documented.

## Decision drivers

- Quality goal 1: a refused key must never quietly turn the game into random against random. An unknown answer must never be guessed into a retry.
- AC-16: the provider's own text never reaches the page, events, details or logs.
- Spec §6 Failure classification: one test per class.

## Considered options

1. **By HTTP status only.**
   - Temporary: no connection, attempt timed out, 429, 500, 503, 504, 524, 529.
   - Permanent: 401 key refused, 402 credit exhausted, 403 / 404 model not available to this key.
   - Unexpected: everything else, including 400, 413, an unknown status, and a 200 that is not a chat completion.
2. **By HTTP status refined by `error.type` / `error.code`**, as spec §1 suggests in general.

## Decision outcome

**Chosen:** option 1. The statuses Together documents are distinct for every class this feature needs, so the extra fields add nothing. Their values are undocumented, so matching on them would mean guessing, and the tests would then pin our guesses and not the real API. The adapter returns one sealed `ModelOutcome` (Answer / Temporary / Permanent / Unexpected), as `EngineClient` does with `EngineOutcome`. It never reads `message`, `type` or `code`.

| Provider result | Class | Reason shown (system's own words) |
|---|---|---|
| 200 with a chat completion holding one message (also empty, cut off, or refusing to play) | Answer → `AnswerReader` (ADR-0005) | — |
| No connection, attempt timed out, 429, 500, 503, 504, 524, 529 | Temporary (one attempt) | as a fallback reason: "the model provider was temporarily unavailable", or "no answer in time" for a timeout |
| 401 | Permanent | "the model provider refused the key" |
| 402 | Permanent | "the model provider credit is exhausted" |
| 403, 404 | Permanent | "the chosen language model is not available to this key" |
| Any other status, or a 200 body that is not a chat completion | Unexpected | "the model provider failed unexpectedly" |
| An exception in our own model-strategy code | Model-strategy fault | "the model strategy failed" |

## Consequences

**Positive**
- Each row is one WireMock stub and one slice test (spec §6 Failure classification, AC-18).
- An unlisted answer ends the session honestly instead of wasting the budget or posing as the model's move.
- The provider's text is never parsed, so it cannot leak.

**Negative**
- A 404 also means a wrong base URL. Because the base URL is operator configuration, the viewer would then read "model not available". The README documents it.
- If Together starts sharing a status between two classes, the table has to change.

**Neutral**
- The table lives in one adapter method and one `ErrorReason` factory per reason, so a change stays in `session-service`.

## Links

- Spec: [[../spec.md]] §1 (model provider documentation), AC-08, AC-09, AC-10, AC-10b, AC-16, §6 Failure classification
- SAD: [[../sad.md]] §2, §4, §8
- Related ADR: [[0003-bound-each-model-move-by-one-deadline-and-cut-the-call-in-flight-at-it]], [[0005-ask-for-the-cell-as-a-json-object-and-read-it-strictly]]
