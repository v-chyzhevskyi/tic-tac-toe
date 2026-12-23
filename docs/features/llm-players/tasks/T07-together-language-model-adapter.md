---
id: T07
title: "Implement TogetherLanguageModel: strict-schema chat request, explicit timeouts, and status classification per ADR-0004"
layer: "infra"
deps: ["T05", "T06"]
blocks: ["T12"]
acs: ["AC-08", "AC-09", "AC-10b", "AC-15", "AC-16"]
files_hint: ["session-service/src/main/java/com/tictactoe/session/adapters/out/model/", "session-service/src/test/java/com/tictactoe/session/adapters/out/model/"]
owner: "candidate (take-home author)"
estimate: "M"
context_budget: "M"   # measured: 67 inlined lines
status: "todo"
---

<!-- Self-contained task: every quoted chunk carries a provenance signature (`<file> §<section>, <id>, verbatim|abridged`). The source always wins over this snapshot. To the executing agent: work from what is inlined; if a slice is insufficient, ambiguous or contradicts the code, open the named file and follow it. Do not invent the missing part. -->

# T07 — Implement TogetherLanguageModel

## Place in the sequence

- **Blocked by:** T05 — ModelProperties / `ApiKey`, T06 — `LanguageModel` port and `ModelOutcome` · **Blocks:** T12 — wiring · **Wave:** 4.
- **Lane:** shares `adapters/out/model/` with T05 (`ApiKey.java`) — serialized by the dep.

## Why (user story)

> **As a** hiring reviewer
> **I want** the model provider key, and any text the provider returns, to never appear on the page, in session details, in move events or in logs
> **So that** I can trust that the system handles a secret correctly
>
> — `spec.md §4, US-07, verbatim` · full text: [spec.md](../spec.md)

The only code that knows Together AI's wire format, and the place every response is classified into exactly one `ModelOutcome`.

## Inlined context

> - `POST https://api.together.ai/v1/chat/completions`, `Authorization: Bearer` followed by the operator's key.
> - Documented statuses: 400 invalid request, 401 key missing or invalid, 402 payment required (credit cut-off), 403 the account may not use the model or feature, 404 unknown model or URL, 413 too large, 429 rate-limited, 500 server error, 503 temporarily unavailable, 504 timeout, 524 edge timeout, 529 model overloaded.
> - Error body: `{"error": {"message", "type", "param", "code"}}`. … Structured output (`response_format` with a JSON schema) is supported per model. No `Retry-After` header … documented.
>
> — `sad.md §2, The model provider: Together AI, abridged` · full text: [sad.md](../sad.md)

> **No new runtime dependency.** The provider is called through a `RestClient` built the same way as `EngineClient` (explicit connect and read timeouts, every response classified), with its own request and response records. There is no provider SDK and no AI framework.
>
> — `sad.md §2, Technical, verbatim (4th bullet)` · full text: [sad.md](../sad.md)

> - Temporary: no connection, attempt timed out, 429, 500, 503, 504, 524, 529.
> - Permanent: 401 key refused, 402 credit exhausted, 403 / 404 model not available to this key.
> - Unexpected: everything else, including 400, 413, an unknown status, and a 200 that is not a chat completion.
> A 200 carrying one message, even an empty, cut-off or refusing one, is an **answer** for the reader to judge. The adapter … never reads `message`, `type` or `code`.
>
> — `adr/0004, Considered option 1 + Decision outcome, abridged` · full text: [ADR-0004](../adr/0004-classify-provider-failures-by-http-status-and-treat-anything-unlisted-as-unexpected.md)

> Every request carries a strict JSON schema, `{"cell": integer 1..9}` with no other property. The prompt also states it, and shows the board numbered 1–9 row by row, the player's mark and, on a retry, why the last answer was unusable.
>
> — `sad.md §4, strategic choice 5, verbatim (1st bullet)` · full text: [sad.md](../sad.md)

> The `RestClient` read timeout is set to the attempt limit as a backstop, so a call that outlives its waiter still ends.
>
> — `adr/0003, Consequences/Neutral, verbatim` · full text: [ADR-0003](../adr/0003-bound-each-model-move-by-one-deadline-and-cut-the-call-in-flight-at-it.md)

> **Hard rule:** The key crosses the boundary in exactly one place: the `Authorization` header of requests to the configured provider base URL. … There is no HTTP wire logging for the provider client.
>
> — `sad.md §3 Trust boundary + §8 Secrets, abridged` · full text: [sad.md](../sad.md)

**Fallback:** insufficient or contradicted by the code → read [ADR-0004](../adr/0004-classify-provider-failures-by-http-status-and-treat-anything-unlisted-as-unexpected.md), [ADR-0005](../adr/0005-ask-for-the-cell-as-a-json-object-and-read-it-strictly.md), and `adapters/out/engine/EngineClient.java` (the twin). Do not guess.

