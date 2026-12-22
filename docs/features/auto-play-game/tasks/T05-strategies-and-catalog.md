---
id: T05
title: "Implement the random and rule-based strategies and the strategy catalog"
layer: "domain"
deps: ["T04"]
blocks: ["T08", "T10"]
acs: ["AC-01", "AC-02"]
files_hint: ["session-service/src/main/java/com/tictactoe/session/domain/strategy/", "session-service/src/main/java/com/tictactoe/session/domain/UnknownStrategyException.java", "session-service/src/test/java/com/tictactoe/session/domain/strategy/"]
owner: "candidate (take-home author)"
estimate: "S"
context_budget: "S"   # 39 inlined lines
status: "todo"
---

<!-- Self-contained task: every quoted chunk carries a provenance signature (`<file> §<section>, <id>, verbatim|abridged`). The source always wins over this snapshot. To the executing agent: work from what is inlined; if a slice is insufficient, ambiguous or contradicts the code, open the named file and follow it. Do not invent the missing part. -->

# T05 — Implement the random and rule-based strategies and the strategy catalog

## Place in the sequence

- **Blocked by:** T04 — Model the Session aggregate and its simulation-state machine · **Blocks:** T08 — Create, start and fetch sessions with an atomic running-session limit, T10 — Run each session's game on a virtual thread: create, choose, submit, record, pace · **Wave:** 2 (after T04).
- **Lane:** own lane.

## Why (user story)

> **As a** demo viewer
> **I want** to choose a strategy for each player and press Start
> **So that** a new session plays a whole game on its own, without any input from me
>
> — `spec.md §4, US-01, verbatim` · full text: [spec.md](../spec.md)

The two strategies a demo viewer can pick per player, and the allow-list that refuses anything else before a session exists.

## Inlined context

> - Rule-based strategy priority: **win → block → take centre → take a corner → any empty cell**.
> - Random strategy: a uniformly random empty cell.
>
> — `sad.md §2, Pinned product parameters, verbatim` · full text: [sad.md](../sad.md)

> | The rule-based strategy repeats the "three in a row" line check in the session, which could drift from the engine's rules | Low | The session uses it only to *choose* a cell. Every outcome comes from the engine's confirmation (§5, AC-12). Strategy unit tests cover win / block / centre / corner / any | candidate (take-home author) |
>
> — `sad.md §11, rule-based drift risk, verbatim` · full text: [sad.md](../sad.md)

> The session also injects … a seedable `Random` (random strategy, backoff jitter).
>
> — `sad.md §8, Time and test seams, abridged` · full text: [sad.md](../sad.md)

**Fallback:** insufficient or contradicted by the code → read the named file in full
([spec.md](../spec.md) · [sad.md](../sad.md) · [data-model.md](../data-model.md) ·
[openapi.yaml](../contracts/openapi.yaml) · [events.md](../contracts/events.md) · [screens.md](../screens.md) · [adr/](../adr/)) and follow it. Do not guess.

## Data delta

No DB changes. `StrategyName` — record `(String value)`; must be a key of `StrategyCatalog` (code, not data): `random`, `rule-based`.

— `data-model.md §Session value types, StrategyName, abridged` (wire ids from `contracts/openapi.yaml` `StrategyId`) · full text: [data-model.md](../data-model.md)

## API contract

Internal — no API surface (T13 serves the catalog as `GET /api/v1/strategies` → `{strategies: [random, rule-based]}`).

## Acceptance criteria

### AC-01 (US-01) — happy path

> **Given** a demo viewer on the game page has chosen the rule-based strategy for X and the random strategy for O
> **When** the demo viewer presses Start
> **Then** the system creates a new session with those strategies and starts its simulation straight away (creating a session and starting its simulation are two distinct steps; Start performs both), the page starts following that session without waiting for the game to finish, and, at the default pace, the first confirmed move appears within 2 seconds
>
> — `spec.md §5, AC-01, verbatim` · full text: [spec.md](../spec.md)

### AC-02 (US-01) — error

> **Given** a demo viewer asks to start a session with a strategy that is not one of the offered strategies
> **When** the demo viewer presses Start
> **Then** the system creates no session and tells the demo viewer which strategies are available
>
> — `spec.md §5, AC-02, verbatim` · full text: [spec.md](../spec.md)

## Checklist

- [ ] `Strategy` interface: choose a cell from the last confirmed board for the player to move — `session-service/src/main/java/com/tictactoe/session/domain/strategy/Strategy.java`
- [ ] `RandomStrategy` (injected `Random`), `RuleBasedStrategy` (win → block → centre → corner → any) — `session-service/src/main/java/com/tictactoe/session/domain/strategy/`
- [ ] `StrategyCatalog`: ordered names, resolve by exact name or throw `UnknownStrategyException` carrying the offered list — `session-service/src/main/java/com/tictactoe/session/domain/strategy/StrategyCatalog.java`, `session-service/src/main/java/com/tictactoe/session/domain/UnknownStrategyException.java`
- [ ] Unit tests — `session-service/src/test/java/com/tictactoe/session/domain/strategy/`

## Edge cases

| Case | Behaviour |
|---|---|
| Name `Random`, ` random`, empty string, null | Unknown strategy (exact match only); exception lists `random, rule-based` |
| Both a win and a block available | Win first |
| Several cells tie within one priority | Deterministic pick (first in row-major order) so rule-based vs rule-based is reproducible |
| Board full | Never asked — the engine has already declared a result; guard with `IllegalStateException` |

## Definition of Done

- [ ] Strategy unit tests cover each rule-based priority (win, block, centre, corner, any), a seeded random strategy only picks empty cells, and the catalog refuses any name outside random / rule-based with the offered list.
- [ ] `RuleBasedStrategyTest`, `RandomStrategyTest`, `StrategyCatalogTest` pass
- [ ] every Hard Rule inlined above still holds
- [ ] `./gradlew spotlessCheck` and `./gradlew build` clean
