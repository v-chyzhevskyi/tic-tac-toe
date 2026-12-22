# T30 — Bring the SAD, ADR-0005, data model, contract, tracker and README in line with the code

> Follow-up from `_review/review-2026-12-22-2.md` (re-review R-01..R-04).

- **Layer:** docs
- **Depends on:** T26, T29
- **Acceptance criteria:** AC-07, AC-07b, AC-07c, AC-14, AC-19 — see `spec.md` §5 and the review record for the finding text.

## Definition of done

`sad.md` (§4 item 3, Flow 6, the AC-14 coverage row) and `data-model.md` list the other-player check under an applied `seq` first (R-01). ADR-0005, `sad.md` (§4 item 5, the outcome list, Critical flow 2, the §8 row), `openapi.yaml` `SessionError.kind` and `data-model.md` `ErrorReason.kind` say that any other engine 4xx ends the session at once as `ENGINE_UNAVAILABLE` (R-02). `tracker.md` records the out-of-hint edits of T26–T29 (R-03). The README names the Linux step's sudo/apt requirement (R-04).

## Files

- `docs/features/auto-play-game/sad.md`
- `docs/features/auto-play-game/adr/0005-retry-engine-calls-within-a-5s-per-move-deadline.md`
- `docs/features/auto-play-game/data-model.md`
- `docs/features/auto-play-game/contracts/openapi.yaml`
- `docs/features/auto-play-game/tasks/tracker.md`
- `README.md`
