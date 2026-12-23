---
status: Draft
owner: "candidate (take-home author)"
reviewers: ["Tech Lead", "Security Lead"]
updated_at: "2026-12-23"
feature_size: "M"
target_surfaces: [backend-service, web-frontend]  # filled in §4 — subset of: backend-service | web-frontend | mobile-app | desktop-app | cli | worker | library-sdk. Read (never re-derived) by api/sequences/tasks/plan-tests/review → _shared/surfaces.md
---

# Software Architecture Document — llm-players

<!-- 12 Arc42 sections. Empty section → <!-- N/A: <one-line reason> -->. -->
<!-- C4 Context (L1) lives inline in §3. C4 Container (L2) lives inline in §5. -->
<!-- Numbers in §10 come VERBATIM from spec.md §6 NFR — no inventing, no rounding. -->

## 1. Introduction and goals

**Intent.** A third **strategy**, "model", joins random and rule-based in `session-service`. Before each move of a player using it, a **language model** hosted by the **model provider** (Together AI, per the [idea brief](../../idea-brief.md)) is asked for one cell, within a per-move **thinking budget** (≤ 3 attempts, ≤ 10 s). When no usable answer arrives within the budget, the strategy makes its own disclosed **fallback move**. Every **confirmed move** records its **move origin**, and the game page shows it, plus a "thinking" state, live and after a reload. A permanent provider refusal ends the session as errored and names the reason. Without the operator's key the model strategy is unavailable and everything else plays as before. The engine is unchanged and stays the only authority. The work is for the hiring reviewer, who judges how a slow, paid, unreliable dependency is contained in plain sight, and for the demo viewer (spec §1–§2).

**Top quality goals (1-liners, in priority order; full scenarios in §10):**

1. **Bounded, honest containment of the provider.** Every model move ends within ≤ 3 attempts and ≤ 10 s as a model move or a fallback move. 100% of the provider's failure classes are classified: temporary → retry or fallback, permanent or unknown → errored with a named reason. ≤ 27 provider calls per game, ≤ 5 model sessions at once.
2. **The key and the provider's text stay private.** 0 occurrences of the key (not even 4 consecutive characters) in logs, events, session details or the page. Only offered language models ever reach the provider.
3. **Transparent moves.** Every confirmed move shows its origin, attempts and thinking time, live and after a reload. "Thinking" shows ≤ 500 ms after the move is asked.
4. **Reviewable without a key.** 0 test calls to the real provider, full suite ≤ 3 min, and non-model sessions unchanged (≤ 15 s per game).

When goals conflict, the lower number wins. For example, the page says "the model provider refused the key" and never shows the provider's own, more detailed error text (goal 2 over goal 3). The auto-play-game goals still hold for everything this feature does not change, above all its goal 1: the engine is the one owner of game state (AC-11).

**Stakeholders.**

| Role | Interest | Sign-off owner? |
|---|---|---|
| demo viewer | Chooses a model player and its language model, presses Start, watches move origins and the thinking state (US-01..US-06) | No |
| hiring reviewer | Judges the containment from the page, the code and the tests. Runs everything without a key (US-05..US-09) | No |
| operator | Sets the model provider key, the offered language models with one default, and optionally lower limits (US-10) | No |
| Security Lead | Reviews the key, provider-text and spend controls (spec §6.1) at `sdd:review` | Yes (security) |
| candidate (take-home author), acting as Architect / Tech Lead | Owns the design. Approves the SAD and its ADRs | Yes |

<!-- Decision overrides (¶4) — populated by the critic resolution loop, empty otherwise. -->

- **Decision override (critic pass, 2026-12-23): provider failures are classified by HTTP status alone.** Spec §1 "Model provider documentation" says a status alone is not enough, because a rate limit and exhausted credit can share one. Together AI gives them distinct statuses (429 and 402), and leaves the error `type` / `code` values undocumented (§2), so reading them would mean guessing and reading provider text (quality goal 2). Decided in [ADR-0004](adr/0004-classify-provider-failures-by-http-status-and-treat-anything-unlisted-as-unexpected.md); the residual risk is in §11.

## 2. Constraints

**Technical.**
- Java 21 via the Gradle toolchain (project [ADR-0001](../../adr/0001-java-spring-boot-gradle.md)). Spring Boot 4.2.1 (Spring Framework 7): MVC on virtual threads, `SseEmitter` for push, `RestClient` on the JDK `HttpClient` for outbound HTTP, Actuator health. Spotless + google-java-format.
- Datastore: none. In-memory `ConcurrentHashMap` repositories with an atomic `compute` per aggregate. A restart loses everything, and each service runs as a single instance (project [ADR-0003](../../adr/0003-in-memory-state.md)).
- Two independent services with no shared code and a light hexagonal layout, `domain → app → adapters → config` (project [ADR-0002](../../adr/0002-two-independent-services-hexagonal-light.md)). `AdaptersLayeringTest` enforces the dependency rule. This feature changes `session-service` and its page only. `engine-service` is untouched.
- **No new runtime dependency.** The provider is called through a `RestClient` built the same way as `EngineClient` (explicit connect and read timeouts, every response classified), with its own request and response records. There is no provider SDK and no AI framework, so the timeouts, the attempts and what reaches the logs stay in this code, where the reviewer can read them.
- Tests: JUnit 5 + AssertJ, WireMock 3.13.3 (already a test dependency) for a stubbed engine **and** a stubbed provider, Playwright page tests against a scripted `HttpServer`, and `system-tests/`.
- **The model provider: Together AI** (idea brief §3; one provider only, spec §3). From its public docs, read 2026-12-23:
  - `POST https://api.together.ai/v1/chat/completions`, `Authorization: Bearer` followed by the operator's key.
  - Documented statuses: 400 invalid request, 401 key missing or invalid, 402 payment required (credit cut-off), 403 the account may not use the model or feature, 404 unknown model or URL, 413 too large, 429 rate-limited, 500 server error, 503 temporarily unavailable, 504 timeout, 524 edge timeout, 529 model overloaded.
  - Error body: `{"error": {"message", "type", "param", "code"}}`. The `type` and `code` values for 401, 402 and 429 are not documented.
  - Rate limiting (429) and exhausted credit (402) have different statuses here.
  - Structured output (`response_format` with a JSON schema) is supported per model.
  - Hybrid thinking models (Qwen3.5 among them) think by default, and their reasoning counts against `max_tokens`. The request turns this off with `"reasoning": {"enabled": false}` (ADR-0005 amendment, found against the live provider at `ship`).
  - No `Retry-After` header and no latency figures are documented.

**Organisational.**
- One author (the candidate), no team. The deadline is still unknown, with about one week assumed (auto-play-game spec §8 OQ-1, carried in §11).
- Every provider call costs the operator money. The reviewer may have no key, so everything must build, run and test without one (spec §2, AC-18).

**Conventions.**
- [`CLAUDE.md`](../../../CLAUDE.md) and the auto-play-game SAD §8: constructor injection; config through `@ConfigurationProperties` records in `config/`, whose compact constructor checks bounds and fails start-up (the `SimulationProperties` pattern); typed domain exceptions → RFC 9457 Problem Details via the one `ProblemDetailsAdvice`; SLF4J with `sessionId` / `gameId` in MDC; test classes named `{Subject}Test`.
- Status codes: a broken business rule → **422**, a conflict with a resource's state → **409**, a malformed request → 400. So "language model not offered", "no model provider key is configured", "a language model named for a non-model player" and "model-session limit reached" are 422, like the existing unknown-strategy and running-session-limit refusals (the user's API status rule). The `api` stage fixes the Problem types.
- The key comes **only** from configuration, bound from an environment variable with no default value in `application.yml`. It is never read from a request (spec §6.1).

**Regulatory / external.**
- The model provider key is confidential: a paid credential of the operator (spec §6.1). Everything else is public data.
- The language model is shown only the board, the player's mark and why its previous answer was unusable. No personal data reaches the provider.
- Security review is required at `sdd:review` against spec §6.1, the first time the system handles a secret and a paid outside dependency.

