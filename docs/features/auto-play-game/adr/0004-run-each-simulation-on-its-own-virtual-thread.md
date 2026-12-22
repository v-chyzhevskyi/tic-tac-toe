---
status: Accepted
owner: "candidate (take-home author)"
reviewers: ["Tech Lead"]
updated_at: "2026-12-22"
feature_size: "M"
ticket: "auto-play-game"
---

# 0004 — Run each simulation on its own virtual thread

- **Status:** Accepted
- **Date:** 2026-12-22
- **Deciders:** candidate (take-home author), during the `design` Socratic walk

## Context

Start must create a session and start its simulation without waiting for the game (Start p95 ≤ 300 ms). The game itself then plays up to 9 moves at a pace of about 1 s, and each engine call may wait up to 1 s and be retried for up to 5 s. Up to 100 sessions can be created or running at once. The session service runs Spring MVC with virtual threads already enabled (§2).

## Decision drivers

- Spec §6: Start p95 ≤ 300 ms, game ≤ 15 s at the default pace, ≤ 100 created-or-running sessions.
- AC-07c: Start succeeds and the simulation starts even while the engine is unreachable.
- §1 quality goal 4: the reviewer reads the code. The game loop should read like the game.
- Testability: pace, retry and retention are checked "with a controlled clock" (spec §6).

## Considered options

1. **One virtual thread per running session, running a plain blocking loop.**
2. **A scheduled executor that runs each move as a separate scheduled task**, keeping the loop position and retry state in the session as an explicit state machine.

## Decision outcome

**Chosen:** option 1. Start atomically moves the session from `created` to `running` (refusing any other state, AC-18), then hands the session to a virtual-thread executor and returns. The loop:

1. Create the game in the engine, under the retry budget (ADR-0005). The game is created **lazily, inside the loop**, so Start never waits for the engine, and an unreachable engine ends the session as errored only after the budget is spent (AC-07c).
2. For `seq` = 1, 2, …: ask the player's strategy for a cell, given the board from the last engine confirmation. Submit the move under the retry budget. On confirmation, record the move and publish it (ADR-0006). If the engine reports won or draw, finish. Otherwise wait for the pace interval (move 1 is played immediately).
3. On a refusal, a lost game or a spent budget, end the session as errored with a plain-language reason and stop. A strategy is never asked again under the same `seq` (AC-07b).

Waiting goes through an injected `Pacer` and all time reads go through an injected `Clock`, so tests run the loop without real sleeps. Option 2 spreads one game across callbacks and turns retry into state. With virtual threads, blocking costs almost nothing, so that complexity buys nothing here.

## Consequences

**Positive**
- The loop reads top to bottom like the game's rules. Retry and pace are ordinary method calls.
- 100 sleeping virtual threads cost almost nothing, and no thread pool needs sizing.

**Negative**
- Tests need the `Pacer` / `Clock` seams. Without them the loop is slow to test.
- On shutdown, running loops are interrupted and their sessions are lost. This is consistent with in-memory state (project ADR-0003).

**Neutral**
- Moving to option 2 later would touch only `session/app`, but it would mean rewriting the loop and its tests (more than 3 days).

## Links

- Spec: [[../spec.md]] AC-01, AC-04, AC-07c, AC-12, AC-18, §6 Game duration, Start responsiveness, Concurrency
- SAD: [[../sad.md]] §4, §6
- Related ADR: [[0005-retry-engine-calls-within-a-5s-per-move-deadline]], [[0006-replay-confirmed-moves-on-every-sse-subscription]]
