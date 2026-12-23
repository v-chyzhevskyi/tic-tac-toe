---
id: T05
title: "Add ModelProperties with a redacting ApiKey, validated bounds and the model.* block in application.yml"
layer: "wiring"
deps: []
blocks: ["T07", "T08", "T09", "T13"]
acs: ["AC-13", "AC-16"]
files_hint: ["session-service/src/main/java/com/tictactoe/session/config/ModelProperties.java", "session-service/src/main/java/com/tictactoe/session/adapters/out/model/ApiKey.java", "session-service/src/main/resources/application.yml", "session-service/src/test/java/com/tictactoe/session/config/ModelPropertiesTest.java"]
owner: "candidate (take-home author)"
estimate: "S"
context_budget: "M"   # measured: 43 inlined lines
status: "todo"
---

<!-- Self-contained task: every quoted chunk carries a provenance signature (`<file> §<section>, <id>, verbatim|abridged`). The source always wins over this snapshot. To the executing agent: work from what is inlined; if a slice is insufficient, ambiguous or contradicts the code, open the named file and follow it. Do not invent the missing part. -->

# T05 — Add ModelProperties with a redacting ApiKey

## Place in the sequence

- **Blocked by:** — · **Blocks:** T07 — Together adapter, T08 — catalog + create validation, T09 — model-session slot, T13 — test isolation · **Wave:** 1.
- **Lane:** shares `adapters/out/model/` with T07 (`ApiKey.java`) — serialized by the dep.

## Why (user story)

> **As an** operator
> **I want** to set my own model provider key and the offered list of language models, with one default, in the system's configuration
> **So that** I decide which paid language models the page may use, and my key is used only where I put it
>
> — `spec.md §4, US-10, verbatim` · full text: [spec.md](../spec.md)

The one place the key and the limits enter the system, made impossible to print by accident.

## Inlined context

> `ModelProperties` (`model.*`): `api-key` (`${MODEL_PROVIDER_KEY:}`), `base-url` (default `https://api.together.ai`), `offered` (ordered list) and `default`, `attempts` 1–3 (default 3), `thinking-time` 1–10 s (default 10 s), `attempt-limit` 1–10 s and ≤ `thinking-time` (default 5 s), `session-limit` 1–5 (default 5), `connect-timeout` (default 1 s). An inconsistent set refuses start-up (§2).
>
> — `sad.md §8, Configuration, verbatim` · full text: [sad.md](../sad.md)

> **Inconsistent configuration refuses start-up** with a plain configuration error that never contains the key. This covers a key with an empty model list, a default that is not in the list, a duplicate or blank model name, and any limit outside its bounds (attempts 1–3, thinking time 1–10 s, model-session limit 1–5; spec §6). **No key is not an error.** It is the normal "model strategy unavailable" mode (AC-13), and the model list is then not checked against a key.
> **Offered language models (shipped default, the operator may replace it):** `Qwen/Qwen3.5-9B` (**default**) and `zai-org/GLM-5.3-Flash`.
>
> — `sad.md §2, Pinned product parameters, abridged` · full text: [sad.md](../sad.md)

> **Hard rule:** The key lives only in an `ApiKey` value type whose `toString` is `ApiKey[redacted]`. It has no getter except one package-private accessor used by the adapter to set the `Authorization` header. `ModelProperties` holds an `ApiKey`, never a `String`, because a record's `toString` prints every field. Configuration errors name the setting, never its value. … Actuator exposes only `health`, so no `env` or `configprops` endpoint can show it.
>
> — `sad.md §8, Secrets, abridged` · full text: [sad.md](../sad.md)

> **Hard rule:** The key comes **only** from configuration, bound from an environment variable with no default value in `application.yml`. It is never read from a request (spec §6.1).
>
> — `sad.md §2, Conventions, verbatim (last bullet)` · full text: [sad.md](../sad.md)

> `model.api-key: ${MODEL_PROVIDER_KEY:}`: an empty placeholder, never a value, in `application.yml`. … The neutral name is deliberate: a `TOGETHER_API_KEY` already in a reviewer's shell is never picked up on its own.
>
> — `sad.md §7, Deployment view, abridged` · full text: [sad.md](../sad.md)

Placement: `ApiKey` sits in `adapters/out/model/` so its package-private accessor is reachable from `TogetherLanguageModel` (T07); `config` may depend on adapters. Pattern to copy: `config/SimulationProperties.java` (bounds in the compact constructor).

**Fallback:** insufficient or contradicted by the code → read [ADR-0007](../adr/0007-hold-the-key-in-a-redacting-value-type-and-keep-every-test-off-the-real-provider.md), [sad.md](../sad.md) §2/§8. Do not guess.

## Data delta

No DB changes. `ModelProperties` is configuration read once at start-up; **the key is never part of a session, a move or an error reason** (`data-model.md §Not part of the stored model`).

## API contract

Internal — no API surface.

## Acceptance criteria

### AC-13 — authorization: the model strategy needs the operator's key (config part: no key is a valid mode)

> **Given** the operator has not set a model provider key
> **When** a demo viewer opens the game page, or anyone requests a session with the model strategy
> **Then** the page shows the model strategy as unavailable, with the reason "no model provider key is configured", and offers no language model list. A request for a session with the model strategy is refused with the same reason, and no session is created. Random and rule-based sessions start and play as before
>
> — `spec.md §5, AC-13, verbatim` · full text: [spec.md](../spec.md)

### AC-16 — authorization: the key and provider text stay private (config part)

> **Given** a model provider key is set, and sessions with model players have run, including ones that fell back or errored because of the provider
> **When** anyone looks at the game page, a move event, a session's details, an error reason or the service logs
> **Then** the key does not appear anywhere, not even in part. The language model's raw answer and the provider's own error text are not shown either: every reason the demo viewer or reviewer sees is the system's own plain wording
>
> — `spec.md §5, AC-16, verbatim` · full text: [spec.md](../spec.md)

## Checklist

- [ ] `ApiKey` record/class: `toString()` = `ApiKey[redacted]`, `isPresent()`, package-private `value()`; blank → absent — `adapters/out/model/ApiKey.java`
- [ ] `@ConfigurationProperties("model") record ModelProperties(ApiKey apiKey, URI baseUrl, List<String> offered, String defaultModel, int attempts, Duration thinkingTime, Duration attemptLimit, int sessionLimit, Duration connectTimeout)` with defaults and bounds; a `String → ApiKey` converter if binding needs one — `config/ModelProperties.java`
- [ ] `application.yml`: `model:` block with `api-key: ${MODEL_PROVIDER_KEY:}`, the two offered models + default; confirm `management.endpoints.web.exposure.include: health`
- [ ] `ModelPropertiesTest`: bounds, consistency, no-key mode, `toString()` and every failure message contain `[redacted]` and no 4-char run of a sentinel key

## Edge cases

| Case | Behaviour |
|---|---|
| no key, any list | valid; `apiKey.isPresent()` false |
| key + empty `offered` / default not in list / duplicate or blank name | start-up refused; message names the setting, not the key |
| attempts 0 or 4; thinking-time 0 s or 11 s; session-limit 0 or 6 | refused |
| attempt-limit > thinking-time | refused |
| key `"   "` | treated as absent |

## Definition of Done

- [ ] `ModelPropertiesTest` passes every edge-case row, with a sentinel key asserted absent from `toString()` and all exception messages
- [ ] the service still boots with no `MODEL_PROVIDER_KEY` (`SessionApplicationSmokeTest` green)
- [ ] only `health` is exposed by Actuator
- [ ] `./gradlew spotlessCheck compileTestJava test` green
