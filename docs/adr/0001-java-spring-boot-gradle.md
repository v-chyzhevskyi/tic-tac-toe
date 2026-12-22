---
status: Accepted
date: "2026-12-22"
deciders: candidate (take-home author)
scope: foundational
---

# ADR-0001 — Java 21 + Spring Boot (MVC, virtual threads) + Gradle wrapper

## Context

This is a hiring take-home for a Backend Engineer role. It needs two HTTP microservices: one makes synchronous service-to-service calls with timeouts and retries, and the other pushes moves to a browser. The reviewer runs it once, so every setup step costs us (idea-brief §3). The author's machine has a JDK but no Docker or Go.

## Decision

Both services use **Java 21** on **Spring Boot** (latest stable at scaffold time). They run **Spring MVC on virtual threads**, with `SseEmitter` for server push and `RestClient` for engine calls. The build is **Gradle (Kotlin DSL) with the wrapper committed**, and a toolchain is pinned to 21.

## Alternatives considered

- **Go:** lean and fast to start, with SSE in the standard library. Rejected because it isn't installed here, and the reviewer would need Go or Docker.
- **Kotlin + Spring Boot:** more concise. Rejected to avoid surprising reviewers who expect Java.
- **Spring WebFlux:** reactive SSE out of the box. Rejected because virtual threads give the same scalability for this load with plain blocking code. That code is easier to read and to test.

## Consequences

- + `./gradlew` and a JDK are the only prerequisites. The ecosystem is mainstream and Actuator gives health checks for free.
- − Startup is slower (~2–3 s per service) and there is more framework surface than in Go.
- Changing the stack later is a rewrite.