**Pinned product parameters** (close spec §8 OQ-2 and OQ-3, both due "before `sdd:design`"):
- **Offered language models (shipped default, the operator may replace it):** `Qwen/Qwen3.5-9B` (**default**) and `zai-org/GLM-5.3-Flash`, both marked as supporting structured output. Qwen3.5-9B is the default, although GLM-5.3-Flash is $0.02 per million input tokens cheaper ($0.17 / $0.25 vs $0.15 / $0.50 per 1M input / output tokens, undated). It is the only one confirmed small, and Together's own structured-output example runs it with reasoning switched off, which matters more for the 10 s budget than a fraction of a cent per game. A move is about 150 input tokens and a few output tokens, so a worst-case game (27 calls) costs well under one cent with either. Availability and prices are checked in the owner's 10-game KPI run (spec §7, §11).
- **Inconsistent configuration refuses start-up** with a plain configuration error that never contains the key. This covers a key with an empty model list, a default that is not in the list, a duplicate or blank model name, and any limit outside its bounds (attempts 1–3, thinking time 1–10 s, model-session limit 1–5; spec §6). **No key is not an error.** It is the normal "model strategy unavailable" mode (AC-13), and the model list is then not checked against a key.

## 3. Context and scope

A demo viewer opens the same single game page, chooses a strategy for X and for O and, for a model player, one of the operator's offered language models, presses Start and watches the game play out with each move's origin. An operator starts the system with their own model provider key and offered list, or with no key at all. A hiring reviewer reads the code and tests, runs them with no key, and inspects session details over HTTP. The system boundary is unchanged: `engine-service` and `session-service` plus the page that `session-service` serves. What is new is **the first outside system**. `session-service` calls the model provider over the public internet, and only from a model player's move.

<!-- brownfield: auto-play-game shipped — session-service has a synchronous Strategy port (Cell choose(Board, Player)) with random and rule-based in a StrategyCatalog, one virtual-thread loop per session (choose → submit with retry → record → pace), SessionFeed SSE with replay, an atomic running-session counter in InMemorySessionRepository, SimulationProperties validated in its compact constructor, EngineClient on RestClient + JDK HttpClient. No secret handling exists anywhere. docs/architecture-map.md is still greenfield-bootstrap (reflects 4f87a86); this SAD cites the code directly. -->

**External systems (in / out):**

| Actor or system | Type | Interaction |
|---|---|---|
| demo viewer | Person | Opens the game page in a desktop browser, chooses strategies and a language model per model player, presses Start, watches moves, their origins and the thinking state. Never places a move |
| hiring reviewer | Person | Runs `./run.sh` and `./gradlew test`, usually with no key. Reads session details (now with move origins) and the engine's game over HTTP |
| operator | Person | Starts the system and sets its configuration: the model provider key (environment only), the offered language models with one default, and optionally lower limits. Never uses the page to do so |
| model provider (Together AI) | System (external, paid) | Receives one chat-completion request per attempt from `session-service`: the chosen offered language model, the board, the player's mark and, on a retry, why the last answer was unusable. Returns an answer or an error. Never sees the session, the engine or any id |

**Trust boundary.**
- The model provider sits **outside** it. Everything it returns is untrusted input. An answer counts only after it passes the session's own check (exactly one empty cell, AC-06). The raw answer and the provider's error text never reach the page, a move event, session details or a log line (AC-16).
- The key crosses the boundary in exactly one place: the `Authorization` header of requests to the configured provider base URL.
- In every test the base URL points at a local stub, and the real provider host is unreachable from the test JVMs: they resolve it to an unroutable address through a test-only hosts file (§8, spec §6 Test isolation).
- The engine's trust position is unchanged (auto-play-game §3): a language model's cell is a proposed move, and the engine rules on it like any other (AC-11).

**C4 Context (L1):**

```mermaid
C4Context
    title llm-players - System Context

    Person(viewer, "demo viewer", "Chooses strategies and a language model per model player, presses Start, watches moves and their origins")
    Person(reviewer, "hiring reviewer", "Runs the system and the tests without a key, inspects session details and engine game state")
    Person(operator, "operator", "Starts the system with an optional model provider key and the offered language models")

    System(ttt, "Distributed Tic Tac Toe", "Two services play a game automatically; a model player asks a language model for each move; a single page shows confirmed moves and their origins live")
    System_Ext(provider, "model provider (Together AI)", "Hosted, paid language models behind a chat-completions API")

    Rel(viewer, ttt, "Starts a session and watches it", "Browser, HTTP + server-sent events")
    Rel(reviewer, ttt, "Runs, tests, inspects session details and engine game state", "Shell, HTTP/JSON")
    Rel(operator, ttt, "Sets the key, the offered language models and lower limits", "Environment, application configuration")
    Rel(ttt, provider, "Asks a language model for one cell, up to 3 attempts per move", "HTTPS/JSON, bearer key")
```

## 4. Solution strategy

**Top strategic choices (the seeds for ADRs):**

1. **Target surfaces: `[backend-service, web-frontend]`, engine untouched** ([ADR-0001](adr/0001-extend-the-session-service-and-the-game-page-and-leave-the-engine-unchanged.md)). `session-service` gains the model strategy, the provider client, the model-session limit and the move origin. The game page gains the language model pickers, the "unavailable" state, the origin column and the thinking state: `ux-flows.md` SCR-01 and SCR-02, which carry AC-01, AC-04, AC-13, AC-14, AC-17 and AC-19. `engine-service` gets no change at all, and a model's cell reaches it as an ordinary sequenced move (AC-11, quality goal 1).
   - *UI architecture (inline, no ADR):* the page stays the client-rendered static `index.html` with inline vanilla JS, `fetch` and `EventSource` (auto-play-game [ADR-0002](../auto-play-game/adr/0002-render-the-game-page-client-side-from-sse-events.md)). A framework is excluded by the no-toolchain constraint (CLAUDE.md §UI). No state management or routing: still one page and one followed session.
2. **Widen the `Strategy` port to return a proposed move with its origin** ([ADR-0002](adr/0002-widen-the-strategy-port-to-return-a-proposed-move-with-its-origin.md)). `choose(board, me)` returns a `ProposedMove` (cell plus `MoveOrigin`) and may throw a typed `StrategyFailure` carrying an `ErrorReason`. random and rule-based return origin "strategy". The model strategy waits on the session's own virtual thread, which is cheap (auto-play-game ADR-0004). The simulation loop handles every strategy the same way: a failure ends the session as errored with its reason, and a proposed move goes to the engine. This is the spec's central claim, that the port really extends (spec §1). No `instanceof` on the strategy kind appears in the loop.
3. **Bound each model move by one deadline and cut the call in flight at it** ([ADR-0003](adr/0003-bound-each-model-move-by-one-deadline-and-cut-the-call-in-flight-at-it.md)).
   - The thinking budget starts when the move is asked, right after the previous confirmed move or right after the game is created for move 1 (AC-17). It allows ≤ 3 attempts and ≤ 10 s.
   - Each attempt waits at most **min(attempt limit, time left)**. The attempt limit is 5 s by default, configurable 1–10 s and never above the thinking time (closes spec §8 OQ-4).
   - The call runs on a helper virtual thread, and the session thread waits on it with a timeout. At the deadline the call is cancelled and any later answer is ignored (AC-07).
   - An interrupt from shutdown ends the wait with no fallback move and no engine call (spec §6 Shutdown).
   - Move 1 is still sent at once, with no pause, as today. For moves 2 onwards the pause before the move is sent is `max(0, pace − thinking time)` (AC-17). Every strategy now follows "choose, then pause the remainder". Random and rule-based choose in about no time, so their pace is the same as before.
4. **Classify provider failures by HTTP status, and treat anything unlisted as an unexpected failure** ([ADR-0004](adr/0004-classify-provider-failures-by-http-status-and-treat-anything-unlisted-as-unexpected.md)).
   - *Temporary*, which uses one attempt (AC-08): no connection, the attempt timed out, 429, 500, 503, 504, 524, 529.
   - *Permanent*, which ends the session as errored at once with no fallback (AC-09): 401 → "the model provider refused the key"; 402 → "the model provider credit is exhausted"; 403 and 404 → "the chosen language model is not available to this key".
   - *Unexpected*, which also ends it as errored at once (AC-10b): every other status, and a 200 whose body is not a chat completion → "the model provider failed unexpectedly". A fault in our own model-strategy code → "the model strategy failed".
   - A 200 carrying one message, even an empty, cut-off or refusing one, is an **answer** for the reader to judge (AC-05, AC-10b).
   - The error body's `message`, `type` and `code` are never read: Together does not document their values, and its text is untrusted (AC-16).