## Data delta

No DB changes.

## API contract

Outbound only (not in `openapi.yaml`): `POST {model.base-url}/v1/chat/completions`, body `{model: <offered LanguageModelName>, messages: [system, user], response_format: {type: "json_schema", json_schema: {name: "cell", strict: true, schema: {type: object, properties: {cell: {type: integer, minimum: 1, maximum: 9}}, required: [cell], additionalProperties: false}}}}` — field names per Together's chat-completions docs; confirm against them when writing the record, they are the source. Response read: `choices[0].message.content` only.

— `sad.md §2 + adr/0005, abridged`

## Acceptance criteria

### AC-08 — error: a temporary provider failure

> **Given** the model provider is temporarily unavailable (it does not answer in time, is overloaded, rate-limits the request, or fails internally)
> **When** a model player's move is asked
> **Then** each such failure uses one attempt of the move's thinking budget, like an unusable answer (AC-05, AC-07), and the next attempt is asked at once, without waiting for any retry hint from the provider. The game continues, and if the provider recovers within the budget the move is the model's, with no error shown
>
> — `spec.md §5, AC-08, verbatim` · full text: [spec.md](../spec.md)

### AC-09 — error: a permanent provider refusal

> **Given** a session with a model player is running, and the model provider permanently refuses that player's requests because the key is refused, the credit is exhausted, or the chosen language model is not available to this key
> **When** the model strategy asks for a move
> **Then** no fallback move is made. The session ends as errored at once, the demo viewer is told live which of the three it was (for example "the model provider refused the key"), and the board stays at the last confirmed move
>
> — `spec.md §5, AC-09, verbatim` · full text: [spec.md](../spec.md)

### AC-10b — error: any other provider failure or a model-strategy fault (adapter part)

> **When** the model provider fails in a way that is neither a listed temporary failure (AC-08) nor one of the three permanent refusals (AC-09), for example a request it rejects as malformed, an unknown response class or a response it cannot have meant …
> **Then** no fallback move is made. … An answer the provider delivers normally but that names no cell (including a refusal to play) is not such a failure: it is an unusable answer (AC-05)
>
> — `spec.md §5, AC-10b, abridged` · full text: [spec.md](../spec.md)

### AC-15 — authorization: only offered models reach the provider

> **Given** the operator offers a list of language models
> **When** any session is created, through the page or otherwise
> **Then** the model provider is only ever asked to use a language model from that list, and no request can make the system call a model that the operator did not offer (AC-03)
>
> — `spec.md §5, AC-15, verbatim` · full text: [spec.md](../spec.md)

### AC-16 — authorization: the key and provider text stay private

> **Given** a model provider key is set, and sessions with model players have run, including ones that fell back or errored because of the provider
> **When** anyone looks at the game page, a move event, a session's details, an error reason or the service logs
> **Then** the key does not appear anywhere, not even in part. The language model's raw answer and the provider's own error text are not shown either: every reason the demo viewer or reviewer sees is the system's own plain wording
>
> — `spec.md §5, AC-16, verbatim` · full text: [spec.md](../spec.md)

## Checklist

- [ ] request/response records (`ChatRequest`, `ChatResponse`) — `adapters/out/model/TogetherDtos.java`
- [ ] `TogetherLanguageModel implements LanguageModel`: `RestClient` on JDK `HttpClient`, connect timeout `model.connect-timeout`, read timeout = attempt limit; bearer header from `ApiKey.value()`; one `classify(status)` method holding the ADR-0004 table; never reads the error body — `adapters/out/model/TogetherLanguageModel.java`
- [ ] `TogetherLanguageModelTest` with WireMock: one test per status row (401, 402, 403, 404, 429, 500, 503, 504, 524, 529, 400, 413, an unknown status e.g. 418), a malformed 200, a 200 with empty content, a connection fault, a delay beyond the read timeout; request journal shows the schema, the given model name and the bearer header

## Edge cases

| Case | Behaviour |
|---|---|
| 200 with `content: ""` or a refusal | `Answer("")` / `Answer(text)` — not Unexpected |
| 200 that is not JSON / has no `choices` | `Unexpected` |
| error body containing the key or HTML | ignored entirely; outcome by status |
| connection refused / read timeout | `Temporary` |
| log output during any test | no request/response bodies, no `Authorization` value |

## Definition of Done

- [ ] `TogetherLanguageModelTest` passes, one assertion per ADR-0004 row
- [ ] no new runtime dependency in `session-service/build.gradle.kts`
- [ ] `AdaptersLayeringTest` green
- [ ] `./gradlew spotlessCheck compileTestJava test` green
