---
status: Accepted
owner: "candidate (take-home author)"
reviewers: ["Tech Lead"]
updated_at: "2026-12-22"
feature_size: "M"
ticket: "auto-play-game"
---

# 0002 — Render the game page client-side from SSE events

- **Status:** Accepted
- **Date:** 2026-12-22
- **Deciders:** candidate (take-home author), during the `design` Socratic walk

## Context

ADR-0001 declares a web-frontend surface. The page must start a session, follow it live, survive reloads and reconnects (AC-06), and keep its session in the link. The spec rules out a separate front-end application with its own build toolchain, so this decision is about where the board is rendered: in the browser from data events, or on the server as HTML.

## Decision drivers

- Spec §3 non-goal: no front-end build toolchain. The repo convention is one `static/index.html` with inline CSS/JS (`architecture-map.md` §Frontend).
- §1 quality goal 3: live delay p95 ≤ 500 ms must be measurable in the system test, which reads the stream without a browser.
- §1 quality goal 4: no extra infrastructure for the reviewer.

## Considered options

1. **Static page with vanilla JS.** `session-service/src/main/resources/static/index.html` uses `fetch` to create and start a session and the browser's `EventSource` to receive JSON events (`move`, `finished`, `errored`), and renders the board, move log, game status and simulation state itself.
2. **Server-rendered page.** A server-side template engine (Thymeleaf) renders the page, and the SSE stream carries ready-made HTML fragments that a few lines of JS insert into the page. Choosing it would mean overriding the repo's UI convention ("one static `index.html` with inline CSS/JS", set by `survey` for this very feature, with no ADR behind it). That override is counted as a cost of this option.

## Decision outcome

**Chosen:** option 1. It needs no new dependency and matches the repo convention. It also keeps the event stream machine-readable, so the same events drive the page, the system test and the live-delay measurement. Option 2 would override that convention, add a template engine and turn the stream into presentation markup, which makes the session-service contract harder to test and to reuse.

## Consequences

**Positive**
- One file, no toolchain, no library. The reviewer opens it and reads it.
- The stream is a plain JSON event contract that `api` can document and tests can assert.

**Negative**
- The rendering logic lives in JS, outside JUnit's reach. UI-level verification needs an end-to-end-through-UI tier (`plan-tests` chooses the tool).

**Neutral**
- The followed session is carried in the page link as a query parameter (`?session=<id>`), so a reload and a second tab follow the same session (AC-06). Switching to a fragment (`#`) later is a one-line change.

## Links

- Spec: [[../spec.md]] §3, AC-05, AC-06, AC-17
- UX flows: [[../ux-flows.md]] Platform decisions
- SAD: [[../sad.md]] §4, §5
- Related ADR: [[0001-declare-backend-service-and-web-frontend-surfaces]], [[0006-replay-confirmed-moves-on-every-sse-subscription]]
