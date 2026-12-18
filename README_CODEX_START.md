# Split Pay Codex Starter Files

## What this pack contains

Copy the contents of this folder into the root of your Split Pay repository.

The pack includes persistent Codex instructions, architecture rules, product scope, API contracts, calculation rules, design system guidance, task breakdown, prompt templates and design system guidance (the Figma SPLIT PAY file is the design source of truth).

## Files

```text
AGENTS.md
TASKS.md
ARCHITECTURE.md
MVP_SCOPE.md
CALCULATIONS.md
API_CONTRACT.md
DESIGN_SYSTEM.md
android/AGENTS.md
backend/AGENTS.md
prompts/CODEX_PROMPTS.md
docs/SETRY_ENVIRONMENT_PROVISIONING.md
```

## How to paste into the project

From your repo root, copy all files and folders into the root directory.

Expected result:

```text
<repo-root>/AGENTS.md
<repo-root>/TASKS.md
<repo-root>/ARCHITECTURE.md
<repo-root>/MVP_SCOPE.md
<repo-root>/CALCULATIONS.md
<repo-root>/API_CONTRACT.md
<repo-root>/DESIGN_SYSTEM.md
<repo-root>/android/AGENTS.md
<repo-root>/backend/AGENTS.md
<repo-root>/prompts/CODEX_PROMPTS.md
```

If your repo does not yet have `android/` or `backend/` folders, keep these instruction folders anyway. Codex can use them as target directory guidance.

## First Codex prompt

Use the Start prompt from:

```text
prompts/CODEX_PROMPTS.md
```

Or paste this:

```md
Read these files first:

- AGENTS.md
- TASKS.md
- ARCHITECTURE.md
- MVP_SCOPE.md
- CALCULATIONS.md
- API_CONTRACT.md
- DESIGN_SYSTEM.md
- docs/REDESIGN_V2_PLAN.md (the active delivery)

Confirm you understand:

1. The architecture boundaries.
2. The MVP scope and out-of-scope features.
3. The money calculation rules.
4. The design source of truth: the Figma SPLIT PAY file, summarized in DESIGN_SYSTEM.md.
5. The current task order.

Do not modify files yet.
```

Then ask Codex to start with `T001` or `T002`, depending on whether your Android project already exists.

## Important Codex workflow

Do not give Codex the whole MVP as one task.

Use `TASKS.md` and execute one task at a time.

Good:

```md
Read AGENTS.md and TASKS.md.
Start T010 only.
Do not proceed to T011.
```

Bad:

```md
Build the whole Setry MVP.
```

## Design usage

The Figma file **SPLIT PAY** is the design source of truth. Token snapshots live in
`docs/design/figma/`. For screen tasks, reference the matching Figma `ui v2` screen.
Figma reference code is not production code; implement native Compose using the design system.

## Recommended first build sequence

1. T000 - Add instruction/design files.
2. T001 - Create or verify Android project baseline.
3. T002 - Create Gradle module skeleton.
4. T003 - Wire baseline dependency graph.
5. T005 - Implement design tokens and app theme.
6. T010 to T018 - Domain and calculation engine.
7. T050 to T065 - Backend save/fetch/guest page, passcode access, and person-level breakdown.
8. T067 to T068 - Android save/share passcode flow.
9. T070 onward - Manual app flow.
10. T110 onward - Scanner integration.
11. T120 onward - Demo hardening.

Manual full flow should work before receipt scanner integration.

Environment setup and the pre-release Split Pay rename contract are documented in
`docs/SETRY_ENVIRONMENT_PROVISIONING.md`.
