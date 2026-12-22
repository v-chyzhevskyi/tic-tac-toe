---
status: Accepted
date: "2026-12-22"
deciders: candidate (take-home author)
scope: foundational
---

# ADR-0002 — Two independent Gradle subprojects, no shared code, light hexagonal inside

## Context

The assignment requires a Game Engine Service and a Game Session Service. Shared DTO libraries between microservices are a common shortcut, but they couple the services' releases (a "distributed monolith"). Reviewers judge the structure.

## Decision

- One repo, a Gradle multi-project: `engine-service/`, `session-service/`, and `system-tests/` (test-only).
- **No shared module.** Each service owns its API DTOs. The session-side client has its own copies of the engine request and response records.
- Inside each service, a light hexagonal layout: `domain` (pure Java, no Spring) → `app` (use cases + ports) → `adapters/in|out` → `config`. The dependency direction is always inward.
- Base package `com.tictactoe.<service>`.

## Alternatives considered

- **Shared `contracts/` module:** the compiler would catch contract drift. Rejected because it couples the binaries and goes against the "independent services" message.
- **Flat package-by-layer (controller/service/repository):** familiar. Rejected because it lets Spring leak into the game rules, and the rules are the part most worth unit-testing in isolation.

## Consequences

- + The services can be deployed independently, and the domain is testable without a Spring context.
- − Contract drift is caught only by tests. **The `system-tests` full-game test and the session's WireMock tests are mandatory in CI.**
