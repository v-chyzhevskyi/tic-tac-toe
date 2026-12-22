---
status: Accepted
owner: "candidate (take-home author)"
reviewers: ["Tech Lead"]
updated_at: "2026-12-22"
feature_size: "M"
ticket: "auto-play-game"
---

# 0007 — Sweep each service on offset retention timers

- **Status:** Accepted
- **Date:** 2026-12-22
- **Deciders:** candidate (take-home author), during the `design` Socratic walk

## Context

Both services keep everything in memory (project ADR-0003), so finished state has to be removed or memory grows without bound. The spec requires finished and errored sessions, and their engine games, to stay viewable for ≥ 15 min after finishing and to be removed ≤ 30 min after finishing. An engine game must live at least as long as its session, and a created session that is never started is removed after 15 min. The engine never calls the session. The engine can also hold games no session points to: orphans from a create call that timed out (ADR-0005), or games created directly in the local run.

## Decision drivers

- Spec §6 Retention of finished sessions: the window, the "engine ≥ session" rule, and verification "with a controlled clock in both services".
- The engine never calls the session (repo convention), and the services share no code (project ADR-0002).
- §6.1 abuse cases: memory must stay bounded even when games bypass the session.

## Considered options

1. **Independent sweeps on offset timers.** Each service removes its own expired entries on a schedule, and the engine's timer is set longer than the session's.
2. **Session-driven deletion.** When the session expires a session, it asks the engine to delete that session's game. The engine keeps a fallback sweep for orphans.

## Decision outcome

**Chosen:** option 1, with these values (all in `@ConfigurationProperties`, swept every 60 s, ages read from the injected `Clock`):

| Service | Entry | Removed when |
|---|---|---|
| session | finished or errored session | 20 min after it finished or errored |
| session | created session never started | 15 min after creation |
| engine | game | 25 min after its last activity (creation or last applied move) |

Session removal therefore happens between 20 and 21 min after the end, and engine removal between 25 and 26 min after the last activity, both inside the spec's 15–30 min window. A session ends at most about 9 s after its game's last activity (a pace of ≤ 2 s plus the ≤ 6.5 s retry window), so the engine game outlives its session by about 5 min. The same engine sweep removes orphan and directly created games. Option 2 still needs that sweep for orphans, and on top of it adds an engine endpoint and a network call that can fail itself, all to save memory that would be reclaimed 5 minutes later anyway.

## Consequences

**Positive**
- No new endpoint and no new call between the services. Each service's retention is tested alone with a controlled clock.
- One mechanism bounds the engine's memory for every kind of game, including those that bypass the session.

**Negative**
- The "engine TTL ≥ session TTL + margin" invariant spans two configuration files, and no compiler checks it. It is documented here and in both properties classes (§11).

**Neutral**
- A retention-expired session is indistinguishable from one that never existed (AC-16). The engine answers "unknown game" for a removed game, as it does for any unknown id.

## Links

- Spec: [[../spec.md]] §6 Retention of finished sessions, §6.1, AC-16
- SAD: [[../sad.md]] §8, §10, §11
- Related ADR: [[0005-retry-engine-calls-within-a-5s-per-move-deadline]]
