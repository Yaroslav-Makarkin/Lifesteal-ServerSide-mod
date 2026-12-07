---
name: prompt-engine/planner
description: Creates a minimal, testable PhasePlan from a TaskSpec and ContextBundle. Defines ordered implementation steps, acceptance criteria, and verification plan. Use after task classification to plan the work.
---

# Task Planner

This skill defines the planning format for LifeSteal tasks. Every non-trivial task must have a PhasePlan before implementation begins.

## Input

- **TaskSpec** — from `prompt-engine/classifier`
- **ContextBundle** — from DevKit tools (`project_map`, `fabric_inspect`, `workspace_health`, `git_review`, `search_text`, `read_file`)

## Output: PhasePlan

```json
{
  "taskId": "uuid-v4",
  "objective": "One-sentence goal from TaskSpec.title",
  "nonGoals": ["Explicitly excluded work to prevent scope creep"],
  "phases": [
    {
      "id": "phase-1",
      "name": "Descriptive name (e.g., 'Reproduce and root cause')",
      "scope": ["File or component patterns this phase touches"],
      "requirements": ["R5", "R6"],
      "steps": [
        "Step 1: Specific, testable action",
        "Step 2: Specific, testable action"
      ],
      "acceptance": "Observable condition that proves this phase is done",
      "verification": "Commands to run and expected results",
      "evidence": ["Expected file:line references or command outputs"],
      "dependencies": ["phase-0"]  // or empty for first phase
    }
  ],
  "acceptanceCriteria": [
    "Global acceptance condition 1",
    "Global acceptance condition 2"
  ],
  "verificationPlan": {
    "compile": ".\gradlew.bat compileJava",
    "tests": ".\gradlew.bat test",
    "verify": "/verify [requirement IDs]",
    "manual": ["Manual in-game steps that cannot be automated"]
  },
  "risks": ["Risk 1: description and mitigation", "Risk 2: ..."],
  "approvalGates": ["Gate requiring user approval per Autonomy Policy"]
}
```

## Planning Principles

1. **YAGNI** — Plan only what the TaskSpec requires. No speculative features.
2. **Minimal phases** — Most tasks need 1–3 phases. More phases = more coordination overhead.
3. **Testable steps** — Each step must have a clear "done" signal (file created, test passes, command succeeds).
4. **Explicit non-goals** — Document what is deliberately excluded.
5. **Traceability** — Every phase references requirement IDs from REQUIREMENTS.md.
6. **Verification-first** — Acceptance criteria must be verifiable, not aspirational.

## Phase Templates by Task Type

### Bug Fix (2–3 phases)
```
Phase 1: Reproduce & Root Cause
  - Run failing test / reproduce error
  - Trace to exact line (systematic-debugging)
  - Evidence: error output, file:line

Phase 2: Minimal Fix
  - One-line change at root cause
  - Add regression test (test-driven-development)
  - Evidence: fix diff, new test

Phase 3: Verify (auto via test-gate + /verify)
  - Compile + tests pass
  - /verify shows PASS for affected requirements
```

### New Feature (3–4 phases)
```
Phase 1: Design & Trace
  - Map requirement to entrypoints, registrations, state
  - Record in API-NOTES.md any new API findings
  - Evidence: design notes, requirement trace

Phase 2: Implementation
  - Implement per design, one file at a time
  - compile-gate runs after each .java edit
  - Evidence: implementation files

Phase 3: Tests
  - Add unit/integration tests
  - test-gate runs on idle
  - Evidence: test files, test output

Phase 4: Verify
  - /verify for all affected requirements
  - Evidence: VERDICT: PASS
```

### Investigation (1–2 phases)
```
Phase 1: Research
  - DevKit searches, source inspection, docs
  - Record verified findings in API-NOTES.md
  - Evidence: citations, file:line, API signatures

Phase 2: Report
  - Structured findings with evidence
  - No code changes
  - Evidence: report content
```

### Refactoring (2–3 phases)
```
Phase 1: Plan & Baseline
  - Run full test suite, record PASS
  - Identify exact scope and forbidden changes
  - Evidence: baseline test results

Phase 2: Incremental Changes
  - One safe refactor step at a time
  - Compile + tests after each
  - Evidence: incremental diffs

Phase 3: Verify No Regression
  - Full test suite + /verify = PASS
  - Evidence: final test results, VERDICT: PASS
```

## ContextBundle (from DevKit)

The planner should gather this context before writing the plan:

```json
{
  "projectMap": { "sourceRoots": [], "testRoots": [], "buildFiles": [] },
  "fabricInspect": { "mcVersion": "26.3", "loaderVersion": "0.19.5", "apiVersion": "0.163.0+26.3" },
  "workspaceHealth": { "gradleWrapper": true, "fabricModJson": true, "entrypoints": [] },
  "gitStatus": { "branch": "main", "ahead": 29, "modifiedFiles": [], "untrackedFiles": [] },
  "relevantFiles": { "path": "content or summary" },
  "apiNotes": { "verifiedFindings": [] },
  "blockers": { "open": [] }
}
```

## Usage

After `prompt-engine/classifier` produces a TaskSpec, the primary agent:
1. Runs DevKit tools to build ContextBundle
2. Loads `prompt-engine/planner`
3. Produces PhasePlan
4. Presents to user for approval if risk=HIGH or approvalGates non-empty
5. Begins execution phase by phase

**Example:**
```
TaskSpec: { primaryType: "bug-fix", requirementIds: ["R4"], ... }
→ ContextBundle via DevKit
→ PhasePlan with 3 phases: Reproduce → Fix → Verify
```