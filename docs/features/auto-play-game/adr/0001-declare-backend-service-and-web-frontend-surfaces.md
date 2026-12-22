---
status: Accepted
owner: "candidate (take-home author)"
reviewers: ["Tech Lead"]
updated_at: "2026-12-22"
feature_size: "M"
ticket: "auto-play-game"
---

# 0001 — Declare backend-service and web-frontend as the feature's surfaces

- **Status:** Accepted
- **Date:** 2026-12-22
- **Deciders:** candidate (take-home author), during the `design` Socratic walk

## Context

The feature runs as two Spring Boot services and one game page. Downstream stages (`api`, `sequences`, `tasks`, `plan-tests`, `screens`, `review`) read `target_surfaces` from `sad.md` to decide which artifacts to produce, so the surfaces have to be declared once, here. The spec requires a page with a Start control, a live 3×3 board, status, a move log and error messages. `ux-flows.md` already has a three-screen inventory (SCR-01..03).

## Decision drivers

- Spec §1 and AC-01/05/06/16/17 describe what the demo viewer sees and does on a page. The page is part of the deliverable, not an external consumer.
- §1 quality goal 3 (live, recoverable watching) can only be verified end to end through the page's live stream.
- Spec §3 non-goal: no separate front-end application with its own build toolchain.

## Considered options

1. **`[backend-service, web-frontend]`.** Two backend-service containers (`engine-service`, `session-service`) plus the game page as a web-frontend container served by `session-service`.
2. **`[backend-service]` only.** The page is treated as a thin static consumer of the session API, with no `ui` task layer and no UI test tier.

## Decision outcome

**Chosen:** option 1. The page carries four of the nine user stories (US-01..04), and the reviewer sees it first. Declaring it as a surface gives it its own `ui` tasks, the `screens` stage, and an end-to-end path through the UI. Treating it as an afterthought is the failure the spec warns about ("a stuck board ... is exactly what a reviewer notices first").

## Consequences

**Positive**
- Every UI-facing AC traces to a `ui` task and a UI-level test. Nothing on the page goes unverified.
- §5 draws one container per surface: engine, session, game page.

**Negative**
- More tasks and test rows than the backend-only option (see `size-matrix.md`, "surface count is a second scaling axis").

**Neutral**
- The web-frontend surface is still one static file with no toolchain (ADR-0002). This declaration does not create a separate front-end application.

## Links

- Spec: [[../spec.md]] §1, US-01..US-04
- UX flows: [[../ux-flows.md]] SCR-01..SCR-03
- SAD: [[../sad.md]] §4, §5
- Related ADR: [[0002-render-the-game-page-client-side-from-sse-events]]
