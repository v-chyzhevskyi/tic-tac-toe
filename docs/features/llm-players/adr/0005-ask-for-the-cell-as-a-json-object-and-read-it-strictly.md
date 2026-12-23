---
status: Accepted
owner: "candidate (take-home author)"
reviewers: ["Tech Lead", "Security Lead"]
updated_at: "2026-12-23"
feature_size: "M"
ticket: "llm-players"
---

# 0005 — Ask for the cell as a JSON object and read it strictly

- **Status:** Accepted
- **Date:** 2026-12-23
- **Deciders:** candidate (take-home author), during the `design` Socratic walk

## Context

A move with origin "model" must always be exactly the cell the model named (AC-06). Nothing is guessed out of free text, and the only tidying is trimming leading and trailing whitespace and line breaks. An unusable answer is asked again with the reason it was unusable (AC-05). Small models often decorate a bare answer ("5.", "I'll take 5"). Together supports a JSON-schema `response_format` for some models, including both offered ones (§2).

## Decision drivers

- AC-05, AC-06: a strict, explainable reader, with a reason fed back into the next attempt.
- KPI (spec §7): ≥ 80% of the default model's moves have origin "model".
- §6.1 abuse case "injection through model output": only a checked cell is ever used.

## Considered options

1. **A strict JSON schema** `{"cell": integer, minimum 1, maximum 9}`, with no other property, sent as `response_format`, repeated in the prompt, and read strictly by our own code.
2. **One bare digit as text**, "answer with a single digit 1–9", accepted only if the trimmed answer matches `^[1-9]$`.

## Decision outcome

**Chosen:** option 1. The provider constrains the model to the form, which should cut decorated answers and so fallbacks, and the session still checks every answer itself (spec §1).

A pure `AnswerReader` in `domain` trims, then requires:
- exactly one JSON object, with exactly one property `cell`;
- an integer value (not a string, not `5.0`) in 1..9;
- that names an empty cell.

Each failure has its own reason, which goes into the next prompt: "not a JSON object with one integer cell", "cell 10 is off the board", "cell 5 is already taken". A code fence or a second property makes the answer unusable. The prompt numbers the cells 1–9 row by row; the session maps n to `Cell.ofIndex(n − 1)`.

**Amendment (2026-12-23, found at `ship`):** every request also sends `"reasoning": {"enabled": false}`. Against the live provider, `Qwen/Qwen3.5-9B` thinks by default. It wrote its reasoning into `content` ("Thinking Process: …"), the schema did not hold while it was thinking, and it used up all 64 `max_tokens` on that reasoning (`finish_reason: length`, `reasoning_tokens: 64`). So every attempt was unusable, and every model move fell back. With thinking off, the same model answers `{"cell": 9}` in 7 tokens and about 0.2 s, with `finish_reason: stop`. The stub provider in the tests always answered clean JSON, so the suite could not see this. Raising `max_tokens` was rejected: it would cost more per move and still eat into the thinking budget.

## Consequences

**Positive**
- The reader is a small pure function with one unit test per AC-06 case.
- The raw answer is used only inside the reader and never stored or logged (AC-16).

**Negative**
- Every offered language model has to accept `reasoning.enabled=false` (Together's switch for hybrid thinking models) as well as structured output. If a model rejects either with a 400, that is classified as unexpected and errors the session, which shows up at once in the first move.
- Every offered language model has to support structured output. A model without it may answer 400, which is classified as unexpected and errors the session (ADR-0004). The README says so next to the offered-list setting.

**Neutral**
- Switching to option 2 later changes only the request builder and the reader (hours).

## Links

- Spec: [[../spec.md]] AC-05, AC-06, §6.1 abuse cases, §7 KPI
- SAD: [[../sad.md]] §2, §4
- Related ADR: [[0004-classify-provider-failures-by-http-status-and-treat-anything-unlisted-as-unexpected]]
