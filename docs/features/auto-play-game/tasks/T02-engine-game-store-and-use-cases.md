---
id: T02
title: "Store games atomically and add the CreateGame, SubmitMove and GetGame use cases"
layer: "infra"
deps: ["T01"]
blocks: ["T03", "T15"]
acs: ["AC-09", "AC-14b"]
files_hint: ["engine-service/src/main/java/com/tictactoe/engine/app/", "engine-service/src/main/java/com/tictactoe/engine/adapters/out/memory/", "engine-service/src/main/java/com/tictactoe/engine/config/EngineConfig.java", "engine-service/src/test/java/com/tictactoe/engine/app/", "engine-service/src/test/java/com/tictactoe/engine/adapters/out/memory/"]
owner: "candidate (take-home author)"
estimate: "S"
context_budget: "M"   # 55 inlined lines
status: "todo"
---

<!-- Self-contained task: every quoted chunk carries a provenance signature (`<file> §<section>, <id>, verbatim|abridged`). The source always wins over this snapshot. To the executing agent: work from what is inlined; if a slice is insufficient, ambiguous or contradicts the code, open the named file and follow it. Do not invent the missing part. -->

# T02 — Store games atomically and add the CreateGame, SubmitMove and GetGame use cases

## Place in the sequence

- **Blocked by:** T01 — Implement the engine Game aggregate with sequenced, idempotent move checks · **Blocks:** T03 — Serve the engine game API with RFC 9457 Problem Details, T15 — Sweep expired sessions and games on offset retention timers in both services · **Wave:** 2 (after T01).
- **Lane:** shares `engine-service/src/main/java/com/tictactoe/engine/app/`, `engine-service/src/main/java/com/tictactoe/engine/config/EngineConfig.java`, `engine-service/src/test/java/com/tictactoe/engine/app/` with T15 — serialized.

## Why (user story)

> **As a** hiring reviewer
> **I want** a move retried after a timeout to land at most once and never to fail a healthy game
> **So that** I can trust the system over an unreliable network
>
> — `spec.md §4, US-06, verbatim` · full text: [spec.md](../spec.md)

The atomic per-game update that makes concurrent and retried submissions safe, and the "unknown game" outcome the session turns into "the game engine lost this game".

## Inlined context

> Unknown game → **404**. Because all of this happens in one `compute` per game, two simultaneous submissions of `N + 1` serialize: the identical one gets the same confirmation, and a different one is refused (AC-14b). Option 2 moves the "did my move land" judgment into the session and adds a round trip that can itself time out. Option 3 duplicates what `(gameId, seq)` already identifies uniquely.
>
> — `adr/0003-replay-the-original-confirmation-for-an-identical-move-retry.md Decision outcome, atomicity, verbatim` · full text: [0003-replay-the-original-confirmation-for-an-identical-move-retry.md](../adr/0003-replay-the-original-confirmation-for-an-identical-move-retry.md)

> **Constraints:** every submission runs the ADR-0003 ordered checks **inside one `compute(id, …)`**: unknown →
> identical retry → different cell under an applied `seq` → game over and `K > N` → `K > N + 1` → wrong player,
> occupied or off-board → append. Concurrent submissions of the same `seq` therefore serialize (AC-14b). Once
> `status != IN_PROGRESS`, no move is ever appended (AC-11).
>
> — `data-model.md §Entities, Game constraints, verbatim` · full text: [data-model.md](../data-model.md)

> ├── app/                 CreateGame, SubmitMove, GetGame, ExpireGames use cases; port GameRepository
> ├── adapters/in/web/     GameController + request/response DTOs; one @RestControllerAdvice → RFC 9457
> ├── adapters/out/memory/ InMemoryGameRepository (ConcurrentHashMap, compute per game)
> └── config/              EngineProperties (retention), Clock bean, retention schedule
>
> — `sad.md §5, engine app + adapters, verbatim` · full text: [sad.md](../sad.md)

> **Hard rule:**
> - **Persistence:** in-memory only, behind a repository port, with atomic `compute` per aggregate. No DB, no migrations (ADR-0003).
>
> — `CLAUDE.md §Conventions, Persistence, verbatim` · full text: [CLAUDE.md](../../../../CLAUDE.md)

