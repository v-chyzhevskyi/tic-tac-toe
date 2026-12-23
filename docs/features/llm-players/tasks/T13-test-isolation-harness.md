---
id: T13
title: "Keep every test off the real provider: stub provider in slice support, explicit model.* properties, loopback guard, blocked host, stripped env"
layer: "tests"
deps: ["T05"]
blocks: ["T14", "T15", "T16", "T19"]
acs: ["AC-18"]
files_hint: ["session-service/src/test/java/com/tictactoe/session/slice/SliceTestSupport.java", "session-service/src/test/java/com/tictactoe/session/slice/StubProvider.java", "session-service/src/test/resources/", "session-service/build.gradle.kts", "system-tests/build.gradle.kts", "system-tests/src/test/java/com/tictactoe/system/ServiceProcess.java", "system-tests/src/test/resources/"]
owner: "candidate (take-home author)"
estimate: "M"
context_budget: "S"   # measured: 29 inlined lines
status: "todo"
---

<!-- Self-contained task: every quoted chunk carries a provenance signature (`<file> §<section>, <id>, verbatim|abridged`). The source always wins over this snapshot. To the executing agent: work from what is inlined; if a slice is insufficient, ambiguous or contradicts the code, open the named file and follow it. Do not invent the missing part. -->

# T13 — Test isolation harness

## Place in the sequence

- **Blocked by:** T05 — the `model.*` properties exist · **Blocks:** T14, T15, T16 — slice tests, T19 — system test · **Wave:** 2 (can run long before the strategy exists).
- **Lane:** own lane (`SliceTestSupport.java` is touched only here).

## Why (user story)

> **As a** hiring reviewer
> **I want** every model failure (unusable answer, late answer, temporary and permanent provider failure) covered by tests that never contact the real provider
> **So that** I can check the containment in one sitting with only the test command
>
> — `spec.md §4, US-09, verbatim` · full text: [spec.md](../spec.md)

The harness every later test stands on, so a reviewer's own key can never change a result or cost money.

## Inlined context

> Every test context sets `model.api-key` explicitly (the sentinel or empty) and `model.base-url` to a loopback WireMock. A `MODEL_PROVIDER_KEY` in the reviewer's environment therefore never changes a result. `system-tests`' `ServiceProcess` removes `MODEL_PROVIDER_KEY` from the child process's environment and passes a loopback base URL. The real provider host is also blocked: the Gradle `test` tasks, and the child JVMs that `ServiceProcess` starts, run with `-Djdk.net.hosts.file` pointing at a test-only hosts file that maps `api.together.ai` to an unroutable address (built into JDK 18+, no new dependency), so even a hard-coded URL cannot reach it. A guard in the shared test support also fails any test whose provider base URL is not loopback.
>
> — `sad.md §8, Test isolation, verbatim` · full text: [sad.md](../sad.md)

> **Brownfield gotcha:** … `SliceTestSupport` stubs only the engine. Mitigation: `tasks` items … add a provider WireMock plus the loopback guard to the shared slice support (ADR-0007).
>
> — `sad.md §11, brownfield gotcha row 2, abridged` · full text: [sad.md](../sad.md)

> Test isolation: 0 calls to the real provider from the test suite, regardless of the environment; the full suite stays ≤ 3 min. Measurement: test harness blocks the real provider address; CI duration.
>
> — `spec.md §6, Test isolation, verbatim` · full text: [spec.md](../spec.md)

**Fallback:** insufficient or contradicted by the code → read [ADR-0007](../adr/0007-hold-the-key-in-a-redacting-value-type-and-keep-every-test-off-the-real-provider.md) and the current `SliceTestSupport` / `ServiceProcess`. Do not guess.

## Data delta

No DB changes.

## API contract

Internal — no API surface. `StubProvider` mimics `POST /v1/chat/completions` (answer with content, status N, fixed delay, connection fault) for the slice tests.

## Acceptance criteria

### AC-18 — happy path: the tests never call the provider

> **Given** a clean checkout, with or without a model provider key set in the hiring reviewer's environment
> **When** the hiring reviewer runs the single documented test command
> **Then** every test passes, including tests for an unusable answer, a late answer, a temporary and a permanent provider failure, a missing key and the model-session limit. No test contacts the real model provider, and the results are the same whether or not a key is set
>
> — `spec.md §5, AC-18, verbatim` · full text: [spec.md](../spec.md)

## Checklist

- [ ] `src/test/resources/test-hosts` mapping `api.together.ai` (and `www.api.together.ai`) to an unroutable address — both modules
- [ ] `tasks.withType<Test> { systemProperty("jdk.net.hosts.file", …) }` in `session-service/build.gradle.kts` and `system-tests/build.gradle.kts`
- [ ] `StubProvider` (WireMock) with helpers: `answers(String...)`, `status(int)`, `delay(Duration)`, `fault()`, `requests()` — `slice/StubProvider.java`
- [ ] `SliceTestSupport`: start the stub, register `model.base-url` (loopback) and `model.api-key` explicitly (sentinel by default, or empty for no-key tests); a guard that fails if `model.base-url` host is not loopback
- [ ] `ServiceProcess`: remove `MODEL_PROVIDER_KEY` from the child env, pass `--model.base-url=<loopback>` and `-Djdk.net.hosts.file=…`
- [ ] one guard test: a test context with `model.base-url=https://api.together.ai` fails fast; a plain `InetAddress.getByName("api.together.ai")` in a test JVM resolves to the unroutable address

## Edge cases

| Case | Behaviour |
|---|---|
| reviewer has `MODEL_PROVIDER_KEY` exported | ignored by every test context and child process |
| a test forgets to set `model.base-url` | the guard fails it, never reaches the network |
| hard-coded real URL anywhere | resolves to the unroutable address; fails at once |

## Definition of Done

- [ ] the guard test passes and the existing suite is still green with and without `MODEL_PROVIDER_KEY=dummy` exported
- [ ] `./gradlew build` duration stays ≤ 3 min locally
- [ ] `./gradlew spotlessCheck compileTestJava test` green