5. **Ask for the cell as a JSON object and read it strictly** ([ADR-0005](adr/0005-ask-for-the-cell-as-a-json-object-and-read-it-strictly.md)).
   - Every request carries a strict JSON schema, `{"cell": integer 1..9}` with no other property. The prompt also states it, and shows the board numbered 1–9 row by row, the player's mark and, on a retry, why the last answer was unusable.
   - A pure `AnswerReader` in `domain` trims leading and trailing whitespace and line breaks, and nothing else. It then requires exactly one JSON object with exactly one integer property `cell` in 1..9, naming an empty cell. Anything else is unusable, with a specific reason fed into the next attempt (AC-05, AC-06).
6. **Carry the move origin on every confirmed move and derive the thinking state on the page** ([ADR-0006](adr/0006-carry-the-move-origin-on-every-confirmed-move-and-derive-the-thinking-state-on-the-page.md)).
   - `ConfirmedMove` gains its `MoveOrigin`, and so do the `move` event and the session details. The existing replay-on-subscribe (auto-play-game ADR-0006) gives AC-12 for free, and an identical retry records the origin once.
   - The page shows "X is thinking" (or O) whenever the session is running and the player to move uses the model strategy, from Start or from the previous `move` event. No new SSE event type is added.
   - The strategies response tells the page whether the model strategy is available, the reason if it is not, and the offered language models in order with the default (AC-13, AC-19). The `api` stage fixes the shape.

Each tactical decision in later sections should trace to one of these seeds. A tactical decision that *contradicts* a strategic choice is a red flag and belongs in §11.

## 5. Building block view

The feature keeps the project's **light hexagonal** layout (project [ADR-0002](../../adr/0002-two-independent-services-hexagonal-light.md)) and adds no module or service. It extends `session-service` and its page, and `engine-service` is unchanged (ADR-0001).
- The rules that must be provable without Spring or a network live in `session-service/domain`: the widened port, the origin, the thinking budget and the answer reader.
- The model strategy lives in `app`, because it orchestrates a port (`LanguageModel`), a `Clock` and a helper thread. This mirrors how `SimulationRunner` uses `EnginePort`.
- The only code that knows Together AI's wire format is one outbound adapter, `adapters/out/model/`, the twin of `adapters/out/engine/`.
- `StrategyCatalog` stops constructing its strategies itself. `config` builds the strategy list and hands it in: random, rule-based and, only when a key is configured, one model strategy per offered language model. So `domain` never depends on `app`, and `AdaptersLayeringTest` keeps passing.

**Internal decomposition** (new = **bold**, changed = *italic*; names are indicative, `tasks` fixes the files):

```
session-service/src/main/java/com/tictactoe/session/
├── domain/
│   ├── *Session*                 + language model per player (null for a non-model player); record(…) takes the move's origin
│   ├── *ConfirmedMove*           + MoveOrigin (ADR-0006)
│   ├── **MoveOrigin**            kind STRATEGY | MODEL | FALLBACK, attempts, thinking time, fallback reason (AC-04)
│   ├── **LanguageModelName**     an offered model's id, validated against the offered list
│   ├── *ErrorReason*             + provider key refused / credit exhausted / model not available (AC-09),
│   │                             provider failed unexpectedly / model strategy failed (AC-10b), each with its plain message
│   ├── **ThinkingBudget**        deadline = asked-at + thinking time, attempts, cause of the last failure (ADR-0003)
│   ├── **AnswerReader**          strict JSON {"cell": 1..9} → empty cell or an unusable reason (ADR-0005)
│   ├── **typed exceptions**      language model not offered / not allowed for this strategy (AC-03), model unavailable:
│   │                             no key (AC-13), model-session limit reached (AC-14)
│   └── strategy/
│       ├── *Strategy*            ProposedMove choose(Board, Player) throws InterruptedException (ADR-0002)
│       ├── **ProposedMove**, **StrategyFailure**
│       ├── *RandomStrategy*, *RuleBasedStrategy*   return origin STRATEGY
│       └── *StrategyCatalog*     injected strategies; resolves (strategy, language model); knows model availability
├── app/
│   ├── **ModelStrategy**         implements Strategy: prompt → attempt on a helper virtual thread → AnswerReader →
│   │                             model move, retry with reason, fallback, or StrategyFailure (ADR-0003, ADR-0004)
│   ├── **LanguageModel** (port)  ModelOutcome ask(LanguageModelName, ModelPrompt)
│   ├── **ModelOutcome**          sealed: Answer(text) | Temporary(cause) | Permanent(kind) | Unexpected (ADR-0004)
│   ├── *CreateSession*           validates language models and the no-key rule; reserves a model-session slot (AC-03, AC-13, AC-14)
│   └── *SimulationRunner*        choose → pause (none for move 1, else max(0, pace − thinking time)) → submit → record with origin;
│                                 StrategyFailure → errored with its reason (AC-10, AC-17)
├── adapters/in/web/              *DTOs*: language model per player in create + details, origin on each move,
│                                 model availability + offered list in the strategies response; *ProblemDetailsAdvice*: new 422s
├── adapters/out/model/           **TogetherLanguageModel** (RestClient, explicit timeouts, status classification) + request/response records
├── adapters/out/memory/          *InMemorySessionRepository*: model-session counter reserved and released with the running-session slot
└── config/                       **ModelProperties** (key, base URL, offered list + default, attempts, thinking time, attempt limit,
                                  model-session limit; validated in the compact constructor), *SessionConfig* wiring
session-service/src/main/resources/static/index.html   *language model pickers, unavailable state, origin column, thinking state*
```

**C4 Container (L2):** <!-- one Container per declared target_surface: session-service (backend-service), Game page (web-frontend); engine-service is an unchanged neighbour -->

```mermaid
C4Container
    title llm-players - Containers

    Person(viewer, "demo viewer", "Chooses strategies and language models, presses Start, watches origins and thinking")
    Person(reviewer, "hiring reviewer", "Runs tests without a key, inspects session details")
    Person(operator, "operator", "Sets the key, the offered language models and lower limits")

    Container_Boundary(ttt, "Distributed Tic Tac Toe") {
        Container(page, "Game page", "Static HTML + vanilla JS, EventSource", "web-frontend: model and language model pickers, origin per move, thinking state; served by session-service")
        Container(session, "session-service", "Java 21, Spring Boot 4 MVC, virtual threads, port 8080", "backend-service: sessions, strategies incl. the model strategy and its thinking budget, provider client, limits, SSE feed")
        ContainerDb(sessionStore, "Session store", "In-process ConcurrentHashMap", "Sessions with language model per player, confirmed moves with origin, running and model-session counters")
        Container(engine, "engine-service", "Java 21, Spring Boot 4 MVC, port 8081", "Unchanged: games, sequenced idempotent move checks, win and draw")
    }

    System_Ext(provider, "model provider (Together AI)", "Hosted, paid language models, chat-completions API")

    Rel(viewer, page, "Uses", "Desktop browser")
    Rel(page, session, "Reads offered strategies and models, creates and starts a session, follows its stream", "HTTP/JSON, text/event-stream")
    Rel(reviewer, session, "Fetches session details with move origins", "HTTP/JSON")
    Rel(operator, session, "Configures key, offered models, limits", "Environment, application.yml")
    Rel(session, sessionStore, "Reads and writes, atomic per session")
    Rel(session, engine, "Creates a game, submits sequenced moves", "HTTP/JSON, timeouts + bounded retry")
    Rel(session, provider, "Asks the chosen language model for one cell, at most 3 attempts per move", "HTTPS/JSON, bearer key, timeouts")
```

## 6. Runtime view

design seeds the three flows that carry the §4 strategy. The `sequences` stage then covers every §5 AC with a flow or a branch. Participants are the §5 containers. Messages are semantic: endpoints, status codes and payload shapes arrive at the `api` stage. Auto-play-game's flows (engine failures, reconnect, the engine's move checks) still hold unchanged and are not redrawn.

