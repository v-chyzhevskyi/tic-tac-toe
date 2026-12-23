---
stage: data-model
slug: llm-players
date: "2026-12-23"
feature_size: "M"
route: "standard"
mode: brownfield
---

# Audit — data-model — llm-players

## Outcome

- **Written:** `docs/features/llm-players/data-model.md`, a delta on auto-play-game's model: the changed `Session` and `ConfirmedMove`, the new `MoveOrigin` and `LanguageModelName`, five new `ErrorReason` kinds, the two-limit slot counter, and test fixtures.
- **Staged migrations: none.** `docs/features/llm-players/migrations/` was not created. This is a valid outcome: the project has **no datastore and no migration tool** by decision (project ADR-0003, `architecture-map.md` `migration_tool: ""`, §Migrations "N/A"). The feature changes in-memory records, not a DB schema, so `implement` has nothing to promote.
- **Promote-time convention hint:** none applies. A durable store would come with its own migration tool and a new ADR.
- **Why this stage ran rather than being skipped:** the feature adds a value type (`MoveOrigin`) and fields (`Session.languageModelX/O`, `ConfirmedMove.origin`, the model-session counter). That is a change to the domain model, so `api` needs typed origins for its fields.

## Conventions derived (source → decision)

| Topic | Source | Decision |
|---|---|---|
| Store | project ADR-0003, architecture-map §Persistence | Unchanged: one `ConcurrentHashMap`, atomic `compute` per `Session` |
| Naming | auto-play-game data-model, Java conventions | Java records, camelCase. `languageModelX/O` mirror `strategyX/O` |
| PK / ids | CLAUDE.md §IDs | Unchanged. No new id |
| Audit fields | auto-play-game data-model (only the timestamps a requirement reads) | No new timestamp. `MoveOrigin.thinkingTime` is a measured duration, not an audit field |
| Delete strategy | auto-play-game ADR-0007 | Unchanged: hard delete by the retention sweep releases both slots |
| Constraints | architecture-map §Conventions | Invariants in compact constructors (`MoveOrigin` iff-rules, `Session.create` language model iff-rules). Concurrency invariant in one compare-and-set over both counters |
| Secrets | SAD §8 Secrets, ADR-0007 | The key is configuration only and never enters the model |

No divergence between the architecture and the repo.

## Aggregate roots

Inferred from SAD §5 without asking (the design is explicit): **Session** is the only aggregate touched. `MoveOrigin` is a value inside `ConfirmedMove`. `ProposedMove`, `ThinkingBudget`, `ModelOutcome`, `ModelPrompt` and `ModelProperties` are runtime state or configuration and are not stored.

## Design choices made at this stage (review these)

1. **`attempts` and `thinkingTime` are null for origin `STRATEGY`**, not 0. A random or rule-based move asks no model, so "0 attempts in 0 ms" would be a made-up measurement. `MODEL` and `FALLBACK` always have at least 1 attempt.
2. **`thinkingTime` is a `Duration` truncated to milliseconds**, with a hard cap of 10 s in the record. The configured, possibly lower cap is `ThinkingBudget`'s job. The wire unit is fixed at `api`.
3. **An attempt cut at the attempt limit gives `NO_ANSWER_IN_TIME`**, not `PROVIDER_TEMPORARILY_UNAVAILABLE`. That follows the ADR-0004 table ("or 'no answer in time' for a timeout") and AC-04's "no answer in time" wording.
4. **One `AtomicReference<Slots(running, model)>`** replaces the single `AtomicInteger`, so both slots are reserved in one compare-and-set, or neither (SAD §8 Concurrency). The port becomes `create(session, runningLimit, modelLimit)`.
5. **The running-session limit is checked before the model-session limit**, so the auto-play-game refusal is unchanged when both are full.
6. **The model strategy without a key is its own refusal** (`ModelUnavailableException`), not `session.unknown_strategy`. AC-13 needs the "no model provider key is configured" reason on every path.
7. **A retried confirmation keeps the first origin.** `record` stays a no-op for a known `(seq, cell)` (AC-12).
8. **New `ErrorReason` messages are capitalised with a full stop**, like the existing ones.

## Drift findings

Code read: `session-service/…/domain/Session.java`, `ConfirmedMove.java`, `ErrorReason.java`, `StrategyName.java`, `strategy/*`, `adapters/out/memory/InMemorySessionRepository.java`.

- **Code vs auto-play-game `data-model.md`: no drift.** Every field, nullability and invariant there matches the code.
- **Code vs this model:** the differences are the planned delta (the new fields, `MoveOrigin`, the new kinds, the two-slot counter), not drift. They are `tasks`/`implement` work, so no `_drift/` fix was proposed.
- **Correction to the earlier `api` run's note:** `Session` already stores `startedAt` and `endedAt`. Only `SessionDetailsDto` leaves them out, so the SAD §10 R-1 duration is an `api` exposure question (TBD below), not a model gap.

## Self-check (4 mandatory)

| Check | Result |
|---|---|
| Naming matches the repo | ✓ camelCase records, `languageModelX/O` parallel to `strategyX/O` |
| Down reversibility | ✓ N/A: no migrations. A restart clears everything (ADR-0003) |
| FK indexes | ✓ N/A: no FKs. `Session.gameId` stays a cross-service value with no integrity, as before |
| Convention adherence | ✓ No convention imposed or changed |

## Open `TBD`s for `api`

- `<!-- TBD (api): model strategy wire id, assumed "model" -->` (Session value types).
- `<!-- TBD (api): expose startedAt / endedAt in session details for SAD §10 R-1 -->` (`Session` table).
- The wire unit of `thinkingTime` (for example, integer milliseconds) and the wire spelling of `MoveOrigin.kind` and `FallbackReason`.

## Next stage

`/sdd:api llm-players`
