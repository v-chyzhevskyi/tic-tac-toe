---
status: Draft
owner: "candidate (take-home author)"
reviewers: ["Tech Lead", "Security Lead"]
updated_at: "2026-12-23"
feature_size: "M"
---

# Spec — llm-players

> **Glossary:** [CONTEXT](../../../CONTEXT.md) (project-wide; no feature-level CONTEXT.md)
> **Reference module / docs / channels used:** [`docs/idea-brief.md`](../../idea-brief.md) (§1 follow-up idea, §5–§8), [`docs/features/auto-play-game/spec.md`](../auto-play-game/spec.md) (the shipped guarantees this feature builds on), [`docs/architecture-map.md`](../../architecture-map.md), the current strategy and simulation-loop code in `session-service`, and the model provider's public documentation (error responses, structured answers, model catalogue; read 2026-12-23).

## 1. Context

The shipped auto-play game lets a **demo viewer** pick a **strategy** for each **automated player** (random or rule-based) and watch the two play a game to its end. The owner wants two more pairings: a **language model** against another language model, and the random strategy against a language model. Strategies are still chosen for each player independently, so any pairing with a model player is allowed, rule-based against model included. These two are the pairings the demo is built around, not the only ones permitted. Before each move of such a player, its language model is asked which cell to take. The audience is still the **hiring reviewer**, and the point is not "AI plays tic-tac-toe". The point is that the strategy port really extends, and that a slow, paid, unreliable and sometimes wrong outside dependency is contained in plain sight. A language model answers in seconds, not milliseconds. It can name an occupied cell, answer with free text or not answer at all. It needs a key that the reviewer may not have, and every call costs money.

The trigger is the auto-play game having shipped. The pluggable strategy now exists, and this is the moment to show it carrying a real, unreliable implementation before submission. The submission deadline is still unknown (auto-play-game §8).