**Critical flow 1: Start a session with a model player (AC-01, AC-03, AC-13, AC-14, AC-19; ADR-0002, ADR-0006)**

```mermaid
sequenceDiagram
    actor Viewer as demo viewer
    participant Page as Game page
    participant Session as session-service
    Viewer->>Page: opens the game page
    Page->>Session: which strategies and language models are offered
    alt no model provider key is configured (AC-13)
        Session-->>Page: random and rule-based, model unavailable, reason no key is configured
        Page-->>Viewer: model shown as unavailable with its reason, no language model list
    else a key is configured (AC-19)
        Session-->>Page: random, rule-based and model, the offered language models in order, the default
        Page-->>Viewer: a language model picker per model player, default pre-selected
    end
    Viewer->>Page: model with the default language model for X, random for O, presses Start
    Page->>Session: create a session with these strategies and language models
    alt a language model is not offered, missing, or named for a non-model player (AC-03)
        Session-->>Page: refused, the offered language models listed, no session created
    else the model strategy is requested but no key is configured (AC-13)
        Session-->>Page: refused, no model provider key is configured, no session created
    else the running-session or model-session limit is reached (AC-14)
        Note over Session: both slots are reserved in one atomic step, or neither
        Session-->>Page: refused, too many games with a language model are running
    else accepted
        Session-->>Page: session created, naming the language model chosen for X
        Page->>Session: start its simulation
        Session-->>Page: started, no wait for any provider call
        Page-->>Viewer: SCR-02, X shown as thinking at once (derived on the page)
    end
```

**Critical flow 2: One model move within its thinking budget (AC-04, AC-05, AC-06, AC-07, AC-08, AC-17; ADR-0003, ADR-0004, ADR-0005)**

```mermaid
sequenceDiagram
    actor Viewer as demo viewer
    participant Page as Game page
    participant Session as session-service
    participant Provider as model provider
    participant Engine as engine-service
    Note over Session: the previous move was just confirmed, or the game was just created for move 1
    Note over Session: the model strategy asks at once, the thinking budget starts (3 attempts, 10 s)
    loop while attempts and time are left
        Session->>Provider: the board, the mark, the strict cell schema, and the last unusable reason if any
        alt an answer that names exactly one empty cell (AC-05, AC-06)
            Provider-->>Session: answer
            Note over Session: proposed move with origin model, attempts used, thinking time
        else an answer that is unusable, e.g. occupied, off the board, extra text (AC-05, AC-06)
            Provider-->>Session: answer
            Note over Session: one attempt used, the reason goes into the next prompt, no error shown
        else a temporary failure: no answer within the attempt limit, rate-limited, overloaded, internal (AC-08)
            Provider--xSession: failure, or the wait is cut and the call cancelled
            Note over Session: one attempt used, asked again at once
        end
    end
    opt the attempts or the time ran out (AC-07)
        Note over Session: fallback move, a random empty cell, with one plain reason, later answers ignored
    end
    Note over Session: pause for the pace minus the thinking time, never below zero (AC-17)
    Session->>Engine: submit the proposed move with its move number
    Engine-->>Session: confirmation
    Session->>Session: record the confirmed move with its origin under the session lock
    Session-->>Page: move event with the origin, attempts and thinking time (AC-04)
    Page-->>Viewer: row with its origin, the next model player shown as thinking
```

**Critical flow 3: The provider refuses or fails, or the engine refuses the model's move (AC-09, AC-10, AC-10b, AC-11; ADR-0002, ADR-0004)**

```mermaid
sequenceDiagram
    participant Page as Game page
    participant Session as session-service
    participant Provider as model provider
    participant Engine as engine-service
    Session->>Provider: ask for one cell
    alt the key is refused, the credit is exhausted, or the model is not available to this key (AC-09)
        Provider-->>Session: permanent refusal
        Session->>Session: end the session as errored at once, no fallback move, no engine call
        Session-->>Page: errored event naming which of the three it was, in the system's own words
    else any other provider failure, or a fault in the model strategy itself (AC-10b)
        Provider-->>Session: unlisted failure, or the strategy code fails
        Session->>Session: end the session as errored at once, no fallback move
        Session-->>Page: errored event, the model provider failed unexpectedly, or the model strategy failed
    else a usable answer or a fallback move is proposed
        Provider-->>Session: answer
        Session->>Engine: submit the proposed move
        alt the engine refuses it, or stays unreachable beyond the retry budget (AC-11)
            Engine-->>Session: refusal or no answer
            Session->>Session: end the session as errored exactly as for any other strategy
            Session-->>Page: errored event naming the engine, the model is not asked again
        else confirmed
            Engine-->>Session: confirmation
            Session-->>Page: move event with its origin
        end
    end
    Note over Page: the board stays at the last confirmed move, and no reason quotes the provider (AC-10, AC-16)
```

### Flow 4: Model against model, played to its end (AC-02, AC-15, AC-16)

Drawn by `sequences` with generic participants. `<service> game authority` is the engine-side service that rules on moves (unchanged, ADR-0001). The other `<service>` owns sessions and strategies.

```mermaid
sequenceDiagram
    autonumber
    actor U as <user>
    participant UI as <ui>
    participant S as <service>
    participant D as <data-store>
    participant X as <external-system>
    participant G as <service> game authority

    Note over U,S: Precondition: a key is configured and at least two language models are offered (AC-02, AC-19)
    U->>UI: chooses model with offered model A for X, model with offered model B for O, presses Start
    UI->>S: create a session with both strategies and their language models
    S->>S: check A and B against the offered list (AC-03, AC-15)
    S->>D: reserve a running slot and a model-session slot in one atomic step
    Note over S,D: persists session with its language model per player, model-session count
    D-->>S: reserved
    S-->>UI: session created, naming model A for X and model B for O
    UI->>S: start its simulation
    S->>G: create a game
    G-->>S: game created
    S-->>UI: started
    UI-->>U: X shown as thinking
    loop each move until a win or a draw
        S->>X: ask only the mover's own model, A on turns of X and B on turns of O, for one cell
        Note over S,X: the request names only that offered model and carries the key only in its authorization header (AC-15, AC-16)
        X-->>S: answer, retried or replaced by a fallback move within the thinking budget as in flow 2
        S->>G: submit the proposed move with its move number
        G-->>S: confirmation with the game status
        S->>D: record the confirmed move with its origin
        Note over S,D: persists confirmed move with its move origin, keyed by session and move number
        S-->>UI: move event with origin, attempts and thinking time
        UI-->>U: row with its origin, the other model player shown as thinking
    end
    alt the game ends with a win or a draw (AC-02)
        S->>D: mark the session finished and release both slots in one atomic step
        Note over S,D: persists session status finished, model-session count released
        S-->>UI: finished event with the result
        UI-->>U: result shown as before, every row keeps its origin
    else a permanent refusal, an unexpected failure or an engine failure
        S->>D: mark the session errored and release both slots, as in flow 3
        Note over S,D: persists session status errored with its reason
        S-->>UI: errored event, the reason names its source and never quotes the provider (AC-10, AC-16)
    end
    Note over U,S: Postcondition: every model move of X came from A and every one of O from B, and no unoffered model was ever named to the provider
```

### Flow 5: A reload, a second tab or the session details show the same origins (AC-12, AC-10, AC-16)

The page reads a session only through its stream, which replays the confirmed moves on every subscription (auto-play-game ADR-0006). A hiring reviewer reads the session details directly.