> Both services inject a `java.time.Clock`. … `domain` and `app` never call `Thread.sleep` or `Instant.now()` directly.
>
> — `sad.md §8, Time and test seams, abridged` · full text: [sad.md](../sad.md)

**Fallback:** insufficient or contradicted by the code → read the named file in full
([spec.md](../spec.md) · [sad.md](../sad.md) · [data-model.md](../data-model.md) ·
[openapi.yaml](../contracts/openapi.yaml) · [events.md](../contracts/events.md) · [screens.md](../screens.md) · [adr/](../adr/)) and follow it. Do not guess.

## Data delta

No DB changes — in-memory map only.

| Index | Columns | Query it serves |
|---|---|---|
| `games` map key | `Game.id` | Engine: create, submit move K (Flow 6, the per-game atomic `compute`), get game (Flow 8, AC-15). Unknown key → 404 (AC-09) |
| `Game.appliedMoves` position | `seq - 1` | Engine: "is move K already applied, and with which cell?" for the identical-retry / conflict checks (Flow 6, Flow 7, AC-13, AC-14) |

— `data-model.md §Indexes, rows games map key + Game.appliedMoves, verbatim` · full text: [data-model.md](../data-model.md)

## API contract

Internal — no API surface (T03 exposes these use cases over HTTP).

## Acceptance criteria

### AC-09 (US-04) — cross-context

> **Given** a session is running and the engine no longer knows that session's game (for example, it restarted and lost its in-memory state)
> **When** the session submits its next move
> **Then** the session ends as errored and the demo viewer is told "the game engine lost this game" — not a generic "not found"
>
> — `spec.md §5, AC-09, verbatim` · full text: [spec.md](../spec.md)

### AC-14b (US-06) — domain invariant: concurrent submissions

> **Given** a game whose last confirmed move is N
> **When** two submissions of move N+1 arrive at the same time
> **Then** exactly one of them takes effect and the board holds exactly one mark for move N+1; if the two submissions are identical, the other receives the same confirmation, and if they differ, the other is refused under "each move number is accepted once and in order"
>
> — `spec.md §5, AC-14b, verbatim` · full text: [spec.md](../spec.md)

## Checklist

- [ ] `GameRepository` port: save new, find by id, and an atomic update by id that never inserts an absent key — `engine-service/src/main/java/com/tictactoe/engine/app/GameRepository.java`
- [ ] `InMemoryGameRepository` on `ConcurrentHashMap` (`compute` / `computeIfPresent`); an exception thrown inside leaves the entry unchanged — `engine-service/src/main/java/com/tictactoe/engine/adapters/out/memory/`
- [ ] Use cases `CreateGame` (`UUID.randomUUID()`, `Clock`), `SubmitMove` (runs `Game`'s submit inside the update), `GetGame` — `engine-service/src/main/java/com/tictactoe/engine/app/`
- [ ] `EngineConfig`: `Clock` bean (`Clock.systemUTC()`) and the use-case beans, constructor injection only — `engine-service/src/main/java/com/tictactoe/engine/config/EngineConfig.java`
- [ ] Unit tests: concurrency (two threads, `CountDownLatch`) and unknown id — `engine-service/src/test/java/com/tictactoe/engine/app/`, `engine-service/src/test/java/com/tictactoe/engine/adapters/out/memory/`

## Edge cases

| Case | Behaviour |
|---|---|
| Submit to an unknown game id | `GameNotFound`; the map gains no entry |
| Two identical submissions of N+1 at once | One applies; both return the same confirmation (AC-14b) |
| Two different submissions of N+1 at once | One applies; the other gets the sequence-conflict exception, board holds exactly one mark for N+1 |
| Rule exception inside the update | Entry unchanged (no partial append) |

## Definition of Done

- [ ] A unit test with two threads submitting move N+1 at once shows exactly one mark (identical → same confirmation, different → sequence conflict), and an unknown game id raises GameNotFound without creating an entry.
- [ ] `SubmitMoveTest` / `InMemoryGameRepositoryTest` pass, incl. the two-thread cases for identical and different submissions
- [ ] every Hard Rule inlined above still holds
- [ ] `./gradlew spotlessCheck` and `./gradlew build` clean
