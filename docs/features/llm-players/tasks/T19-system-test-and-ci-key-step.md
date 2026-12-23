---
id: T19
title: "System-test a model-against-model game on both real jars against a loopback stub provider, and run the suite in CI with a dummy key set"
layer: "tests"
deps: ["T10", "T12", "T13"]
blocks: []
acs: ["AC-02", "AC-18"]
files_hint: ["system-tests/src/test/java/com/tictactoe/system/ModelGameSystemTest.java", "system-tests/src/test/java/com/tictactoe/system/ServiceProcess.java", ".github/workflows/ci.yml"]
owner: "candidate (take-home author)"
estimate: "S"
context_budget: "S"   # measured: 34 inlined lines
status: "todo"
---

<!-- Self-contained task: every quoted chunk carries a provenance signature (`<file> §<section>, <id>, verbatim|abridged`). The source always wins over this snapshot. To the executing agent: work from what is inlined; if a slice is insufficient, ambiguous or contradicts the code, open the named file and follow it. Do not invent the missing part. -->

# T19 — System test and CI dummy-key step

## Place in the sequence

- **Blocked by:** T10 — origin on the wire, T12 — wiring, T13 — `ServiceProcess` isolation · **Blocks:** — · **Wave:** 6; parallel with T14–T16.
- **Lane:** shares `ServiceProcess.java` with T13 — serialized by the dep.

## Why (user story)

> **As a** hiring reviewer
> **I want** every model failure (unusable answer, late answer, temporary and permanent provider failure) covered by tests that never contact the real provider
> **So that** I can check the containment in one sitting with only the test command
>
> — `spec.md §4, US-09, verbatim` · full text: [spec.md](../spec.md)

One game on the real processes, plus CI proof that a key in the environment changes nothing.

## Inlined context

> - **system:** `system-tests/`, both real jars plus a loopback stub provider.
> - The loopback guard in the shared test support (ADR-0007). CI runs with no key, and one CI step runs the suite with a dummy `MODEL_PROVIDER_KEY` set and expects identical results.
>
> — `sad.md §10, tiers + QG-4 How verify, abridged` · full text: [sad.md](../sad.md)

> `system-tests`' `ServiceProcess` removes `MODEL_PROVIDER_KEY` from the child process's environment and passes a loopback base URL.
>
> — `sad.md §8, Test isolation, abridged` · full text: [sad.md](../sad.md)

Note: to exercise the model path, the system test passes `--model.api-key=<sentinel>` and `--model.offered=test/model-a,test/model-b` as **arguments** (not the env var) to the session child process; the stub is a WireMock on loopback started by the test.

**Fallback:** insufficient or contradicted by the code → read `FullGameSystemTest`, `ServiceProcess`, [sad.md](../sad.md) §8/§10. Do not guess.

## Data delta

No DB changes.

## API contract

Exercised over HTTP: `GET /api/v1/strategies`, `POST /api/v1/sessions` (model vs model), `POST …/start`, `GET …/events`, `GET /api/v1/sessions/{id}`.

## Acceptance criteria

### AC-02 — happy path: model against model

> **Given** a model provider key is set, and a demo viewer has chosen the model strategy for both players, with a different offered language model for each
> **When** the demo viewer presses Start and the game is played out
> **Then** each player's moves are asked only of its own language model, and the game ends with a win or a draw shown as before
>
> — `spec.md §5, AC-02, verbatim` · full text: [spec.md](../spec.md)

### AC-18 — happy path: the tests never call the provider

> **Given** a clean checkout, with or without a model provider key set in the hiring reviewer's environment
> **When** the hiring reviewer runs the single documented test command
> **Then** every test passes, including tests for an unusable answer, a late answer, a temporary and a permanent provider failure, a missing key and the model-session limit. No test contacts the real model provider, and the results are the same whether or not a key is set
>
> — `spec.md §5, AC-18, verbatim` · full text: [spec.md](../spec.md)

## Checklist

- [ ] `ModelGameSystemTest`: stub answers a valid empty cell per request body's board (or a scripted sequence); model vs model with `test/model-a` / `test/model-b`; assert `finished`, every move has origin MODEL, and the stub journal shows X's requests only with model-a and O's only with model-b
- [ ] a no-key system check: `/strategies` reports unavailable, a random game finishes
- [ ] CI workflow: one extra step `MODEL_PROVIDER_KEY=dummy ./gradlew test` (or a matrix entry) — `.github/workflows/`

## Edge cases

| Case | Behaviour |
|---|---|
| reviewer's shell has a real key | child process never sees it (stripped); results unchanged |
| stub not reachable | test fails loudly, never falls through to the real host |

## Definition of Done

- [ ] `ModelGameSystemTest` passes locally with and without `MODEL_PROVIDER_KEY` exported
- [ ] CI runs both the no-key and the dummy-key test steps green
- [ ] `./gradlew spotlessCheck compileTestJava test` green
