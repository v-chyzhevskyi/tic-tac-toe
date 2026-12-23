---
id: T16
title: "Slice-test the sentinel-key search over every output, offered-only provider requests, and identical origins on replay"
layer: "tests"
deps: ["T10", "T11", "T12", "T13"]
blocks: []
acs: ["AC-12", "AC-15", "AC-16"]
files_hint: ["session-service/src/test/java/com/tictactoe/session/slice/KeyConfidentialitySliceTest.java", "session-service/src/test/java/com/tictactoe/session/slice/OriginReplaySliceTest.java"]
owner: "candidate (take-home author)"
estimate: "M"
context_budget: "M"   # measured: 44 inlined lines
status: "todo"
---

<!-- Self-contained task: every quoted chunk carries a provenance signature (`<file> §<section>, <id>, verbatim|abridged`). The source always wins over this snapshot. To the executing agent: work from what is inlined; if a slice is insufficient, ambiguous or contradicts the code, open the named file and follow it. Do not invent the missing part. -->

# T16 — Slice tests: key confidentiality, offered-only, replay

## Place in the sequence

- **Blocked by:** T10 — origin on the wire, T11 — create API, T12 — wiring, T13 — harness · **Blocks:** — · **Wave:** 6; parallel with T14, T15, T19.
- **Lane:** own lane.

## Why (user story)

> **As a** hiring reviewer
> **I want** the model provider key, and any text the provider returns, to never appear on the page, in session details, in move events or in logs
> **So that** I can trust that the system handles a secret correctly
>
> — `spec.md §4, US-07, verbatim` · full text: [spec.md](../spec.md)

The single assertion a reviewer can read as the whole confidentiality guarantee, plus the reload guarantee.

## Inlined context

> Key confidentiality: 0 occurrences of the key, whole or in part, in logs, events, session details or the page; "in part" means any 4 or more consecutive characters of the key. Measurement: test runs a full model game with a generated sentinel key whose characters cannot collide with normal output (UUIDs, log text), and searches every captured output for any 4-character run of it.
>
> — `spec.md §6, Key confidentiality, verbatim` · full text: [spec.md](../spec.md)

> - It runs as a slice test (captured log appender, SSE stream, details JSON, Problem bodies), including one game errored by a 401 and one with a fallback.
> - AC-15: a slice test with a crafted create request naming an unoffered model asserts a 422 and zero stubbed calls. The stub's request journal after every model test shows only offered model names.
> - Slice reconnect test with `Last-Event-ID`: replayed moves carry identical origins. A retried confirmation records one origin.
>
> — `sad.md §10, QG-2/QG-3 How verify, abridged` · full text: [sad.md](../sad.md)

> **Hard rule:** the stub's error body may contain provider-looking text; that text must not appear in any output either (raw answer and provider error text are never shown, AC-16).
>
> — `sad.md §8, Untrusted provider output, abridged` · full text: [sad.md](../sad.md)

Sentinel suggestion: a key built from characters absent from UUIDs and log text, e.g. `"ZQXJ" + random from [QXZJVKW]` of length ≥ 24; the search checks every 4-char window.

**Fallback:** insufficient or contradicted by the code → read [ADR-0007](../adr/0007-hold-the-key-in-a-redacting-value-type-and-keep-every-test-off-the-real-provider.md), [sad.md](../sad.md) §10. Do not guess.

## Data delta

No DB changes.

## API contract

Exercised: `POST /api/v1/sessions` (incl. a crafted unoffered model → `422 session.language_model_not_offered`), `GET …/events` with and without `Last-Event-ID`, `GET /api/v1/sessions/{id}`, every Problem body produced in the run.

## Acceptance criteria

### AC-12 — cross-context: the move origin survives a reload

> **Given** a session, with or without a model player, has confirmed moves 1 to N
> **When** a demo viewer reloads the page or opens the session's link in another tab, or a hiring reviewer asks for the session's details
> **Then** every confirmed move shows the same move origin, attempts and thinking time as were shown live, with no move missing its origin. A move whose confirmation was retried after a timeout shows its origin once
>
> — `spec.md §5, AC-12, verbatim` · full text: [spec.md](../spec.md)

### AC-15 — authorization: only offered models reach the provider

> **Given** the operator offers a list of language models
> **When** any session is created, through the page or otherwise
> **Then** the model provider is only ever asked to use a language model from that list, and no request can make the system call a model that the operator did not offer (AC-03)
>
> — `spec.md §5, AC-15, verbatim` · full text: [spec.md](../spec.md)

### AC-16 — authorization: the key and provider text stay private

> **Given** a model provider key is set, and sessions with model players have run, including ones that fell back or errored because of the provider
> **When** anyone looks at the game page, a move event, a session's details, an error reason or the service logs
> **Then** the key does not appear anywhere, not even in part. The language model's raw answer and the provider's own error text are not shown either: every reason the demo viewer or reviewer sees is the system's own plain wording
>
> — `spec.md §5, AC-16, verbatim` · full text: [spec.md](../spec.md)

## Checklist

- [ ] `KeyConfidentialitySliceTest`: sentinel key; capture logs (Logback list appender at root), all SSE frames, details JSON, Problem bodies, `/strategies`, and the served `index.html`; run (a) a full model game with one fallback, (b) a game errored by 401 whose stub body contains `"PROVIDER-SECRET-TEXT"` and an answer stub containing `"RAW-ANSWER-TEXT"`; assert no 4-char window of the key and neither marker string in any output
- [ ] also assert the stub received the key in `Authorization` (proves the sentinel was actually used)
- [ ] AC-15 test: crafted unoffered model → 422, stub journal empty; after every model test, journal `model` values ⊆ offered list
- [ ] `OriginReplaySliceTest`: live origins vs a second subscription from scratch vs `Last-Event-ID: 2` vs details — identical; stub engine times out once then replays the original confirmation → one move, one origin

## Edge cases

| Case | Behaviour |
|---|---|
| start-up failure message with the sentinel key | covered by T05's unit test; here only runtime outputs |
| errored session after reload | same `errored` reason, provider-named |
| identical engine retry | origin recorded once, event replayed once |

## Definition of Done

- [ ] both test classes pass; the sentinel search covers logs, events, details, Problems and the page
- [ ] `./gradlew spotlessCheck compileTestJava test` green
