---
status: Draft
owner: "candidate (take-home author)"
reviewers: ["Tech Lead", "Security Lead"]
updated_at: "2026-12-23"
feature_size: "M"
---

# Data model — llm-players

> **Store:** in-memory only, unchanged. `session-service` keeps its `Session` aggregates in the one
> `ConcurrentHashMap` of `InMemorySessionRepository` and updates each with an atomic `compute`
> (project [ADR-0003](../../adr/0003-in-memory-state.md), `architecture-map.md` §Persistence). There is
> **no database and no migration tool** (`migration_tool: ""`), so this feature stages **no `.up.sql` /
> `.down.sql`**. The tables below describe Java records and fields. Types are Java types, and "index"
> means a map key, a list position or a counter that serves a concrete query.
>
> **This is a delta** on [auto-play-game's data model](../auto-play-game/data-model.md). Everything not
> listed here stays as written there. `engine-service` is untouched (ADR-0001), so the `Game` aggregate
> does not change at all.
>
> **Conventions followed (unchanged):** `domain` records have no Spring imports; invariants live in compact
> constructors and aggregate methods; hard delete by the retention sweep; only the timestamps a requirement
> reads, from the injected `Clock`; ids from `UUID.randomUUID()` by the owning service; no shared code with
> the engine (project ADR-0002).

## ER diagram

New in this feature: **bold** in the entity notes below. Only the session side is drawn, because the engine side is unchanged.

```mermaid
erDiagram
    SESSION ||--o{ CONFIRMED_MOVE : "records, seq 1..9"
    CONFIRMED_MOVE ||--|| MOVE_ORIGIN : "carries exactly one"
    SESSION ||--o| ERROR_REASON : "holds iff ERRORED"
    SESSION }o..o| GAME : "refers to by gameId, cross-service, no FK"

    SESSION {
        uuid id PK
        string strategyX "random, rule-based or model"
        string strategyO "random, rule-based or model"
        string languageModelX "NEW: offered model iff strategyX is model, else null"
        string languageModelO "NEW: offered model iff strategyO is model, else null"
        enum state "CREATED, RUNNING, FINISHED, ERRORED"
        uuid gameId "null until the engine game exists"
        list confirmedMoves "ordered, index = seq - 1"
        board lastBoard "from the last confirmation"
        enum gameStatus "mirror of the engine"
        instant createdAt
        instant startedAt
        instant endedAt "retention clock"
    }
    CONFIRMED_MOVE {
        int seq PK "1..9, unique within its session"
        enum player
        cell cell
        instant confirmedAt
    }
    MOVE_ORIGIN {
        enum kind "NEW: STRATEGY, MODEL, FALLBACK"
        int attempts "NEW: null iff STRATEGY, else 1..3"
        duration thinkingTime "NEW: null iff STRATEGY, else 0..10 s, ms precision"
        enum fallbackReason "NEW: set iff FALLBACK"
    }
    ERROR_REASON {
        enum kind "plus 5 NEW provider and strategy kinds"
        string message "fixed plain wording"
        string rule "set iff RULE_REFUSED"
    }
    GAME {
        uuid id PK "engine-service, unchanged"
    }
```

## Entities

One aggregate root is touched: **Session** in `session-service`. `ConfirmedMove`, the new `MoveOrigin`
and `ErrorReason` are value objects inside it, never stored or looked up on their own. No new aggregate,
no new map and no new service-to-service link.

### Session aggregate — `Session` (`session-service/…/session/domain/`)

#### `Session` (aggregate root) — changed

Only the changed and new fields are listed. All other fields and their constraints are as in
auto-play-game.

| Field | Type | Constraints | Notes |
|---|---|---|---|
| `strategyX`, `strategyO` | `StrategyName` | not null, on the `StrategyCatalog` allow-list, immutable. **The allow-list now includes `model` only when a key is configured** | Validated before the session exists (auto-play-game AC-02, AC-13 here). Without a key, `model` is refused with "no model provider key is configured" (`ModelUnavailableException`), not as an unknown strategy, so the page and a crafted request get the same reason (AC-13) |
| **`languageModelX`** | `LanguageModelName` | not null **iff** `strategyX` is `model`. When set, it is in the operator's offered list. Immutable | Checked before the session exists: missing or not offered → `LanguageModelNotOfferedException` with the offered list (AC-03); set for a non-model strategy → `LanguageModelNotAllowedException` (AC-03). Never replaced by the default outside the page (AC-03). The only model the provider is ever asked to use for X (AC-15) |
| **`languageModelO`** | `LanguageModelName` | same as `languageModelX`, for `strategyO` | In model against model each player keeps its own model (AC-02) |
| `confirmedMoves` | `List<ConfirmedMove>` | as before (0..9, entry `i` has `seq == i + 1`, append-only, only from an engine confirmation). **Each entry now carries a `MoveOrigin`** | `record(confirmation, origin, confirmedAt)` appends with the origin in the same atomic `compute`. Recording an already-recorded `seq` with the same cell is still a no-op and **keeps the first origin**, so a retried confirmation shows its origin once (AC-12, ADR-0006) |
| `error` | `ErrorReason` | not null **iff** `state == ERRORED`, as before. **Five new kinds** (below) | A `StrategyFailure` ends the session with its reason (ADR-0002) |
| `startedAt`, `endedAt` | `Instant` | unchanged | Already stored. The R-1 duration (SAD §10) is read from them. Whether the session details expose them is decided at `api` <!-- TBD (api): expose startedAt / endedAt in session details for SAD §10 R-1 --> |

**Derived, not stored:**
- `hasModelPlayer()`: `strategyX` or `strategyO` is `model`. Decides whether the session takes a model-session slot (AC-14).
- `languageModelOf(player)`: `languageModelX` or `languageModelO`. Used by the loop to resolve the mover's strategy, so each player is asked only of its own model (AC-02).

**Aggregate root:** root.
**Access patterns:** unchanged (get by id, replay after `Last-Event-ID`, the retention sweep). New: the model-session limit, a check-and-reserve on create (see Indexes).
**Constraints:** the `languageModel*` iff-rules are enforced twice: in `CreateSession` before the session exists (typed exceptions → 422), and in `Session.create` as an `IllegalArgumentException`, so no code path can build an inconsistent session.

#### `ConfirmedMove` (value, inside `Session`) — changed

| Field | Type | Constraints | Notes |
|---|---|---|---|
| `seq`, `player`, `cell`, `confirmedAt` | unchanged | unchanged | |
| **`origin`** | `MoveOrigin` | not null, on **every** move of every session | random and rule-based moves carry `STRATEGY` (AC-04), so no move ever lacks an origin (AC-12) |

**Aggregate root:** `Session`.

#### `MoveOrigin` (value, inside `ConfirmedMove`) — new

Where a confirmed move's cell came from (AC-04, ADR-0002, ADR-0006). Built by the strategy as part of its
`ProposedMove`, before the engine is asked, and stored unchanged once the engine confirms the move.

| Field | Type | Constraints | Notes |
|---|---|---|---|
| `kind` | enum `STRATEGY`, `MODEL`, `FALLBACK` | not null | `STRATEGY`: random or rule-based. `MODEL`: the cell the language model named, after `AnswerReader` accepted it (AC-06). `FALLBACK`: a random empty cell the model strategy picked itself (AC-07) |
| `attempts` | `Integer` | null **iff** `kind == STRATEGY`. Otherwise 1..3 (the hard cap; the configured attempts may be lower) | For `MODEL`, the attempt that produced the usable answer. For `FALLBACK`, the attempts used, at least 1, because the first attempt starts as soon as the move is asked |
| `thinkingTime` | `Duration` | null **iff** `kind == STRATEGY`. Otherwise 0..10 s, truncated to milliseconds | From the moment the move was asked (right after the previous confirmed move, or after the game was created for move 1) until the usable answer or the fallback move (AC-17). Never above the thinking budget (AC-07). The 10 s check in the constructor is the hard cap; `ThinkingBudget` enforces the configured, possibly lower value |
| `fallbackReason` | enum `NO_USABLE_ANSWER`, `NO_ANSWER_IN_TIME`, `PROVIDER_TEMPORARILY_UNAVAILABLE` | not null **iff** `kind == FALLBACK` | One plain reason (AC-04): `NO_ANSWER_IN_TIME` if the deadline passed while an answer was awaited, else the cause of the last failed attempt (an unusable answer → `NO_USABLE_ANSWER`; a temporary failure → `PROVIDER_TEMPORARILY_UNAVAILABLE`; an attempt cut at the attempt limit → `NO_ANSWER_IN_TIME`). Plain wording per value: "no usable answer", "no answer in time", "the model provider was temporarily unavailable" |

**Factories:** `MoveOrigin.strategy()`, `MoveOrigin.model(attempts, thinkingTime)`, `MoveOrigin.fallback(attempts, thinkingTime, reason)`. The compact constructor rejects every other combination.
**Never stored here:** the raw answer, the prompt, the reason a single attempt was unusable, and any provider text (AC-16, ADR-0005). They exist only inside `ModelStrategy` for the length of one move.

#### `ErrorReason` (value, inside `Session`) — five new kinds

The existing three kinds are unchanged. `rule` stays null for every new kind (it is set only for
`RULE_REFUSED`). Every message is a fixed English string owned by the session. None quotes the provider
(AC-16), and none names the engine (AC-10).

| `kind` | Cause | `message` |
|---|---|---|
| `ENGINE_UNAVAILABLE`, `GAME_LOST`, `RULE_REFUSED` | unchanged (auto-play-game). Also for a model's or fallback move the engine refuses or cannot take (AC-11) | unchanged |
| **`PROVIDER_KEY_REFUSED`** | provider 401 (AC-09, ADR-0004) | "The model provider refused the key." |
| **`PROVIDER_CREDIT_EXHAUSTED`** | provider 402 (AC-09) | "The model provider credit is exhausted." |
| **`PROVIDER_MODEL_UNAVAILABLE`** | provider 403 or 404 (AC-09) | "The chosen language model is not available to this key." |
| **`PROVIDER_FAILED`** | any other status, or a 200 body that is not a chat completion (AC-10b) | "The model provider failed unexpectedly." |
| **`STRATEGY_FAILED`** | an unexpected fault in the model strategy's own code (AC-10, AC-10b) | "The model strategy failed." |

The capitalisation and full stop follow the existing messages ("The game engine is unavailable."). The
SAD and spec quote them in lower case, inside running text.

#### Session value types — changed and new

| Type | Shape | Constraints |
|---|---|---|
| `StrategyName` | record `(String value)`, unchanged | Catalog keys are now `random`, `rule-based` and, only with a key, `model`. The wire id is fixed at `api` <!-- TBD (api): model strategy wire id, assumed "model" --> |
| **`LanguageModelName`** | record `(String value)` | Not null and not blank. On its own it is just a name; membership in the offered list is checked by `StrategyCatalog` against `ModelProperties` (configuration, not data). Holds the provider's model id verbatim, for example `Qwen/Qwen3.5-9B`, so it is case-sensitive and may contain `/`, `.` and `-` |
| **`MoveOrigin`**, **`MoveOrigin.Kind`**, **`FallbackReason`** | as above | as above |
| `ErrorReason.Kind` | enum, + 5 values | as above |

**Not part of the stored model** (runtime state or configuration, gone when a move or the process ends):
- `ProposedMove` (cell + `MoveOrigin`): lives from `choose` until the engine rules, then becomes a `ConfirmedMove` or is dropped (ADR-0002).
- `ThinkingBudget`: the deadline, the attempts used and the cause of the last failure for **one** move (ADR-0003), like `RetryBudget`.
- `ModelOutcome`, `ModelPrompt` and the raw answer: one attempt's input and result (ADR-0004, ADR-0005).
- `ModelProperties`, holding the `ApiKey` (redacted, ADR-0007), the offered list with its default, and the limits: configuration read once at start-up and validated there (SAD §2, §8). **The key is never part of a session, a move or an error reason.**

## Indexes

No new map, key or list index. Each row below is a structure that serves a concrete query from a SAD §6 flow.

| Index | Columns | Query it serves |
|---|---|---|
| `sessions` map key | `Session.id` | Unchanged. Details now include each player's language model and each move's origin (Flow 5) |
| `Session.confirmedMoves` position | `seq - 1` | Unchanged. The replay after `Last-Event-ID` now carries each move's origin with no extra lookup (Flow 5, AC-12). Recording move K once also keeps its first origin (Flow 5 retried-confirmation `opt`) |
| **slot counters** (in `InMemorySessionRepository`): replaces the single active-slot `AtomicInteger` with one `AtomicReference<Slots>`, where `Slots` is a record `(int running, int model)` | `running` = sessions in `CREATED` or `RUNNING` (as before); `model` = those of them with `hasModelPlayer()` | "Is the running-session limit (100) or the model-session limit (≤ 5) reached?" as **one** compare-and-set on create, so both slots are reserved or neither (Flow 1 limit branch, Flow 4, AC-14, SAD §8 Concurrency). A non-model create checks and reserves `running` only. Released exactly once, both together, inside the same `computeIfPresent` that ends the session, or when the retention sweep removes a never-started session |

**Why one `AtomicReference<Slots>` and not two `AtomicInteger`s:** with two counters, a create that reserved the running slot and then found the model limit full has to give the running slot back. In between, another create can see 100 and be refused when it should not. One compare-and-set over both values has no such window and needs no lock. The repository port becomes `create(session, runningLimit, modelLimit)`.

**Which refusal wins when both limits are full:** the running-session limit is checked first, so its existing refusal ("Too many games are running") is unchanged. The model-session refusal appears only when the running slots are free and the model slots are not (AC-14: "a Start without a model player is not affected by this limit").

**Considered and rejected:** a count of model sessions computed by scanning the map on each create. It would be correct under the per-entry `compute`, but not atomic with the reservation, which is exactly the race the counter exists to prevent.

## Test fixtures

Plain Java builders in `session-service/src/test/java/…/domain/` (no Spring, per the unit tier). This model holds no personal data and never holds the key (spec §6.1), so there is nothing to anonymize. Language model names in fixtures are placeholders: `test/model-a`, `test/model-b`. The real offered ids appear only in `application.yml`.

- `SessionFixtures.created(strategyX, strategyO, Clock)`: unchanged, both language models null.
- **`SessionFixtures.createdWithModels(strategyX, languageModelX, strategyO, languageModelO, Clock)`**: a session with a language model per model player, built through `Session.create` so the iff-rules apply.
- `SessionFixtures.withConfirmedMoves(int n)`: **now records each move with `MoveOrigin.strategy()`** by default. Add an overload taking a `MoveOrigin...` per move.
- **`MoveOriginFixtures`**: `strategy()`, `model(int attempts, long thinkingMillis)`, `fallback(int attempts, long thinkingMillis, FallbackReason)`, plus `worstCase()` = `fallback(3, 10_000, NO_ANSWER_IN_TIME)`.
- **`ErrorReasonFixtures`**: one per new kind, for the `errored` event and details tests.
- `MutableClock` (unchanged, test-only): drives `ThinkingBudget` and the thinking time with no real waiting (spec §6 measurement).
