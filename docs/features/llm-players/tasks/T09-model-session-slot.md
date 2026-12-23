---
id: T09
title: "Reserve and release the model-session slot atomically with the running-session slot"
layer: "infra"
deps: ["T01", "T05"]
blocks: ["T11", "T12"]
acs: ["AC-14"]
files_hint: ["session-service/src/main/java/com/tictactoe/session/adapters/out/memory/InMemorySessionRepository.java", "session-service/src/main/java/com/tictactoe/session/app/SessionRepository.java", "session-service/src/main/java/com/tictactoe/session/app/CreateSession.java", "session-service/src/main/java/com/tictactoe/session/domain/ModelSessionLimitReachedException.java", "session-service/src/test/java/com/tictactoe/session/adapters/out/memory/InMemorySessionRepositoryTest.java", "session-service/src/test/java/com/tictactoe/session/app/CreateSessionTest.java"]
owner: "candidate (take-home author)"
estimate: "S"
context_budget: "S"   # measured: 31 inlined lines
status: "todo"
---

<!-- Self-contained task: every quoted chunk carries a provenance signature (`<file> §<section>, <id>, verbatim|abridged`). The source always wins over this snapshot. To the executing agent: work from what is inlined; if a slice is insufficient, ambiguous or contradicts the code, open the named file and follow it. Do not invent the missing part. -->

# T09 — Reserve and release the model-session slot atomically

## Place in the sequence

- **Blocked by:** T01 — `Session.hasModelPlayer()`; T05 — `model.session-limit` · **Blocks:** T11 — create web API, T12 — wiring · **Wave:** 2.
- **Lane:** shares `CreateSession.java` / `CreateSessionTest.java` with T08 — serialized. **Contract change folded in:** `SessionRepository.create` signature changes with its one implementer and one caller in this task.

## Why (user story)

> **As a** hiring reviewer
> **I want** only the offered language models to be usable, and the number of sessions with a model player running at once to be capped
> **So that** I can see that a paid dependency cannot be driven into unbounded cost
>
> — `spec.md §4, US-06, verbatim` · full text: [spec.md](../spec.md)

The spend cap's second half: at most 5 model sessions at once, with no race.

## Inlined context

> **slot counters** (in `InMemorySessionRepository`): replaces the single active-slot `AtomicInteger` with one `AtomicReference<Slots>`, where `Slots` is a record `(int running, int model)`. `running` = sessions in `CREATED` or `RUNNING`; `model` = those of them with `hasModelPlayer()`. "Is the running-session limit (100) or the model-session limit (≤ 5) reached?" as **one** compare-and-set on create, so both slots are reserved or neither. A non-model create checks and reserves `running` only. Released exactly once, both together, inside the same `computeIfPresent` that ends the session, or when the retention sweep removes a never-started session.
> The repository port becomes `create(session, runningLimit, modelLimit)`.
> **Which refusal wins when both limits are full:** the running-session limit is checked first, so its existing refusal ("Too many games are running") is unchanged.
>
> — `data-model.md §Indexes, slot counters, abridged` · full text: [data-model.md](../data-model.md)

> Model-session limit: ≤ 5 sessions with a model player created or running at once. The operator may lower it (1–5, default 5) but never raise it … It sits within the running-session limit of 100. Measurement: slice test: the 6th Start with a model player is refused.
>
> — `spec.md §6, Model-session limit, abridged` · full text: [spec.md](../spec.md)

**Fallback:** insufficient or contradicted by the code → read [data-model.md](../data-model.md) §Indexes and the current `InMemorySessionRepository`. Do not guess.

## Data delta

| Structure | Shape | Change |
|---|---|---|
| active-slot counter in `InMemorySessionRepository` | `AtomicInteger` → `AtomicReference<Slots(int running, int model)>` | altered |

— `data-model.md §Indexes, abridged` · full text: [data-model.md](../data-model.md)

## API contract

Internal (T11 maps the exception to `422 session.model_limit_reached`, detail "Too many games with a language model are running. Try again shortly.").

## Acceptance criteria

### AC-14 — domain invariant: model-session limit

> **Given** the number of sessions with at least one model player that are created or running has reached the model-session limit (5 by default; the operator may lower it to 1–4 but never raise it)
> **When** a demo viewer presses Start with a model player
> **Then** no session is created, and the demo viewer is told that too many games with a language model are running and to try again shortly. A Start without a model player is not affected by this limit (only by the running-session limit, auto-play-game AC-03)
>
> — `spec.md §5, AC-14, verbatim` · full text: [spec.md](../spec.md)

## Checklist

- [ ] `ModelSessionLimitReachedException` — `domain/`
- [ ] `SessionRepository.create(Session, int runningLimit, int modelLimit)` — `app/SessionRepository.java`
- [ ] `Slots` record + CAS loop; release both on end and on retention removal of a never-started session — `adapters/out/memory/InMemorySessionRepository.java`
- [ ] `CreateSession` passes `modelProperties.sessionLimit()`
- [ ] `InMemorySessionRepositoryTest`: rows below, including a concurrent test (e.g. 20 threads creating model sessions → exactly 5 succeed)

## Edge cases

| Case | Behaviour |
|---|---|
| 5 model sessions created, 6th model create | `ModelSessionLimitReachedException`; nothing stored; running count unchanged |
| 5 model sessions, a random-only create | succeeds |
| running = 100 and model = 5 | running-limit refusal wins (existing message) |
| model session finishes / errors | both counts decremented exactly once |
| never-started model session expired by retention | both slots released |
| model-session limit configured 1 | the 2nd model create refused |

## Definition of Done

- [ ] `InMemorySessionRepositoryTest` + `CreateSessionTest` cover every row and pass, including the concurrent case
- [ ] existing `SessionLimitSliceTest` still green
- [ ] `./gradlew spotlessCheck compileTestJava test` green
