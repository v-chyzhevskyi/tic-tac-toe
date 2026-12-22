# T29 — Bring the contract, tracker, screens, README and test plan in line with the code

> Follow-up from `_review/review-2026-12-22.md` (review F-09..F-14).

- **Layer:** docs
- **Depends on:** T22, T26
- **Acceptance criteria:** AC-14, AC-19 — see `spec.md` §5 and the review record for the finding text.

## Definition of done

openapi.yaml, ADR-0003 and data-model.md list the player-parity check under an applied seq; Problem.code includes session.internal_error with a 500 on session paths; tracker.md records the out-of-hint edits; screens.md says 'Start Simulation'; README gives the one-time Linux browser step; test-plan.md records the dropped tiers and why.

## Files

- `docs/features/auto-play-game/contracts/openapi.yaml`
- `docs/features/auto-play-game/adr/0003-replay-the-original-confirmation-for-an-identical-move-retry.md`
- `docs/features/auto-play-game/data-model.md`
- `docs/features/auto-play-game/tasks/tracker.md`
- `docs/features/auto-play-game/screens.md`
- `README.md`
- `docs/features/auto-play-game/test-plan.md`
