---
id: T20
title: "Document the model strategy for operators and reviewers: README, architecture-map §Frontend OriginTag, glossary flags"
layer: "docs"
deps: ["T12", "T18"]
blocks: []
acs: ["AC-13", "AC-18"]
files_hint: ["README.md", "docs/architecture-map.md"]
owner: "candidate (take-home author)"
estimate: "S"
context_budget: "M"   # measured: 44 inlined lines
status: "todo"
---

<!-- Self-contained task: every quoted chunk carries a provenance signature (`<file> §<section>, <id>, verbatim|abridged`). The source always wins over this snapshot. To the executing agent: work from what is inlined; if a slice is insufficient, ambiguous or contradicts the code, open the named file and follow it. Do not invent the missing part. -->

# T20 — Docs: README and architecture map

## Place in the sequence

- **Blocked by:** T12 — wiring (the real setting names), T18 — `OriginTag` exists · **Blocks:** — · **Wave:** 6.
- **Lane:** own lane.

## Why (user story)

> **As a** hiring reviewer
> **I want** the system to start and play every non-model pairing exactly as before (their moves now also record the origin "strategy", AC-04) when no model provider key is set, with the model strategy visibly unavailable and the reason shown
> **So that** I can judge the submission without signing up for a paid service
>
> — `spec.md §4, US-05, verbatim` · full text: [spec.md](../spec.md)

What an operator and a reviewer need to read before running it, and the honest list of caveats.

## Inlined context

> README items named across the SAD:
> - the neutral `MODEL_PROVIDER_KEY` name — a `TOGETHER_API_KEY` already in the shell is never picked up on its own (§7);
> - set a spend cap with the provider as well (§11, spec §6.1);
> - how to replace the offered list (§11 row 1); every offered model must support structured output, next to `model.offered` (§11, ADR-0005);
> - a wrong `model.base-url` also yields 404, read as "the chosen language model is not available to this key" (§11);
> - suggest `read -s MODEL_PROVIDER_KEY` and an env file outside the repo (§11);
> - the limits the operator may only lower: attempts 1–3, thinking time 1–10 s, attempt limit 1–10 s ≤ thinking time, model-session limit 1–5 (§8 Configuration).
>
> — `sad.md §7, §8, §11, abridged` · full text: [sad.md](../sad.md)

> `OriginTag` … pending (no `docs/design-system.md`; record it in architecture-map §Frontend, as for `StrategyPicker` and `Notice`).
>
> — `screens.md §New components, abridged` · full text: [screens.md](../screens.md)

> Rows marked † are not yet in `CONTEXT.md`. Add them with `/sdd:glossary` before they drift.
>
> — `sad.md §12, Glossary, verbatim` · full text: [sad.md](../sad.md)

> **Hard rule:** never make a script, CI step or doc depend on `just`.
>
> — `CLAUDE.md, Commands, abridged`

**Fallback:** insufficient or contradicted by the code → read [sad.md](../sad.md) §7/§8/§11 and the final `ModelProperties`. Do not guess.

## Data delta

No DB changes.

## API contract

Internal — no API surface.

## Acceptance criteria

### AC-13 — authorization: the model strategy needs the operator's key (docs part)

> **Given** the operator has not set a model provider key
> **When** a demo viewer opens the game page, or anyone requests a session with the model strategy
> **Then** the page shows the model strategy as unavailable, with the reason "no model provider key is configured", and offers no language model list. A request for a session with the model strategy is refused with the same reason, and no session is created. Random and rule-based sessions start and play as before
>
> — `spec.md §5, AC-13, verbatim` · full text: [spec.md](../spec.md)

### AC-18 — happy path: the tests never call the provider (docs part: the one test command)

> **Given** a clean checkout, with or without a model provider key set in the hiring reviewer's environment
> **When** the hiring reviewer runs the single documented test command
> **Then** every test passes … No test contacts the real model provider, and the results are the same whether or not a key is set
>
> — `spec.md §5, AC-18, abridged` · full text: [spec.md](../spec.md)

## Checklist

- [ ] README: "Model players (optional, paid)" section with every inlined item; the no-key experience; `./gradlew test` as the single test command — `README.md`
- [ ] architecture-map §Frontend: `OriginTag` and the `--warn-*` token — `docs/architecture-map.md`
- [ ] list the † glossary terms in the PR description as a follow-up for `/sdd:glossary` (do not edit `CONTEXT.md` here)

## Edge cases

| Case | Behaviour |
|---|---|
| README example values | placeholders only — never a real-looking key |
| doc commands | plain `./gradlew` / `./run.sh`, never `just` |

## Definition of Done

- [ ] README section covers each inlined item; a reader with no key can start the system and see why `model` is unavailable
- [ ] no key-like string anywhere in the docs
- [ ] `./gradlew spotlessCheck compileTestJava test` green
