---
stage: data-model
slug: auto-play-game
date: "2026-12-22"
feature_size: "M"
route: "standard"
mode: greenfield
---

# Audit — data-model — auto-play-game

## Outcome

- **Written:** `docs/features/auto-play-game/data-model.md` (ER diagram, the 2 aggregates with their value
  objects, indexes, test fixtures).
- **Staged migrations: none.** `docs/features/auto-play-game/migrations/` was not created. This is a valid
  outcome, not a failure: the project has **no datastore and no migration tool** by decision
  (project ADR-0003, `architecture-map.md` front matter `migration_tool: ""` and §Migrations "N/A").
  The feature adds new in-memory aggregates (`Game`, `Session`), not a DB schema, so there is nothing for
  `implement` to promote.
- **Promote-time convention hint:** none applies. If a durable store is ever introduced, it comes with its
  own migration tool and a new ADR (ADR-0003 Consequences). This document's tables then become the
  starting point for its first migration.

## Conventions derived (source → decision)

| Topic | Source | Decision |
|---|---|---|
| Store | ADR-0003, architecture-map §Datastores | `ConcurrentHashMap` per service behind a repository port, atomic `compute` per aggregate |
| Naming | architecture-map §Package layout, Java conventions | Java records, camelCase fields. Diagram entity names in UPPER_SNAKE only for Mermaid |
| PK / ids | CLAUDE.md §IDs, SAD §8 ID strategy | `UUID.randomUUID()` by the owning service. Moves keyed `(gameId, seq)` as list position `seq - 1` |
| Audit fields | spec §6 Retention + live delay, ADR-0007, SAD §8 | Only the timestamps a requirement reads: `createdAt` / `lastActivityAt` / `appliedAt` (engine), `createdAt` / `startedAt` / `endedAt` / `confirmedAt` (session). No generic `updatedAt` |
| Delete strategy | ADR-0007, AC-16 | Hard delete by the retention sweep. No soft delete, which would let an expired id be told apart from an unknown one |
| Constraints | architecture-map §Conventions (domain = pure Java rules) | Invariants in record compact constructors and aggregate methods. Concurrency invariants inside `compute` |

No divergence between the architecture and the repo: the repo is a fresh scaffold whose `domain/` and
`adapters/out/memory/` packages hold only `package-info.java`.

## Aggregate roots

Inferred from SAD §5 without asking (the design is explicit): **Game** (engine-service) and **Session**
(session-service). `AppliedMove`, `MoveConfirmation`, `ConfirmedMove` and `ErrorReason` are value objects
inside their roots. `Session.gameId → Game.id` crosses a process boundary and is deliberately **not** a
foreign key (AC-09 game lost, SAD §11 orphan games).

## Design choices made at this stage (review these)

1. **Engine board and status are derived, not stored.** `Game` stores only `appliedMoves`. Board, status,
   winner and winning line come from the last move's stored `MoveConfirmation`. One source of truth, and
   the original confirmation for an identical retry (AC-13) is already there.
2. **A replayed identical retry does not bump `Game.lastActivityAt`.** Nothing was applied. This keeps the
   ADR-0007 arithmetic (engine TTL ≥ session TTL + 5 min) measured from the last real move.
3. **The running-session limit is an `AtomicInteger` active-slot counter**, reserved on create and
   released exactly once inside the `compute` that ends a session or removes a never-started one. It
   replaces a scan of the map on every Start (AC-03, SAD §8 Concurrency).
4. **No secondary index for the retention sweeps.** A full scan every 60 s over at most about 12.6k
   entries is cheap. An extra index would need to stay consistent under `compute`. This answers the SAD
   §6 "Flagged for data-model" item about `ended-at` / `last-activity`.
5. **`ErrorReason` carries `kind`, `message` and, for refusals, the engine's `rule`**, so a reconnect
   repeats the same reason (AC-06) and the page can name the broken rule (AC-07b).

## Self-check (4 mandatory, adapted to the in-memory store)

| Check | Result |
|---|---|
| Naming matches the repo's convention | ✅ Java records/camelCase in `domain/` packages, per the architecture map |
| Down reversibility | ✅ N/A: no migration was written, so there is no `.up` that needs a `.down` |
| FK indexes | ✅ The only cross-aggregate reference, `Session.gameId`, is never used to look anything up in the session. The engine looks games up by its own key, so no extra index is needed |
| Convention adherence | ✅ UUIDs by the owner, `compute` per aggregate, hard delete by the sweep, no DB, no shared code between services |

## Drift detection

Run against the actual domain layer: `engine-service/…/engine/domain/` and
`session-service/…/session/domain/` contain only `package-info.java`. **No drift**, because there are no
fields to compare yet. No `_drift/` fixes proposed. Re-run `/sdd:data-model auto-play-game --drift-only`
after `implement` to compare the records against this document.

## Validation

- `erDiagram` render-checked with `@mermaid-js/mermaid-cli` (via `npx`): it parses and renders.

## Open items (`<!-- TBD -->`, all owned by the `api` stage)

- The wire encoding of a cell (row/col vs index 0..8).
- The engine's Problem `type` URIs, one per broken rule (stored as `ErrorReason.rule`).
- The strategy wire ids (`random`, `rule-based` are the working names).

## Next stage

`/sdd:api auto-play-game`. The feature adds new endpoints (engine: create game, submit move, get game.
Session: create, start, details, SSE stream), so `api`'s N/A condition (no contract change) does not hold
and no skip is offered.