```mermaid
sequenceDiagram
    autonumber
    actor U as <user>
    participant UI as <ui>
    participant C as <client>
    participant S as <service>
    participant D as <data-store>

    Note over U,S: Precondition: a session, with or without a model player, has confirmed moves 1 to N, each recorded with its move origin
    alt the demo viewer reloads the page or opens the session link in another tab
        U->>UI: reloads, or opens the link
        UI->>S: follow the session stream from the start
        S->>D: read the session with its confirmed moves and their origins
        D-->>S: moves 1 to N with origins, the session status and any error reason
        S-->>UI: replayed move events 1 to N, each with the origin, attempts and thinking time it had live
        S-->>UI: the terminal finished or errored event if the session has ended, else live events follow
        UI-->>U: every row shows the same origin as live, and a running model player to move is shown as thinking again
    else the stream drops and the page reconnects from the last move it saw
        UI->>S: follow the stream again from the last seen move number
        S->>D: read the confirmed moves after it
        D-->>S: only the missed moves, with their origins
        S-->>UI: the missed move events, each with its origin, none repeated
    else a hiring reviewer asks for the session details
        C->>S: fetch the session details
        S->>D: read the session with its confirmed moves
        D-->>S: session and moves
        S-->>C: the language model per player, each move with its origin, attempts and thinking time, and the reason if errored
    end
    opt a move's confirmation was retried after a timeout
        Note over S,D: the identical retry got the original confirmation back, so the move was recorded once with one origin
    end
    opt the session ended as errored, or a move fell back, because of the model provider
        Note over S,UI: the replayed reason names the model provider, never the engine, in the system's own words (AC-10, AC-16)
    end
    Note over U,S: Postcondition: no confirmed move is missing its origin, and none is shown twice
```

### Cross-cutting: Shutdown while a model player is thinking (spec §6 Shutdown; ADR-0003)

Today the session threads are interrupted on shutdown, and an interrupted simulation just stops (auto-play-game ADR-0004). This flow shows that a model wait follows the same rule and adds nothing to it.

```mermaid
sequenceDiagram
    autonumber
    participant O as <client>
    participant UI as <ui>
    participant S as <service>
    participant X as <external-system>
    participant G as <service> game authority

    Note over O,S: Precondition: a session with a model player is running, and its model strategy is awaiting an attempt within the thinking budget
    S->>X: ask the language model for one cell (attempt in flight on a helper thread)
    O->>S: shutdown signal
    S->>S: interrupt every session thread, the waiting model strategy included
    S->>X: cancel the attempt in flight, and ignore any later answer
    alt the wait is interrupted before the thinking budget ran out
        Note over S: no fallback move, no engine call, the move is never sent
    else the budget ran out at the same moment
        Note over S: the interrupt wins, so still no fallback move and no engine call
    end
    S-->>UI: open streams close, as for any other session at shutdown
    Note over S,G: the engine receives nothing more from this session
    Note over O,S: Postcondition: the service has stopped within 2 s of the signal, no move was made up, and the in-memory session is gone with the process, as before
```

### Coverage of user stories and acceptance criteria

Checked by `sequences` on 2026-12-23 against spec §4 and §5. Every user story has a flow, and every AC is shown by a flow, a branch or an explicit N/A.

| User story | Realised by |
|---|---|
| US-01 Choose a model player | Flow 1, Flow 4 |
| US-02 Watch where each move came from | Flow 2, Flow 4, Flow 5 |
| US-03 Finish the game despite bad answers | Flow 2 |
| US-04 Be told when the provider refuses | Flow 3, Flow 5 (the reason after a reload) |
| US-05 Run without a key | Flow 1 (no-key branches) |
| US-06 Keep spend bounded | Flow 1 (limit branch), Flow 4 (atomic slot reservation and release) |
| US-07 Keep the key private | Flows 3, 4 and 5 (notes), plus the §8 Secrets row |
| US-08 Engine stays the only authority | Flow 3 (engine-refusal branch) |
| US-09 Verify failure handling without a key | N/A at runtime: AC-18 is a property of the test run (§8 Test isolation, ADR-0007) |
| US-10 Offer models with my own key | Flow 1 (offered-list branch, AC-19) |

| AC | Shown by |
|---|---|
| AC-01 | Flow 1, accepted branch |
| AC-02 | Flow 4 |
| AC-03 | Flow 1, refused branch. Flow 4 step "check A and B against the offered list" |
| AC-04 | Flow 2, final move event. Flow 4 loop |
| AC-05 | Flow 2, usable and unusable branches |
| AC-06 | Flow 2, usable and unusable branches |
| AC-07 | Flow 2, fallback `opt` |
| AC-08 | Flow 2, temporary-failure branch |
| AC-09 | Flow 3, permanent-refusal branch |
| AC-10 | Flow 3, closing note. Flow 5, provider-reason `opt` |
| AC-10b | Flow 3, unlisted-failure branch |
| AC-11 | Flow 3, engine-refusal branch |
| AC-12 | Flow 5 |
| AC-13 | Flow 1, both no-key branches |
| AC-14 | Flow 1, limit branch |
| AC-15 | Flow 4, note on the provider request. Flow 1, AC-03 branch (refused before any call) |
| AC-16 | Cross-cutting, not one flow: notes in Flows 3, 4 and 5, plus the §8 Secrets and Untrusted provider output rows |
| AC-17 | Flow 2, pause note |
| AC-18 | N/A at runtime: the tests never call the provider, a build and test-time property (§8 Test isolation, ADR-0007) |
| AC-19 | Flow 1, key-configured branch |
| spec §6 Shutdown (NFR) | Cross-cutting: Shutdown while a model player is thinking |

**Flagged by `sequences` (flag only, nothing decided here):**
- **Two naming styles in §6.** Flows 1–3, seeded by `design`, name the §5 containers. Flows 4–6 use the generic runtime-view vocabulary, and `<service> game authority` stands for the unchanged engine-service. If one style is wanted, `design` should reconcile them. No new participant is introduced: every participant maps to a §5 container or the external provider.
- **ADR-0003 does not say which wins when shutdown and the deadline coincide.** The shutdown flow assumes the interrupt wins (no fallback move, no engine call), as spec §6 Shutdown requires. Worth one sentence in ADR-0003 through `decide-adr` or a manual edit, and one test in `plan-tests`.
- **Persist notes for `data-model`:** the session with its language model per player; the model-session count, reserved and released in the same atomic step as the running slot; each confirmed move with its move origin, keyed by session and move number; the session status with its error reason. All of it stays in the existing in-memory per-session store (project ADR-0003). Reads are by session id, plus the moves after a given move number for replay, which the store already serves.
- **Order.** The new flows are appended after the design-seeded ones and not interleaved by user story, so the existing blocks stay as they are.

## 7. Deployment view

The topology is unchanged from auto-play-game §7: two JVM processes, one instance each, with the simulation loops and now the model strategies running inside `session-service` on virtual threads. `./run.sh` is the primary path and `docker compose up --build` is verified in CI only. Three things change:

- **The key comes only from the environment.** `MODEL_PROVIDER_KEY` is bound into `ModelProperties` through `model.api-key: ${MODEL_PROVIDER_KEY:}`: an empty placeholder, never a value, in `application.yml`.
  - `run.sh` inherits it from the operator's shell. `docker-compose.yml` passes it to the session container only (`MODEL_PROVIDER_KEY: ${MODEL_PROVIDER_KEY:-}`), and it is never baked into an image or written to a file.
  - CI sets no key, so CI always runs the no-key path plus the stubbed-provider tests.
  - The neutral name is deliberate: a `TOGETHER_API_KEY` already in a reviewer's shell is never picked up on its own, so the paid mode is always an explicit choice. The README says so.
- **New egress.** Only from `session-service`, to `https://api.together.ai` on 443. The base URL is configuration (`model.base-url`) so that tests can point it at a local stub. The engine has no route to the provider and needs none.
- **No new process, port or volume.** The provider adapter, the model-session counter and the thinking budgets all live in the existing `session-service` process.

```mermaid
flowchart LR
    subgraph host["operator's machine: ./run.sh (primary) or docker compose (CI-verified)"]
        S["session-service :8080<br/>page + API + simulation loops + model strategies"] -->|"HTTP/JSON, ENGINE_BASE_URL"| E["engine-service :8081"]
    end
    K["MODEL_PROVIDER_KEY<br/>(environment only, optional)"] -.-> S
    S -->|"HTTPS 443, bearer key, only for a model player's move"| P["model provider<br/>api.together.ai"]
    B["desktop browser / reviewer shell"] --> S
```

**Monitoring:**
- **Health:** Actuator health as before. The provider is deliberately **not** part of health: start-up and health never call it (spec §3, no key check before a game).
- **Logs** (SLF4J, `sessionId` / `gameId` in MDC):
  - one INFO line per model attempt with the move number, the attempt number, its outcome class (usable / unusable with its reason / temporary with its cause / permanent kind / unexpected) and its duration;
  - one INFO line per fallback move with its reason;
  - one per errored session with its reason, as before.
  - Never the key, the prompt, the raw answer or the provider's error text (AC-16, §8).