The committed approach is a **disclosed, bounded model strategy**. "Model" becomes a third strategy, chosen per player. A player using it also gets a language model from a short list that the **operator** offers, with one default. Each move has one **thinking budget**: a few attempts and a fixed time. Within it, an unusable answer is asked again, with the reason it was unusable. When the budget runs out, the strategy makes its own **fallback move**, a random empty cell, before the engine is asked. Every confirmed move records its **move origin** (the strategy itself, the model's answer or a fallback move, with attempts and thinking time), and the page shows it live and after a reload. A temporary failure of the **model provider** uses one attempt of the thinking budget, like an unusable answer, and a fallback move follows only once the budget runs out. A permanent one (the key is refused, the credit is exhausted, the model is not available to this key) ends the session as errored and names the reason. Without a key the model strategy is unavailable, and everything else works as before. The engine stays the only authority: a model's cell is a proposed move until the engine confirms it.

Traceability:
- **Competitive pass (2026-12-23):** an open-source model chess arena already re-asks with the error and falls back to a marked random move, and model arenas and benchmarks forfeit instead, because they measure the model. None of the five products checked combines one total per-move budget, a split between temporary and permanent provider failures, and an origin on every move. The closest one counts provider errors as ordinary bad answers, so a refused key would quietly turn its game into random against random. This spec closes that gap (AC-09, AC-10).
- **Failure-mode pass:** the sharpest vector was the contradiction with auto-play-game's guarantee "a move is never made up on a player's behalf" (its §1 guarantee 3, AC-07, AC-07b). The guarantee is narrowed here, not dropped (Decision override below). Further vectors are answered here:
  - unbounded paid calls from Start spam: AC-14, AC-15;
  - timing guarantees broken by model thinking time: §6;
  - a provider failure shown as an engine failure: AC-10;
  - the key or provider text leaking to logs, the page or session details: AC-16, §6.1;
  - a forgiving reader of answers crediting the model with a cell it never chose: AC-06;
  - the move origin lost on reload: AC-12;
  - tests quietly using the operator's real key: AC-18, §6;
  - shutdown producing a fallback move: §6.
- **Model provider documentation (2026-12-23):** temporary and permanent failures are told apart by the provider's response class, meaning the response status together with the structured error type or code the provider documents, and never by its free-text message. A status alone is not enough, because a rate limit and exhausted credit can share one. A structured answer can be requested from some models, but not all, so the session still checks every answer itself.
- **Decision override:** auto-play-game's guarantee 3 now reads "the engine is never bypassed, and the session never makes up a move after the engine fails or refuses; a fallback move is the model strategy's own disclosed choice, made before the engine is asked". The same narrowing applies to the lines that repeat it: auto-play-game §2 Goal 3 ("never hidden behind … a substituted move"), US-04, AC-07 ("no move is made up on a player's behalf") and its traceability line rejecting the arena that "substitutes a move for a timed-out bot". Rationale: the model strategy is defined as "ask the language model, else pick a random empty cell". The engine rules on its move exactly as on any other strategy's, and the page never shows a fallback move as the model's choice. Every other auto-play-game AC holds as written, including all of its rules for the session's handling of engine failures.
- **Decision override:** auto-play-game §1 guarantee 1 ("reaches its result within seconds"), AC-01 ("the first confirmed move appears within 2 seconds") and AC-05 ("within 15 seconds of pressing Start") apply only to sessions with no model player. For a session with a model player, §6 of this spec applies instead: the thinking budget, the worst-case game duration, and a "thinking" indicator within 500 ms. Rationale: a language model answers in seconds per move, and the requirement that a slow model never looks like a stuck board is met by the visible thinking indicator and the move origin, not by a duration target the provider cannot meet.

## 2. Goals

- A demo viewer can watch a language model play against another language model, or against the random strategy, from a single press, and, if the engine is healthy, the game always reaches its result unless the model provider permanently refuses.
- A hiring reviewer can see, move by move, how the unreliable dependency was contained: the origin of every move, the attempts it took and the time spent, live and after a reload.
- The paid, secret-bearing dependency stays bounded and private. Spend is capped by design, the key never leaves the operator's configuration, and the whole behaviour can be verified without a key.

## 3. Non-goals

- **Running a language model locally or bundling one with the system:** a multi-gigabyte download and slow local inference would add the moving part the idea brief warns about, and the owner's local models cannot play.
- **More than one model provider:** one provider shows the containment pattern. A second one adds configuration and test surface, not judgement.
- **Free-text model names or a key typed on the page:** only the operator's offered list and the operator's own key are used, so a typo, an unoffered model or a pasted key cannot reach the provider.
- **Showing the language model's reasoning or raw answer:** this is about prompts, not backend, and raw model text is untrusted content that would have to be filtered for the page.
- **Model tournaments, win statistics or comparisons across games:** that is a benchmarking product, not a demo.
- **Checking the key or the models before a game (at boot or at Start):** it adds a network dependency at start-up and slows Start. A refused key is reported on the first model move (AC-10).

## 4. User stories

### US-01: Choose a model player

**As a** demo viewer
**I want** to choose the model strategy for X, for O or for both, and a language model for each such player from the offered list, with the default already selected
**So that** I can start model against model, or random against model, with one press

### US-02: Watch where each move came from

**As a** demo viewer
**I want** to see, for every move, whether its cell came from the strategy itself, the language model's answer or a fallback move, with the attempts and thinking time, and to see that a model player is thinking while I wait
**So that** a slow or failing model never looks like a stuck board, and a fallback move is never mistaken for the model's choice

### US-03: Finish the game despite bad answers

**As a** demo viewer
**I want** an unusable or late answer to be asked again within the thinking budget, and then replaced by a fallback move
**So that** the game still reaches a win or a draw at a predictable pace

### US-04: Be told when the provider refuses

**As a** demo viewer
**I want** the session to end as errored with a plain reason when the model provider permanently refuses (the key is refused, the credit is exhausted, the model is not available)
**So that** a refused key never quietly turns the game into random against random

### US-05: Run without a key

**As a** hiring reviewer
**I want** the system to start and play every non-model pairing exactly as before (their moves now also record the origin "strategy", AC-04) when no model provider key is set, with the model strategy visibly unavailable and the reason shown
**So that** I can judge the submission without signing up for a paid service

### US-06: Keep spend bounded

**As a** hiring reviewer
**I want** only the offered language models to be usable, and the number of sessions with a model player running at once to be capped
**So that** I can see that a paid dependency cannot be driven into unbounded cost

### US-07: Keep the key private

**As a** hiring reviewer
**I want** the model provider key, and any text the provider returns, to never appear on the page, in session details, in move events or in logs
**So that** I can trust that the system handles a secret correctly

### US-08: Engine stays the only authority

**As a** hiring reviewer
**I want** a language model's cell to be treated as a proposed move that the engine confirms or refuses exactly like any other strategy's, with no second chance after a refusal
**So that** I can verify that adding a model did not create a second judge of the game

### US-09: Verify failure handling without a key

**As a** hiring reviewer
**I want** every model failure (unusable answer, late answer, temporary and permanent provider failure) covered by tests that never contact the real provider
**So that** I can check the containment in one sitting with only the test command

### US-10: Offer models with my own key

**As an** operator
**I want** to set my own model provider key and the offered list of language models, with one default, in the system's configuration
**So that** I decide which paid language models the page may use, and my key is used only where I put it

## 5. Acceptance criteria

### AC-01 (US-01) — happy path

**Given** the operator has set a model provider key and offers a list of language models with one default, and a demo viewer has chosen the model strategy with the default language model for X and the random strategy for O
**When** the demo viewer presses Start
**Then** a new session starts with those strategies, and the session's details and the page name the language model chosen for X. X's first move is asked of that language model, and the page shows that X is thinking until the move is confirmed

### AC-02 (US-01) — happy path: model against model

**Given** a model provider key is set, and a demo viewer has chosen the model strategy for both players, with a different offered language model for each
**When** the demo viewer presses Start and the game is played out
**Then** each player's moves are asked only of its own language model, and the game ends with a win or a draw shown as before

### AC-03 (US-01) — error: a model that is not offered

**Given** a model provider key is set
**When** a session is requested with the model strategy and a language model that is not in the offered list, or with the model strategy and no language model at all
**Then** no session is created, and anyone requesting it is told which language models are offered (a missing choice is not silently replaced by the default, except on the page, where the default is pre-selected). Likewise, a request that names a language model for a player whose strategy is not the model strategy creates no session, and the requester is told that a language model can be chosen only with the model strategy

### AC-04 (US-02) — happy path: move origin

**Given** a demo viewer is following any session, with or without a model player
**When** each move is confirmed
**Then** the move log shows, next to the move number, player and cell, its move origin: "strategy" for random and rule-based moves; "model" for a cell the language model chose, with the attempts (1–3 by default) and the thinking time; or "fallback" for a fallback move, with the attempts used, the thinking time and one plain reason (no usable answer, no answer in time, or the model provider was temporarily unavailable). When attempts failed for different causes, the reason is the cause that ended the budget: "no answer in time" if the time ran out while an answer was still awaited, otherwise the cause of the last failed attempt

### AC-05 (US-03) — error: an unusable answer is asked again

**Given** a model player's language model answers with an occupied cell, a cell outside the board, or anything that does not name exactly one cell
**When** the model strategy receives that answer within the thinking budget
**Then** it asks the language model again, telling it why the answer was unusable. A later usable answer within the budget becomes the move, with origin "model" and the attempts it took. The engine is not asked about the unusable answers, and the demo viewer sees no error

### AC-06 (US-03) — domain invariant: only an unambiguous answer counts

**Given** a language model answers with text that mentions more than one cell, or names a cell in a form other than the one it was asked to use
**When** the model strategy reads the answer
**Then** the answer is unusable (AC-05). The strategy never picks a cell out of free text by guessing, so a move with origin "model" is always exactly the cell the model named. The only tidying before the check is removing leading and trailing whitespace and line breaks; any other extra character (a full stop, a word) makes the answer unusable

### AC-07 (US-03) — domain invariant: the thinking budget

**Given** a model player's move has used all its attempts (3 by default), or its thinking time (10 s by default), without a usable answer, whichever comes first
**When** the thinking budget runs out, including while an answer is still awaited
**Then** the model strategy makes a fallback move at once, no later answer to that move is used, and the move is shown with origin "fallback" and its reason. The thinking time of a model move or a fallback move never exceeds the thinking budget

### AC-08 (US-03) — error: a temporary provider failure

**Given** the model provider is temporarily unavailable (it does not answer in time, is overloaded, rate-limits the request, or fails internally)
**When** a model player's move is asked
**Then** each such failure uses one attempt of the move's thinking budget, like an unusable answer (AC-05, AC-07), and the next attempt is asked at once, without waiting for any retry hint from the provider. The game continues, and if the provider recovers within the budget the move is the model's, with no error shown

### AC-09 (US-04) — error: a permanent provider refusal

**Given** a session with a model player is running, and the model provider permanently refuses that player's requests because the key is refused, the credit is exhausted, or the chosen language model is not available to this key
**When** the model strategy asks for a move
**Then** no fallback move is made. The session ends as errored at once, the demo viewer is told live which of the three it was (for example "the model provider refused the key"), and the board stays at the last confirmed move

### AC-10 (US-04) — cross-context: provider failures are not engine failures

**Given** a session with a model player ends as errored, or a model move falls back, because of the model provider
**When** the demo viewer sees the reason live or after a reload, or a hiring reviewer reads the session's details
**Then** the reason names the model provider and never the engine. An engine failure in the same session is still reported as an engine failure (auto-play-game AC-07, AC-07b, AC-09), and an unexpected fault in the model strategy is reported as a model-strategy fault, not as "the game engine is unavailable"

### AC-10b (US-04) — error: any other provider failure or a model-strategy fault

**Given** a session with a model player is running
**When** the model provider fails in a way that is neither a listed temporary failure (AC-08) nor one of the three permanent refusals (AC-09), for example a request it rejects as malformed, an unknown response class or a response it cannot have meant, or the model strategy itself fails unexpectedly
**Then** no fallback move is made. The session ends as errored at once, the board stays at the last confirmed move, and the demo viewer is told live, in the system's own words, that the model provider failed unexpectedly or that the model strategy failed. An answer the provider delivers normally but that names no cell (including a refusal to play) is not such a failure: it is an unusable answer (AC-05)

### AC-11 (US-08) — cross-context: the engine rules on model moves

**Given** a model player's move (with origin "model" or "fallback") is sent to the engine
**When** the engine refuses it under a game rule, or the engine is unreachable beyond the retry budget
**Then** the session ends as errored exactly as for any other strategy (auto-play-game AC-07, AC-07b). The language model is not asked again for that move number, no fallback move replaces the refused one, and only confirmed moves appear on the board

### AC-12 (US-02) — cross-context: the move origin survives a reload

**Given** a session, with or without a model player, has confirmed moves 1 to N
**When** a demo viewer reloads the page or opens the session's link in another tab, or a hiring reviewer asks for the session's details
**Then** every confirmed move shows the same move origin, attempts and thinking time as were shown live, with no move missing its origin. A move whose confirmation was retried after a timeout shows its origin once

### AC-13 (US-05) — authorization: the model strategy needs the operator's key

**Given** the operator has not set a model provider key
**When** a demo viewer opens the game page, or anyone requests a session with the model strategy
**Then** the page shows the model strategy as unavailable, with the reason "no model provider key is configured", and offers no language model list. A request for a session with the model strategy is refused with the same reason, and no session is created. Random and rule-based sessions start and play as before

### AC-14 (US-06) — domain invariant: model-session limit

**Given** the number of sessions with at least one model player that are created or running has reached the model-session limit (5 by default; the operator may lower it to 1–4 but never raise it)
**When** a demo viewer presses Start with a model player
**Then** no session is created, and the demo viewer is told that too many games with a language model are running and to try again shortly. A Start without a model player is not affected by this limit (only by the running-session limit, auto-play-game AC-03)

### AC-15 (US-06) — authorization: only offered models reach the provider

**Given** the operator offers a list of language models
**When** any session is created, through the page or otherwise
**Then** the model provider is only ever asked to use a language model from that list, and no request can make the system call a model that the operator did not offer (AC-03)

### AC-16 (US-07) — authorization: the key and provider text stay private

**Given** a model provider key is set, and sessions with model players have run, including ones that fell back or errored because of the provider
**When** anyone looks at the game page, a move event, a session's details, an error reason or the service logs
**Then** the key does not appear anywhere, not even in part. The language model's raw answer and the provider's own error text are not shown either: every reason the demo viewer or reviewer sees is the system's own plain wording

### AC-17 (US-02) — domain invariant: pace includes thinking time

**Given** a session with a model player at the default pace
**When** a model player's move takes thinking time
**Then** the model player's language model is asked right after the previous move is confirmed (or right after the game starts, for the first move), and the "thinking" indicator shows from that moment. Once that move is chosen, the pause before it is sent to the engine is the pace minus the thinking time already spent on it, never less than zero. A model move is never followed by a full extra pace, and moves of the random and rule-based strategies keep the pace as before

### AC-18 (US-09) — happy path: the tests never call the provider

**Given** a clean checkout, with or without a model provider key set in the hiring reviewer's environment
**When** the hiring reviewer runs the single documented test command
**Then** every test passes, including tests for an unusable answer, a late answer, a temporary and a permanent provider failure, a missing key and the model-session limit. No test contacts the real model provider, and the results are the same whether or not a key is set

### AC-19 (US-10) — happy path: the operator's offer reaches the page

**Given** the operator has set a model provider key and an offered list of two language models with one of them as the default, and has started the system
**When** a demo viewer opens the game page and chooses the model strategy for a player
**Then** the page offers exactly those two language models, in the operator's order, with the default pre-selected, and a session started with them names the chosen language model in its details

## 6. Non-functional requirements

| Aspect | Target | Measurement |
|---|---|---|
| Thinking budget per model move | ≤ 3 attempts and ≤ 10 s from the moment the move is asked (right after the previous confirmed move, or after the game starts for move 1, AC-17) until a usable answer or a fallback move, including an answer still in flight. A temporary provider failure uses one attempt (AC-08); whether each attempt also has its own time limit is open (§8). The operator may lower both (1–3 attempts, 1–10 s, defaults 3 and 10 s) but never raise them; a value outside these bounds is refused at start-up, so the caps below always hold | slice tests against a stubbed provider with a controlled clock (no real waiting) |
| Game duration with a model player, healthy engine | ≤ 100 s worst case (9 moves × 10 s thinking budget + pace and engine time); typical median ≤ 45 s (§8 OQ-1, closed in design) | system or slice test with a stubbed provider at the worst-case delay, controlled clock |
| Game duration, non-model sessions | unchanged from auto-play-game §6 (≤ 15 s), also while 5 model sessions are thinking | slice test: random/rule-based games timed while model sessions are held at their thinking budget |
| Start responsiveness p95, any pairing | ≤ 300 ms (no provider call before the session is created) | timing assertion in the session-service slice test |
| First sign of life | the page shows "thinking" for a model player within 500 ms of Start, or of the previous confirmed move | page component test against a scripted server |
| Model-session limit | ≤ 5 sessions with a model player created or running at once. The operator may lower it (1–5, default 5) but never raise it; a value outside these bounds is refused at start-up, so the §6.1 spend cap always holds. It sits within the running-session limit of 100 | slice test: the 6th Start with a model player is refused |
| Calls per game | ≤ 27 provider calls per game (9 moves × 3 attempts), never more | slice test counting stubbed provider calls in a worst-case game |
| Failure classification | 100% of the provider's temporary failure classes lead to a retry or a fallback move, 100% of its permanent ones to errored, and every other provider failure to errored as well (AC-10b), as listed in design | slice tests, one per failure class |
| Key confidentiality | 0 occurrences of the key, whole or in part, in logs, events, session details or the page; "in part" means any 4 or more consecutive characters of the key | test runs a full model game with a generated sentinel key whose characters cannot collide with normal output (UUIDs, log text), and searches every captured output for any 4-character run of it |
| Shutdown | a model wait interrupted by shutdown never produces a fallback move or an engine call; otherwise the session ends exactly as any other session does at shutdown (auto-play-game), with no new rule; the service stops ≤ 2 s after the shutdown signal, even while a model player is thinking | slice test interrupting a session mid-thinking |
| Test isolation | 0 calls to the real provider from the test suite, regardless of the environment; the full suite stays ≤ 3 min | test harness blocks the real provider address; CI duration |

## 6.1 Security / privacy

- **Data classification:** confidential for the model provider key (a paid credential of the operator); public for everything else (boards, strategy and language model names, move origins).
- **Personal data touched:** none. The language model is shown only the board, the player's mark and the reason a previous answer was unusable.
- **AuthZ/AuthN impact:** no authentication is added (local demo). Checks that run: the model strategy is available only when the operator has set a key; only language models from the operator's offered list are accepted, by the page and by any other request; the model-session limit applies to every Start with a model player; the key is read only from the operator's configuration and is never accepted from a request.
- **Abuse cases:**
  - Spend spam through repeated Start: the model-session limit (5) and the thinking budget cap spend at ≤ 27 provider calls per game and ≤ 5 such games at once. The README advises the operator to set a spend cap with the provider as well (AC-14, §6).
  - Choosing an expensive or unoffered model through a crafted request: refused before a session is created (AC-03, AC-15).
  - Key leakage through logs, error reasons, session details or the page: the key is never written anywhere, and provider error text is never passed on (AC-16).
  - Injection through model output: the raw answer is never shown, logged or put into an error reason. Only a cell that passed the session's check is used (AC-06, AC-16).
  - A refused key quietly turning model games into random ones: a permanent refusal ends the session as errored and names the reason (AC-09).
- **Security review:** Required. The system handles a secret and a paid outside dependency for the first time. It is reviewed at `sdd:review` against this section.

## 7. Metrics / KPIs

- **Model-move share on the default model** — baseline: n/a (new). Target: in 10 owner-run model-against-random games with the default language model, ≥ 80% of the model player's moves have origin "model" (≤ 20% "fallback"), before submission.
- **Failure-scenario coverage** — baseline: 0%. Target: 100% of the error, invariant, authorization and cross-context ACs of this spec (AC-03, 05, 06, 07, 08, 09, 10, 10b, 11, 12, 13, 14, 15, 16, 17) have an automated test, before submission.
- **Key-leak checks** — baseline: none. Target: the sentinel-key search (§6 Key confidentiality) passes on every CI run, before submission.
- **No-key experience** — baseline: n/a. Target: one person other than the author, with no key, starts the system from the README and plays a non-model game in ≤ 10 min, and correctly explains from the page why the model strategy is unavailable, before submission.

## 8. Open questions

- [x] What typical game duration should a model-against-model game aim for, given the provider publishes no latency figures? Default now: median ≤ 45 s, measured in the owner's 10-game run (§7). — owner: candidate (take-home author), due: before `sdd:design` — **Closed by design:** median ≤ 45 s adopted ([sad §10 R-1](sad.md#10-quality-requirements)).
- [x] Which language models make up the offered list, and which is the default? Default now: 2–3 small, cheap models that support structured answers, with the cheapest as the default. — owner: candidate (take-home author), due: before `sdd:design` — **Closed by design:** `Qwen/Qwen3.5-9B` (default) and `zai-org/GLM-5.3-Flash`; the default is not the cheapest by input price, for the reason in [sad §2](sad.md#2-constraints).
- [x] What does the session do if the operator's configuration is inconsistent at start-up (a key with an empty model list, or a default that is not in the list)? Default now: refuse to start, with a plain configuration error. — owner: candidate (take-home author), due: before `sdd:design` — **Closed by design:** refuse to start ([sad §2](sad.md#2-constraints)).
- [x] Does each attempt within the thinking budget get its own time limit, so that one slow call cannot use all three attempts' time? Default now: no separate limit, so an attempt may use the whole remaining budget. Pick it against the chosen models' real latency. — owner: candidate (take-home author), due: before `sdd:design` — **Closed by design:** a 5 s attempt limit, configurable 1–10 s and never above the thinking time ([ADR-0003](adr/0003-bound-each-model-move-by-one-deadline-and-cut-the-call-in-flight-at-it.md)).
