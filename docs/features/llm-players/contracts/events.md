---
status: Draft
owner: "candidate (take-home author)"
reviewers: ["Tech Lead", "Security Lead"]
updated_at: "2026-12-23"
feature_size: M
---

# Events — llm-players

This feature changes the payloads of the one push channel, the **server-sent event stream** from `session-service`
to the game page. The channel's mechanics are unchanged and stay specified in
[auto-play-game `events.md`](../../auto-play-game/contracts/events.md): producer, consumers, at-least-once delivery
with gap-free replay, ordering by `seq`, stream lifecycle, heartbeat, and the 404 before the stream opens.

What changes is derived from `sad.md` §6 Critical flows 2–3 and Flows 4–5, ADR-0006 and `data-model.md`:
- `move` gains `origin`;
- `errored` gains five kinds.

**No new event type** (ADR-0006). The thinking state is derived on the page.

There is still **no message bus and no service-to-service event**. The model provider is called synchronously
from the session's own threads (SAD §8 "Events (between services)"). Nothing in this stream comes from the provider,
which never sees a session, a game or an id (SAD §3).

## Channel: `GET /api/v1/sessions/{sessionId}/events`

Unchanged. See auto-play-game `events.md` §Channel. One addition to the consumers: the owner's 10-game KPI run
(spec §7, SAD §10 R-1) reads the attempts and thinking times off the stream or the session details.

## Event: `move` — changed

One per confirmed move, sent only after the engine has confirmed it. It now carries the move's origin (AC-04).

```
id: 1
event: move
data: {"seq":1,"player":"X","cell":{"row":1,"col":1},"gameStatus":"IN_PROGRESS","confirmedAt":"2026-01-01T00:00:02Z","origin":{"kind":"MODEL","attempts":1,"thinkingTimeMs":1840,"fallbackReason":null}}

id: 3
event: move
data: {"seq":3,"player":"X","cell":{"row":0,"col":0},"gameStatus":"IN_PROGRESS","confirmedAt":"2026-01-01T00:00:13Z","origin":{"kind":"FALLBACK","attempts":3,"thinkingTimeMs":10000,"fallbackReason":"NO_ANSWER_IN_TIME"}}
```

- **SSE `id`:** `seq`, unchanged.
- **Payload:** `MoveEvent`, the auto-play-game fields plus a required **`origin`** (`MoveOrigin`):

  | `origin.kind` | `attempts` | `thinkingTimeMs` | `fallbackReason` | Page shows |
  |---|---|---|---|---|
  | `STRATEGY` | null | null | null | "strategy" |
  | `MODEL` | 1..3 | 0..10000 | null | "model", attempts, thinking time |
  | `FALLBACK` | 1..3 | 0..10000 | `NO_USABLE_ANSWER` \| `NO_ANSWER_IN_TIME` \| `PROVIDER_TEMPORARILY_UNAVAILABLE` | "fallback", attempts, thinking time, and "no usable answer" / "no answer in time" / "the model provider was temporarily unavailable" |

- **Replay:** the replayed `move` events carry the same `origin` as the live ones, because the origin is part of the
  stored `ConfirmedMove` (AC-12, Flow 5). A retried confirmation was recorded once, so it is replayed once.
- **Origin (sequence):** Critical flow 2 → "move event with the origin, attempts and thinking time". Flow 4 loop.
  Flow 5 → "replayed move events 1 to N, each with the origin, attempts and thinking time it had live".
- **Never in the payload:** the raw answer, the prompt, the per-attempt unusable reasons, the provider's error text,
  the key (AC-16).
- **Client rule:** unchanged (ignore a `move` whose `seq` is already drawn). New: after drawing a `move`, show the
  next player as thinking iff the session is running, the game is in progress and that player's strategy is `model`.
  The page knows each player's strategy from the create response or the session details (ADR-0006).

## Event: `finished` — unchanged

## Event: `errored` — changed

Terminal, unchanged mechanics. `kind` gains five values. `rule` is null for all of them.

```
event: errored
data: {"kind":"PROVIDER_KEY_REFUSED","message":"The model provider refused the key.","rule":null}
```

| `kind` | Cause | `message` |
|---|---|---|
| `ENGINE_UNAVAILABLE`, `GAME_LOST`, `RULE_REFUSED` | unchanged, also when the engine refuses a model's or fallback move (AC-11) | unchanged |
| `PROVIDER_KEY_REFUSED` | provider 401 (AC-09) | "The model provider refused the key." |
| `PROVIDER_CREDIT_EXHAUSTED` | provider 402 (AC-09) | "The model provider credit is exhausted." |
| `PROVIDER_MODEL_UNAVAILABLE` | provider 403 / 404 (AC-09) | "The chosen language model is not available to this key." |
| `PROVIDER_FAILED` | any other provider status, or a 200 body that is not a chat completion (AC-10b) | "The model provider failed unexpectedly." |
| `STRATEGY_FAILED` | an unexpected fault in the model strategy's own code (AC-10b) | "The model strategy failed." |

- No fallback move precedes any of the new kinds. The board stays at the last confirmed move (AC-09, AC-10b).
- **Origin (sequence):** Critical flow 3 → the permanent-refusal and unlisted-failure branches. Flow 4 → the errored
  `else`. Flow 5 → the provider-reason `opt` (the same reason after a reload).
- **Client rule:** a new kind is shown with its `message` as-is, like the existing ones. A page that does not know a
  kind still shows the message.

## Idempotency & retry

Unchanged (auto-play-game `events.md`). Consumers dedupe `move` by `seq`. Terminal events carry no id.
There is no dead-letter queue, because every subscription replays from the stored moves until retention removes the session.

## Schema registry

- Registry: `docs/features/llm-players/contracts/openapi.yaml`, `components.schemas` (`MoveEvent`, `MoveOrigin`,
  `FinishedEvent`, `ErroredEvent` / `SessionError`).
- Validator: none wired in the repo. The session slice tests and the page component tests pin the payloads.
- **Backwards-compat:** additive only. `origin` is a new field, and the five `kind` values are new enum values.
  `info.version` goes from 0.1.0 to 0.2.0 (owner to confirm with a CHANGELOG line).