- **Live counters:** the strategies response says whether the model strategy is available. The `move` events carry the attempts and the thinking time, so the owner's 10-game KPI run (spec §7) can be read off the stream or the session details without a metrics backend.
- No metrics backend, tracing or alerting, as in auto-play-game.

**Scaling thresholds:**
- **≤ 5** sessions with a model player created or running at once (configurable 1–5), inside the running-session limit of **100**. The 6th Start with a model player is refused (AC-14).
- Each model session awaits at most one call at a time, so there are **≤ 5** awaited calls. A call cut at its attempt limit or the deadline is abandoned, not awaited, and ends at the latest when the client's read timeout (= the attempt limit) fires (ADR-0003). So a session has **≤ 2** provider requests open at once, and **≤ 10** in total, each on its own helper virtual thread. A game makes **≤ 27** provider calls (9 moves × 3 attempts).
- Worst case per game: **≤ 100 s** with a healthy engine (9 × 10 s thinking plus pace and engine time, spec §6). The 20-min retention of auto-play-game still applies to model sessions, which are a few KB larger (one origin per move).

## 8. Crosscutting concepts

Default = the repo's conventions ([`CLAUDE.md`](../../../CLAUDE.md)) and the auto-play-game SAD [§8](../auto-play-game/sad.md#8-crosscutting-concepts), which still hold for everything this feature does not change. Rows marked *feature* are this feature's additions.

| Concept | Convention | Where defined |
|---|---|---|
| Logging | SLF4J with `sessionId` / `gameId` in MDC, as before. *Feature:* one INFO line per model attempt (move number, attempt, outcome class, duration), one per fallback move with its reason. **Never** the key, the prompt, the raw answer or the provider's error text (AC-16) | auto-play-game §8 + §7 here |
| Secrets (*feature*) | The key lives only in an `ApiKey` value type whose `toString` is `ApiKey[redacted]`. It has no getter except one package-private accessor used by the adapter to set the `Authorization` header. `ModelProperties` holds an `ApiKey`, never a `String`, because a record's `toString` prints every field. Configuration errors name the setting, never its value. There is no HTTP wire logging for the provider client. Actuator exposes only `health`, so no `env` or `configprops` endpoint can show it. A sentinel-key test runs a full model game and searches every captured output (logs, events, details, page, error reasons) for any 4-character run of the key (spec §6 Key confidentiality) | [ADR-0007](adr/0007-hold-the-key-in-a-redacting-value-type-and-keep-every-test-off-the-real-provider.md) |
| Untrusted provider output (*feature*) | The provider's error body (`message`, `type`, `code`) is never read (ADR-0004). The raw answer exists only inside `AnswerReader` and is dropped after the check (ADR-0005). Only a checked cell and the system's own reason wording leave the strategy (AC-06, AC-16, §6.1 injection abuse case) | ADR-0004, ADR-0005 |
| Test isolation (*feature*) | Every test context sets `model.api-key` explicitly (the sentinel or empty) and `model.base-url` to a loopback WireMock. A `MODEL_PROVIDER_KEY` in the reviewer's environment therefore never changes a result. `system-tests`' `ServiceProcess` removes `MODEL_PROVIDER_KEY` from the child process's environment and passes a loopback base URL. The real provider host is also blocked: the Gradle `test` tasks, and the child JVMs that `ServiceProcess` starts, run with `-Djdk.net.hosts.file` pointing at a test-only hosts file that maps `api.together.ai` to an unroutable address (built into JDK 18+, no new dependency), so even a hard-coded URL cannot reach it. A guard in the shared test support also fails any test whose provider base URL is not loopback. Together these give 0 calls to the real provider (AC-18, spec §6 Test isolation) | ADR-0007 |
| Error handling | RFC 9457 through the one `ProblemDetailsAdvice`. Business-rule refusals are 422, state conflicts 409, malformed requests 400 (§2). *Feature:* 422 for a language model that is not offered or is missing for a model player (the response lists the offered models, AC-03); 422 for a language model named for a non-model player (AC-03); 422 for the model strategy without a key ("no model provider key is configured", AC-13); 422 for the model-session limit ("too many games with a language model are running, try again shortly", AC-14). The `api` stage fixes the Problem types and codes | CLAUDE.md + here |
| Strategy and provider failure → session reason (*feature*) | A `StrategyFailure` ends the session as errored with its `ErrorReason` (ADR-0002): the three permanent refusals named (AC-09), "the model provider failed unexpectedly", "the model strategy failed" (AC-10b). None of them ever reads as an engine failure, and engine failures keep their own wording (AC-10). Fallback reasons: "no usable answer", "no answer in time", "the model provider was temporarily unavailable" (AC-04) | ADR-0003, ADR-0004 |
| Authentication / authorisation | None, a local demo, as before. *Feature:* the model strategy exists only when a key is configured (AC-13). Only language models from the offered list are accepted, on every request (AC-03, AC-15). The model-session limit applies to every Start with a model player (AC-14). The key is never accepted from a request (spec §6.1) | here |
| Concurrency | Atomic `compute` per aggregate, as before. *Feature:* the model-session counter (≤ 5, counting created and running sessions with at least one model player) is reserved in **the same atomic step** as the running-session slot in `InMemorySessionRepository.create`: both or neither, so a refused create leaves no session and no slot. It is released in the same `computeIfPresent` that ends the session, or when retention removes a never-started session | auto-play-game §8 + here |
| Time and test seams | `Clock`, `Pacer` and a seedable `Random`, injected as before. *Feature:* `ThinkingBudget` reads the injected `Clock`. `ModelStrategy` gets the `Clock`, an `Executor` for its helper threads, the `Random` (fallback cell) and the `LanguageModel` port. Unit tests use `MutableClock` and a fake `LanguageModel`. Slice tests use a WireMock provider with fixed delays, faults and one stub per status (ADR-0004) | ADR-0003 + here |
| Configuration | `@ConfigurationProperties` records in `config/`, with bounds checked in the compact constructor. *Feature:* `ModelProperties` (`model.*`): `api-key` (`${MODEL_PROVIDER_KEY:}`), `base-url` (default `https://api.together.ai`), `offered` (ordered list) and `default`, `attempts` 1–3 (default 3), `thinking-time` 1–10 s (default 10 s), `attempt-limit` 1–10 s and ≤ `thinking-time` (default 5 s), `session-limit` 1–5 (default 5), `connect-timeout` (default 1 s). An inconsistent set refuses start-up (§2) | §2 + here |
| Prompt content (*feature*) | The board numbered 1–9 row by row, the player's mark, the strict answer schema and, on a retry, why the last answer was unusable. Nothing else: no session id, no game id, no personal data (spec §6.1) | ADR-0005 |
| Server push (SSE) | Unchanged events and replay (auto-play-game ADR-0006). *Feature:* the `move` event carries the move origin. "Thinking" is derived on the page, with no new event (ADR-0006) | ADR-0006 |
| ID strategy | Unchanged: `UUID.randomUUID()` by the owning service. Moves keyed `(gameId, seq)` | CLAUDE.md |
| Internationalisation | N/A: English only. All reasons are fixed English strings owned by the session | — |
| Events (between services) | None, as before. The provider is called synchronously from the session's own thread pool, and the engine never calls the session | CLAUDE.md |

## 9. Architecture decisions

| # | Title | Status | Section |
|---|---|---|---|
| [0001](adr/0001-extend-the-session-service-and-the-game-page-and-leave-the-engine-unchanged.md) | Extend the session service and the game page, and leave the engine unchanged | Accepted | §4 |
| [0002](adr/0002-widen-the-strategy-port-to-return-a-proposed-move-with-its-origin.md) | Widen the Strategy port to return a proposed move with its origin | Accepted | §4 |
| [0003](adr/0003-bound-each-model-move-by-one-deadline-and-cut-the-call-in-flight-at-it.md) | Bound each model move by one deadline and cut the call in flight at it | Accepted | §4 |
| [0004](adr/0004-classify-provider-failures-by-http-status-and-treat-anything-unlisted-as-unexpected.md) | Classify provider failures by HTTP status, and treat anything unlisted as unexpected | Accepted | §4 |
| [0005](adr/0005-ask-for-the-cell-as-a-json-object-and-read-it-strictly.md) | Ask for the cell as a JSON object and read it strictly | Accepted | §4 |
| [0006](adr/0006-carry-the-move-origin-on-every-confirmed-move-and-derive-the-thinking-state-on-the-page.md) | Carry the move origin on every confirmed move and derive the thinking state on the page | Accepted | §4 |
| [0007](adr/0007-hold-the-key-in-a-redacting-value-type-and-keep-every-test-off-the-real-provider.md) | Hold the key in a redacting value type and keep every test off the real provider | Accepted | §8 |

