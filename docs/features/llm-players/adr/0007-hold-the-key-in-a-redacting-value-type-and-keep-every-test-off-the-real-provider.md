---
status: Accepted
owner: "candidate (take-home author)"
reviewers: ["Tech Lead", "Security Lead"]
updated_at: "2026-12-23"
feature_size: "M"
ticket: "llm-players"
---

# 0007 — Hold the key in a redacting value type and keep every test off the real provider

- **Status:** Accepted
- **Date:** 2026-12-23
- **Deciders:** candidate (take-home author), during the `design` Socratic walk

## Context

This is the first time the system handles a secret: the operator's paid model provider key. The key must never appear, whole or as any 4 consecutive characters, in logs, events, session details, error reasons or the page (AC-16, spec §6 Key confidentiality). The test suite must never call the real provider and must give the same results whether or not the reviewer's environment holds a key (AC-18, spec §6 Test isolation). Today no secret handling exists anywhere in the code.

## Decision drivers

- Quality goal 2: the key and the provider's text stay private.
- Quality goal 4: reviewable without a key. 0 test calls to the real provider.
- Spec §6.1: the key is read only from the operator's configuration, never from a request.
- Security review is required at `sdd:review`.

## Considered options

1. **Make leaking structurally hard, and isolate tests by construction.**
   - An `ApiKey` value type whose `toString` is redacted, held by `ModelProperties` in place of a `String`, with one narrow accessor used only to set the header. No HTTP wire logging. Actuator limited to `health`.
   - Every test context sets the key and a loopback base URL explicitly. `ServiceProcess` strips `MODEL_PROVIDER_KEY` from child processes. A guard fails any test whose base URL is not loopback.
   - The real provider host is blocked in every test JVM, including the child JVMs that `ServiceProcess` starts: `-Djdk.net.hosts.file` points at a test-only hosts file that maps `api.together.ai` to an unroutable address (JDK 18+, no new dependency), so even a hard-coded URL fails at once.
   - A sentinel-key search over every captured output.
2. **Keep the key as a `String`, and mask it in output.** A Logback filter or converter replaces the key's value in log lines, and tests rely on not setting `MODEL_PROVIDER_KEY`.

## Decision outcome

**Chosen:** option 1. A masking filter only sees what reaches the logger. It cannot catch the key in a record's `toString`, an exception message, a configuration error or a response body, and it needs the key's value at hand in one more place. Relying on the environment being empty fails the moment a reviewer has a key set. Blocking the host as well as guarding the base URL matches the spec's own measurement ("the harness blocks the real provider address"). With option 1, printing the configuration by accident prints `[redacted]`, and the sentinel search verifies the rest.

## Consequences

**Positive**
- The key cannot be printed by accident: `ModelProperties.toString()`, start-up failures and stack traces show `ApiKey[redacted]`.
- The no-key and with-key environments produce identical test results, so CI (no key) proves the reviewer's run.
- The sentinel search is one assertion, which a reviewer can read as the whole confidentiality guarantee.

**Negative**
- One more value type, plus test-support rules (explicit `model.*` properties, the loopback guard) that every new slice or system test has to follow. The shared base classes carry them, so a test that bypasses the base classes could skip them.

**Neutral**
- Moving the key to a secrets manager later changes only how `ModelProperties` is bound.

## Links

- Spec: [[../spec.md]] US-07, US-09, AC-16, AC-18, §6 Key confidentiality, Test isolation, §6.1
- SAD: [[../sad.md]] §7, §8, §10
- Related ADR: [[0004-classify-provider-failures-by-http-status-and-treat-anything-unlisted-as-unexpected]], [[0005-ask-for-the-cell-as-a-json-object-and-read-it-strictly]]
