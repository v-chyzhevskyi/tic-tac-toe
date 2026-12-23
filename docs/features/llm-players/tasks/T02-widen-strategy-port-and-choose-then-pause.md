---
id: T02
title: "Widen the Strategy port to return a ProposedMove, and make the loop choose, then pause the remainder of the pace"
layer: "app"
deps: ["T01"]
blocks: ["T06", "T08"]
acs: ["AC-04", "AC-10", "AC-17"]
files_hint: ["session-service/src/main/java/com/tictactoe/session/domain/strategy/", "session-service/src/main/java/com/tictactoe/session/app/SimulationRunner.java", "session-service/src/test/java/com/tictactoe/session/domain/strategy/", "session-service/src/test/java/com/tictactoe/session/app/SimulationRunnerTest.java"]
owner: "candidate (take-home author)"
estimate: "M"
context_budget: "M"   # measured: 51 inlined lines
status: "todo"
---

<!-- Self-contained task: every quoted chunk carries a provenance signature (`<file> §<section>, <id>, verbatim|abridged`). The source always wins over this snapshot. To the executing agent: work from what is inlined; if a slice is insufficient, ambiguous or contradicts the code, open the named file and follow it. Do not invent the missing part. -->

# T02 — Widen the Strategy port to return a ProposedMove, and make the loop choose, then pause the remainder of the pace

## Place in the sequence

- **Blocked by:** T01 — MoveOrigin, error kinds, language models · **Blocks:** T06 — ModelStrategy, T08 — StrategyCatalog and CreateSession validation · **Wave:** 2.
- **Lane:** shares `SimulationRunner.java` with T01 and T08 — serialized. **Contract change folded in** (tasks step 5): the port change, both existing implementers and the one caller move together so the build stays green.

## Why (user story)

> **As a** hiring reviewer
> **I want** a language model's cell to be treated as a proposed move that the engine confirms or refuses exactly like any other strategy's, with no second chance after a refusal
> **So that** I can verify that adding a model did not create a second judge of the game
>
> — `spec.md §4, US-08, verbatim` · full text: [spec.md](../spec.md)

One code path for every strategy: a proposed move with its origin goes to the engine, a typed failure ends the session with its own reason, and thinking time counts against the pace.

## Inlined context

> **Chosen:** option 1 — Widen the port. `ProposedMove choose(Board board, Player me) throws InterruptedException`, where `ProposedMove` is the cell plus a `MoveOrigin`. A typed, unchecked `StrategyFailure` carries an `ErrorReason`. Every strategy goes through the same loop code.
> - random and rule-based return origin "strategy", so non-model sessions show the origin too (AC-04) with no special case.
> - The loop maps `StrategyFailure` to errored with its reason, so "the game engine is unavailable" can no longer be reported for a strategy fault (AC-10).
> - `InterruptedException` on the signature makes shutdown explicit: an interrupted wait ends the loop with no fallback and no engine call.
> - `Strategy`, `ProposedMove`, `MoveOrigin` and `StrategyFailure` stay in `domain` with no Spring imports.
>
> — `adr/0002, Decision outcome + Consequences, abridged` · full text: [ADR-0002](../adr/0002-widen-the-strategy-port-to-return-a-proposed-move-with-its-origin.md)

> **Hard rule:** The simulation loop handles every strategy the same way … No `instanceof` on the strategy kind appears in the loop.
>
> — `sad.md §4, strategic choice 2, abridged` · full text: [sad.md](../sad.md)

> Move 1 is still sent at once, with no pause, as today. For moves 2 onwards the pause before the move is sent is `max(0, pace − thinking time)` (AC-17). Every strategy now follows "choose, then pause the remainder". Random and rule-based choose in about no time, so their pace is the same as before.
>
> — `sad.md §4, strategic choice 3, verbatim (last bullet)` · full text: [sad.md](../sad.md)

> **Brownfield gotcha:** `SimulationRunner.run` today ends the session as "the game engine is unavailable" on any `RuntimeException`, so a fault in a strategy would read as an engine failure (breaks AC-10). Mitigation: the model strategy turns its own faults into `StrategyFailure("the model strategy failed")` (ADR-0002), the loop maps `StrategyFailure` before the generic catch, and a slice test injects a strategy fault.
>
> — `sad.md §11, brownfield gotcha row 1, abridged` · full text: [sad.md](../sad.md)

Current code (breakdown snapshot): the loop today does `pacer.pause(pace)` **before** `choose` for every move after the first, calls `strategyFor(session, player).choose(...)` returning a `Cell`, and records with `s.record(confirmation, clock.instant())` (T01 adds `MoveOrigin.strategy()` there).