ADR files live under `docs/features/llm-players/adr/` as `NNNN-{decision-title}.md`.
- **Inherited, not re-decided:** the project-wide decisions in [`docs/adr/`](../../adr/) (0001 Java 21 + Spring Boot + Gradle, 0002 two independent services with a light hexagonal layout, 0003 in-memory state) and the auto-play-game ADRs this feature builds on: [0002](../auto-play-game/adr/0002-render-the-game-page-client-side-from-sse-events.md) client-rendered page, [0003](../auto-play-game/adr/0003-replay-the-original-confirmation-for-an-identical-move-retry.md) idempotent sequenced moves, [0004](../auto-play-game/adr/0004-run-each-simulation-on-its-own-virtual-thread.md) one virtual thread per session, [0005](../auto-play-game/adr/0005-retry-engine-calls-within-a-5s-per-move-deadline.md) engine retry budget, [0006](../auto-play-game/adr/0006-replay-confirmed-moves-on-every-sse-subscription.md) replay on every subscription.
- **Decided inline (below the ADR gate):** the HTTP client (`RestClient`, no SDK, §2), the offered models and default, the refusal to start on inconsistent configuration (§2), the package layout (§5), the key's environment variable name (§7), the typical model-game duration target of median ≤ 45 s (§10 R-1, closes spec OQ-1).

## 10. Quality requirements

Each §1 goal expanded into testable scenarios. Every number is quoted verbatim from spec §6. Every "How verify" names a concrete test in the tier the repo convention gives it, and **none of them contacts the real provider**:
- **unit:** plain JUnit 5 + AssertJ, with `MutableClock`;
- **slice:** `@SpringBootTest(RANDOM_PORT)` against a WireMock engine **and** a WireMock provider;
- **page:** Playwright against a scripted `HttpServer`;
- **system:** `system-tests/`, both real jars plus a loopback stub provider.

**QG-1. Bounded, honest containment of the provider**
- **When:** a model player's move is asked and the provider answers usably, unusably, late, with a temporary failure, with a permanent refusal or with something unlisted, or never; or more Starts with a model player arrive than the limit allows; or the service is shut down while a model player is thinking.
- **Then:**
  - Thinking budget: "≤ 3 attempts and ≤ 10 s from the moment the move is asked (right after the previous confirmed move, or after the game starts for move 1, AC-17) until a usable answer or a fallback move, including an answer still in flight".
  - Calls: "≤ 27 provider calls per game (9 moves × 3 attempts), never more".
  - Classification: "100% of the provider's temporary failure classes lead to a retry or a fallback move, 100% of its permanent ones to errored, and every other provider failure to errored as well (AC-10b), as listed in design" (the ADR-0004 table).
  - Model-session limit: "≤ 5 sessions with a model player created or running at once".
  - Game duration: "≤ 100 s worst case (9 moves × 10 s thinking budget + pace and engine time)".
  - Shutdown: "a model wait interrupted by shutdown never produces a fallback move or an engine call … the service stops ≤ 2 s after the shutdown signal, even while a model player is thinking".
  - A permanent refusal names which of the three it was, and no reason ever names the engine for a provider failure (AC-09, AC-10).
- **How verify:**
  - Unit `ThinkingBudgetTest` with `MutableClock`: attempts and deadline, the deadline passing while an answer is awaited, the fallback reason rule of AC-04.
  - Unit `AnswerReaderTest`: one case per AC-06 shape (whitespace trimmed; a full stop, a word, a code fence, a second property, a string or `5.0` value, off the board, occupied → unusable with its reason).
  - Unit `ModelStrategyTest` with a fake `LanguageModel`: retry with the reason (AC-05), temporary failure (AC-08), fallback (AC-07), permanent and unexpected → `StrategyFailure` (AC-09, AC-10b), interrupt → `InterruptedException` with no fallback.
  - Slice tests, **one per row of the ADR-0004 table**: 401, 402, 403, 404, 429, 500, 503, 504, 524, 529, 400, an unknown status, a malformed 200, a connection fault, and a delay beyond the attempt limit.
  - A slice worst-case game, where the stub always answers unusably, asserts exactly 27 stubbed calls and a finished game.
  - A slice limit test: the 6th Start with a model player is refused, concurrent creates never exceed 5, and a random-only Start still succeeds.
  - A slice shutdown test: close the context while the stub holds an answer, then assert no fallback, no engine call, and the context closed within 2 s.
  - A slice engine-refusal test for a model move (AC-11).

**QG-2. The key and the provider's text stay private**
- **When:** sessions with model players run with a key set, including ones that fall back or error because of the provider, and anyone reads the page, a move event, session details, an error reason or the logs.
- **Then:** "0 occurrences of the key, whole or in part, in logs, events, session details or the page; "in part" means any 4 or more consecutive characters of the key" (spec §6 Key confidentiality). No raw answer and no provider text either (AC-16). The provider is only ever asked for an offered language model (AC-15).
- **How verify:**
  - The spec's own measurement: a test "runs a full model game with a generated sentinel key whose characters cannot collide with normal output (UUIDs, log text), and searches every captured output for any 4-character run of it". It runs as a slice test (captured log appender, SSE stream, details JSON, Problem bodies), including one game errored by a 401 and one with a fallback.
  - `ModelPropertiesTest`: `toString()` and every start-up failure message contain `[redacted]` and no part of the key (ADR-0007).
  - AC-15: a slice test with a crafted create request naming an unoffered model asserts a 422 and zero stubbed calls. The stub's request journal after every model test shows only offered model names.

**QG-3. Transparent moves**
- **When:** a demo viewer follows a session with or without a model player, live or after a reload, reconnect or second tab.
- **Then:** "the page shows "thinking" for a model player within 500 ms of Start, or of the previous confirmed move" (spec §6 First sign of life). Every confirmed move shows the same origin, attempts and thinking time live and after a reload, and shows it once (AC-04, AC-12). "Start responsiveness p95, any pairing ≤ 300 ms (no provider call before the session is created)". The pause after a model move is the pace minus the thinking time (AC-17).
- **How verify:**
  - Page component test against the scripted server: the thinking state appears within 500 ms of the scripted Start response and of each scripted `move` event, and the origin column renders "strategy", "model" with attempts and time, and "fallback" with its reason.
  - Slice reconnect test with `Last-Event-ID`: replayed moves carry identical origins. A retried confirmation records one origin.
  - Slice timing assertion on Start, p95 ≤ 300 ms, with the stub provider set to a 10 s delay (proves no provider call before the session exists).
  - Slice AC-17 test: the stub records each request's arrival, which comes right after the previous confirmation, and the next engine submit arrives about the pace minus the stub's delay later, never a full extra pace.

**QG-4. Reviewable without a key**
- **When:** a hiring reviewer runs the single test command from a clean checkout, with or without `MODEL_PROVIDER_KEY` in the environment, or plays non-model games while model sessions are thinking.
- **Then:** "0 calls to the real provider from the test suite, regardless of the environment; the full suite stays ≤ 3 min" (spec §6 Test isolation). Non-model game duration is "unchanged from auto-play-game §6 (≤ 15 s), also while 5 model sessions are thinking". Without a key, the model strategy is shown as unavailable with its reason, and model Starts are refused (AC-13).
- **How verify:**
  - The loopback guard in the shared test support (ADR-0007). CI runs with no key, and one CI step runs the suite with a dummy `MODEL_PROVIDER_KEY` set and expects identical results.
  - CI duration for `./gradlew build`.
  - A slice test holding 5 model sessions at their thinking budget (the stub delays every answer) while random/rule-based games complete in ≤ 15 s.
  - Slice and page tests for the no-key strategies response and the refused model Start (AC-13).

