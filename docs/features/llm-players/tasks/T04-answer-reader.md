---
id: T04
title: "Implement the strict AnswerReader: {\"cell\": 1..9} naming an empty cell, or an unusable reason"
layer: "domain"
deps: []
blocks: ["T06"]
acs: ["AC-05", "AC-06"]
files_hint: ["session-service/src/main/java/com/tictactoe/session/domain/AnswerReader.java", "session-service/src/test/java/com/tictactoe/session/domain/AnswerReaderTest.java"]
owner: "candidate (take-home author)"
estimate: "S"
context_budget: "M"   # measured: 41 inlined lines
status: "todo"
---

<!-- Self-contained task: every quoted chunk carries a provenance signature (`<file> §<section>, <id>, verbatim|abridged`). The source always wins over this snapshot. To the executing agent: work from what is inlined; if a slice is insufficient, ambiguous or contradicts the code, open the named file and follow it. Do not invent the missing part. -->

# T04 — Implement the strict AnswerReader

## Place in the sequence

- **Blocked by:** — · **Blocks:** T06 — ModelStrategy · **Wave:** 1 (depends only on the existing `Board` / `Cell`).
- **Lane:** own lane.

## Why (user story)

> **As a** demo viewer
> **I want** an unusable or late answer to be asked again within the thinking budget, and then replaced by a fallback move
> **So that** the game still reaches a win or a draw at a predictable pace
>
> — `spec.md §4, US-03, verbatim` · full text: [spec.md](../spec.md)

Decides, without guessing, whether one raw answer names exactly one empty cell, and says why not.

## Inlined context

> A pure `AnswerReader` in `domain` trims, then requires:
> - exactly one JSON object, with exactly one property `cell`;
> - an integer value (not a string, not `5.0`) in 1..9;
> - that names an empty cell.
>
> Each failure has its own reason, which goes into the next prompt: "not a JSON object with one integer cell", "cell 10 is off the board", "cell 5 is already taken". A code fence or a second property makes the answer unusable. The prompt numbers the cells 1–9 row by row; the session maps n to `Cell.ofIndex(n − 1)`.
>
> — `adr/0005, Decision outcome, verbatim` · full text: [ADR-0005](../adr/0005-ask-for-the-cell-as-a-json-object-and-read-it-strictly.md)

> **Hard rule:** The raw answer exists only inside `AnswerReader` and is dropped after the check (ADR-0005). Only a checked cell and the system's own reason wording leave the strategy.
>
> — `sad.md §8, Untrusted provider output, abridged` · full text: [sad.md](../sad.md)

> **Hard rule:** `domain` … pure Java records/enums/rules. No Spring imports.
>
> — `CLAUDE.md, Package layout, abridged`

Parsing note: `domain` may not use Spring; check whether Jackson is on `session-service`'s compile classpath (it is, via Spring Web). If importing `com.fasterxml.jackson` into `domain` breaks `AdaptersLayeringTest` or the "domain depends on nothing" rule, write a tiny strict hand parser for this one shape instead — the accepted grammar is small (`{`, ws, `"cell"`, ws, `:`, ws, integer, ws, `}`).

**Fallback:** insufficient or contradicted by the code → read [adr/0005](../adr/0005-ask-for-the-cell-as-a-json-object-and-read-it-strictly.md) and `AdaptersLayeringTest`. Do not guess.

## Data delta

No DB changes.

## API contract

Internal — no API surface.

## Acceptance criteria

### AC-05 — error: an unusable answer is asked again (reader part: the reason)

> **Given** a model player's language model answers with an occupied cell, a cell outside the board, or anything that does not name exactly one cell
> **When** the model strategy receives that answer within the thinking budget
> **Then** it asks the language model again, telling it why the answer was unusable. A later usable answer within the budget becomes the move, with origin "model" and the attempts it took. The engine is not asked about the unusable answers, and the demo viewer sees no error
>
> — `spec.md §5, AC-05, verbatim` · full text: [spec.md](../spec.md)

### AC-06 — domain invariant: only an unambiguous answer counts

> **Given** a language model answers with text that mentions more than one cell, or names a cell in a form other than the one it was asked to use
> **When** the model strategy reads the answer
> **Then** the answer is unusable (AC-05). The strategy never picks a cell out of free text by guessing, so a move with origin "model" is always exactly the cell the model named. The only tidying before the check is removing leading and trailing whitespace and line breaks; any other extra character (a full stop, a word) makes the answer unusable
>
> — `spec.md §5, AC-06, verbatim` · full text: [spec.md](../spec.md)

## Checklist

- [ ] `AnswerReader.read(String raw, Board board)` → sealed result `Usable(Cell)` | `Unusable(String reason)` — `domain/AnswerReader.java`
- [ ] trim leading/trailing whitespace and line breaks only; strict shape; integer 1..9; `Cell.ofIndex(n − 1)` must be empty
- [ ] `AnswerReaderTest`: one case per row below (parameterized)

## Edge cases

| Case | Behaviour |
|---|---|
| `"  {\"cell\": 5}\n"` on empty board | `Usable(centre)` |
| `{"cell": 5}.`, `I'll take 5`, `5` | `Unusable("not a JSON object with one integer cell")` |
| ```` ```json {"cell":5} ``` ```` (code fence) | unusable |
| `{"cell": 5, "why": "x"}` (second property) | unusable |
| `{"cell": "5"}`, `{"cell": 5.0}` | unusable |
| `{"cell": 10}`, `{"cell": 0}` | `Unusable("cell 10 is off the board")` / cell 0 likewise |
| `{"cell": 5}` with 5 taken | `Unusable("cell 5 is already taken")` |
| empty string, `null`, a refusal to play | unusable (an answer, not a provider failure) |
| two cells mentioned in prose | unusable; never guessed |

## Definition of Done

- [ ] `AnswerReaderTest` passes every edge-case row
- [ ] the reason strings are the system's own; the raw text never appears in a reason
- [ ] `domain` still depends on nothing (`AdaptersLayeringTest` green)
- [ ] `./gradlew spotlessCheck compileTestJava test` green