**Fallback:** insufficient or contradicted by the code → read the named file in full
([spec.md](../spec.md) · [sad.md](../sad.md) · [data-model.md](../data-model.md) · [adr/](../adr/)) and follow it. Do not guess.

## Data delta

No DB changes. `ProposedMove` (cell + `MoveOrigin`) is runtime only: it lives from `choose` until the engine rules, then becomes a `ConfirmedMove` or is dropped.

— `data-model.md §Not part of the stored model, ProposedMove, abridged` · full text: [data-model.md](../data-model.md)

## API contract

Internal — no API surface.

## Acceptance criteria

### AC-04 — happy path: move origin (random and rule-based → "strategy")

> **Given** a demo viewer is following any session, with or without a model player
> **When** each move is confirmed
> **Then** the move log shows, next to the move number, player and cell, its move origin: "strategy" for random and rule-based moves; "model" for a cell the language model chose, with the attempts (1–3 by default) and the thinking time; or "fallback" for a fallback move, with the attempts used, the thinking time and one plain reason (no usable answer, no answer in time, or the model provider was temporarily unavailable). When attempts failed for different causes, the reason is the cause that ended the budget: "no answer in time" if the time ran out while an answer was still awaited, otherwise the cause of the last failed attempt
>
> — `spec.md §5, AC-04, verbatim` · full text: [spec.md](../spec.md)

### AC-10 — cross-context: provider failures are not engine failures

> **Given** a session with a model player ends as errored, or a model move falls back, because of the model provider
> **When** the demo viewer sees the reason live or after a reload, or a hiring reviewer reads the session's details
> **Then** the reason names the model provider and never the engine. An engine failure in the same session is still reported as an engine failure (auto-play-game AC-07, AC-07b, AC-09), and an unexpected fault in the model strategy is reported as a model-strategy fault, not as "the game engine is unavailable"
>
> — `spec.md §5, AC-10, verbatim` · full text: [spec.md](../spec.md)

### AC-17 — domain invariant: pace includes thinking time

> **Given** a session with a model player at the default pace
> **When** a model player's move takes thinking time
> **Then** the model player's language model is asked right after the previous move is confirmed (or right after the game starts, for the first move), and the "thinking" indicator shows from that moment. Once that move is chosen, the pause before it is sent to the engine is the pace minus the thinking time already spent on it, never less than zero. A model move is never followed by a full extra pace, and moves of the random and rule-based strategies keep the pace as before
>
> — `spec.md §5, AC-17, verbatim` · full text: [spec.md](../spec.md)

## Checklist

- [ ] `ProposedMove` record (cell, origin) and `StrategyFailure extends RuntimeException` carrying an `ErrorReason` — `domain/strategy/`
- [ ] `Strategy.choose` → `ProposedMove choose(Board, Player) throws InterruptedException` — `domain/strategy/Strategy.java`
- [ ] `RandomStrategy`, `RuleBasedStrategy` return `new ProposedMove(cell, MoveOrigin.strategy())`; update their tests
- [ ] Loop: note `askedAt = clock.instant()` right after the previous confirmation (or after the game is attached for move 1), call `choose`, then for `seq > 1` `pacer.pause(max(0, pace − (now − askedAt)))`, then submit; record with `proposed.origin()` — `app/SimulationRunner.java`
- [ ] Loop: `catch (StrategyFailure f)` → `end(sessionId, f.reason())` with no engine call, **before** the generic `RuntimeException` catch; `InterruptedException` keeps ending quietly
- [ ] `SimulationRunnerTest`: origin STRATEGY recorded; a fake strategy throwing `StrategyFailure(STRATEGY_FAILED)` errors the session with that reason and no submit; a fake strategy spending 1.5 s (MutableClock) with pace 2 s → pause 0.5 s; spending 3 s → pause 0; move 1 never paused

## Edge cases

| Case | Behaviour |
|---|---|
| strategy throws `StrategyFailure` | session errored with that reason; engine not called; reason is not `ENGINE_UNAVAILABLE` |
| strategy thread interrupted inside `choose` | loop stops; no engine call; no errored reason invented |
| thinking time ≥ pace | pause is zero, never negative |
| move 1 | no pause, as before |
| engine refuses a proposed move | ends errored exactly as before (engine kinds); strategy is not asked again for that `seq` |

## Definition of Done

- [ ] `RandomStrategyTest`, `RuleBasedStrategyTest`, `SimulationRunnerTest` pass, covering every edge-case row
- [ ] existing auto-play-game slice tests (`EngineFailureSliceTest`, `ConcurrencySliceTest`, …) still pass unchanged
- [ ] no `instanceof` on a strategy type in `SimulationRunner`
- [ ] every Hard Rule inlined above still holds
- [ ] `./gradlew spotlessCheck compileTestJava test` green