**Supporting scenario (closes spec §8 OQ-1):**

- **R-1. Typical model game duration.** *When* the owner runs model-against-model games with the default language model and a real key. *Then* the median game takes **≤ 45 s** (the spec's default for OQ-1, now adopted), within the ≤ 100 s worst case. *How verify:* manually, in the owner's 10-game run before submission (spec §7), with model-against-model games added to the model-against-random ones the KPI names. Durations are read from each session's start and end times in its details. Not automatable: CI has no key. If the target is missed, the levers are configuration only: the attempt limit (ADR-0003) and the default model (§2).

## 11. Risks and technical debt

<!-- Severity literals: Low / Medium / High for regular risks; "Open question" for rows created by a Save-as-OQ resolution or carried from an earlier spec. -->

Spec §8's four open questions are all closed by this SAD: OQ-1 in §10 R-1, OQ-2 and OQ-3 in §2, OQ-4 in ADR-0003. No decision in the walk was deferred.

| Risk / debt | Severity | Mitigation | Owner |
|---|---|---|---|
| Together removes or reprices an offered language model (its prices are undated), so the shipped default list goes stale | Medium | The list is configuration (§2, §8). A model the key cannot use errors the session with "the chosen language model is not available to this key" (ADR-0004), never a silent random game. The owner's KPI run checks the list before submission. The README explains how to replace it | candidate (take-home author) |
| The default model often needs more than the 5 s attempt limit, so moves fall back and the KPI "≥ 80% model" (spec §7) is missed | Medium | §10 R-1 and the KPI run measure it. The levers are configuration only: the attempt limit (1–10 s, ADR-0003) and the default model (§2) | candidate (take-home author) |
| **Brownfield gotcha:** `SimulationRunner.run` today ends the session as "the game engine is unavailable" on any `RuntimeException`, so a fault in a strategy would read as an engine failure (breaks AC-10) | Medium | One `tasks` item: the model strategy turns its own faults into `StrategyFailure("the model strategy failed")` (ADR-0002), the loop maps `StrategyFailure` before the generic catch, and a slice test injects a strategy fault | candidate (take-home author) |
| ADR-0004 classifies by HTTP status alone, while the spec §1 research note says "a status alone is not enough" in general | Low | Together documents a distinct status for every class this feature needs, and leaves `type` / `code` undocumented (§2). One table, one slice test per row. A change by Together stays inside one adapter method | candidate (take-home author) |
| A request cut at the attempt limit or the deadline may still be processed and billed by the provider | Low | Spend stays capped: ≤ 27 calls per game, ≤ 5 model games at once (spec §6.1). The README advises the operator to set a spend cap with the provider as well | candidate (take-home author) |
| A wrong `model.base-url` also yields 404, which the page reports as "the chosen language model is not available to this key" | Low | The base URL is operator configuration with a correct default. The README names this case | candidate (take-home author) |
| An operator adds a model without structured-output support. It may answer 400, which errors the session as "the model provider failed unexpectedly" | Low | The README, next to `model.offered`, says every offered model must support structured output (ADR-0005) | candidate (take-home author) |
| **Brownfield gotcha:** test fixtures assume today's catalog (`PageTestBase.CATALOG` is `{"strategies":["random","rule-based"]}`), and `SliceTestSupport` stubs only the engine | Low | `tasks` items extend the page fixtures with the model availability and offered list, and add a provider WireMock plus the loopback guard to the shared slice support (ADR-0007) | candidate (take-home author) |
| The key sits in the operator's shell environment and possibly their shell history | Low | Accepted for a local demo (spec §6.1 scope). The README suggests `read -s MODEL_PROVIDER_KEY` and an env file outside the repo | candidate (take-home author) |
| The page now waits on two more SSE fields and a richer strategies response, so a mismatch between `index.html` and the DTOs could pass every backend test | Low | Page component tests against the scripted server cover every new state (§10 QG-3). The `api` stage writes one contract both sides follow | candidate (take-home author) |
| `docs/architecture-map.md` is still in `greenfield-bootstrap` mode and reflects a pre-scaffold commit (`4f87a86`) | Low | Re-run `/sdd:survey` after this feature lands, so later features cite real files | candidate (take-home author) |
| Open question (carried from auto-play-game spec §8 OQ-1): the submission deadline, and so the time available for polish | Open question | Resolve before `tasks`. The working assumption of about one week sets how much optional polish (README depth, page styling of the origin column) the breakdown includes | candidate (take-home author) |

**Accepted debt (acceptable in v1, plan to fix later):**
- The thinking state is derived on the page (ADR-0006). It also covers the remainder of the pace and any engine retries after the model has answered.
- No check of the key or the offered models before a game (spec §3 non-goal). A refused key or an unavailable model shows up on the first model move.
- No metrics backend: the KPI run reads attempts and thinking times from the session details (§7).
- One model provider only (spec §3). The `LanguageModel` port keeps a second one to a new adapter, but nothing is built for it.

## 12. Glossary

Terms from the project glossary ([`CONTEXT.md`](../../../CONTEXT.md), canonical) that this SAD uses, plus feature terms surfaced during design. Rows marked † are not yet in `CONTEXT.md`. Add them with `/sdd:glossary` before they drift.

| Term | Meaning |
|---|---|
| automated player | One of the two sides in a session (X or O) whose moves the system makes. X always moves first. Not the demo viewer |
| confirmed move | A move the engine accepted and applied. Only confirmed moves are recorded and shown. It now carries its move origin. Not a proposed move |
| demo viewer | The person on the game page who chooses strategies and language models, presses Start and watches. Never makes a move |
| fallback move | A random empty cell that the model strategy picks itself when its language model gave no usable answer within the thinking budget. It is chosen before the engine is asked, and always shown as a fallback. Not a substituted move after an engine failure |
| hiring reviewer | The engineer who, in one sitting, reads the code, README and tests, and runs the system once, usually without a key |
| language model | A hosted text-generating model, named in the offered list, that the model strategy asks for each move of its player. Its answer is only ever a proposed move |
| model provider | The outside paid service running the language models (Together AI), reached with the operator's own key. Never sees the session or the engine |
| move origin | What a confirmed move records about where its cell came from: the strategy itself, the language model's answer, or a fallback move, plus, for the model strategy, the attempts and the thinking time (and, for a fallback, its reason) |
| operator | Whoever starts the system and sets its configuration: the key, the offered list, the default, lower limits. Not the demo viewer |
| session | One run of the simulation: its strategies, its language model per model player, its confirmed moves with their origins and its simulation state. Plays exactly one game |
| strategy | A named rule by which an automated player picks its next cell: random, rule-based, or model (ask a chosen language model). Fixed per player at Start |
| thinking budget | The most time (10 s) and attempts (3) the model strategy may spend getting one usable answer before it makes a fallback move. Not the retry budget |
| proposed move † | The cell a strategy picked, with its origin, before the engine has ruled on it (`ProposedMove`, ADR-0002) |
| unusable answer † | A language model answer that does not name exactly one empty cell in the asked form, `{"cell": 1..9}` after trimming. It uses one attempt and is asked again with its reason (ADR-0005) |
| attempt limit † | The most one provider call within a thinking budget may take: 5 s by default, never above the thinking time. A call cut at it is a temporary failure (ADR-0003) |
| temporary / permanent provider failure † | Temporary: no connection, the attempt limit, 429, 500, 503, 504, 524, 529, which use one attempt. Permanent: 401, 402, 403, 404, which end the session as errored with a named reason (ADR-0004) |
| fallback reason † | The one plain reason a fallback move carries: "no usable answer", "no answer in time" or "the model provider was temporarily unavailable" (AC-04) |
| offered list † | The operator's ordered list of language models with one default, the only models the provider is ever asked to use (AC-15, AC-19) |
| model-session limit † | At most 5 sessions with at least one model player created or running at once. The operator may only lower it (AC-14) |
| thinking state † | The page's "X is thinking" (or O) indicator, shown while the session is running and the player to move uses the model strategy. Derived on the page (ADR-0006) |
| model provider key † | The operator's credential, from `MODEL_PROVIDER_KEY` only, held as a redacted `ApiKey` and never shown or logged (ADR-0007) |
