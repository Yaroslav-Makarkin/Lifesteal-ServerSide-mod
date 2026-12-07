---
name: prompt-engine/classifier
description: Classifies incoming tasks into standard types with defined workflows, evidence requirements, and verification levels. Use when starting any non-trivial task to establish its type and expected process.
---

# Task Classifier

This skill defines the standard classification system for all LifeSteal tasks. Every non-trivial task must be classified before planning begins.

## Classification Types

| Type | Description | Typical Workflow | Evidence Required | Verification Level |
|------|-------------|------------------|-------------------|---------------------|
| **bug-fix** | Corrects incorrect behavior in existing implementation | 1. Reproduce → 2. Root cause → 3. Minimal fix → 4. Regression test | Error output, stack trace, failing test, `git diff` of fix | Compile + automated tests + regression tests |
| **new-feature** | Implements a new requirement from REQUIREMENTS.md | 1. Requirement trace → 2. Design → 3. Implement → 4. Test → 5. Verify | Requirement ID, design notes, implementation files, new tests | Compile + automated tests + `/verify` for affected requirements |
| **investigation** | Analyzes a problem, API, or architecture without modifying gameplay code | 1. Scope → 2. Research (DevKit, docs, sources) → 3. Report findings | Search results, API signatures, docs, evidence citations | No code changes; report with evidence only |
| **refactoring** | Restructures existing code without changing behavior | 1. Identify scope → 2. Plan safe steps → 3. Apply incrementally → 4. Verify no behavior change | Before/after diff, same tests passing | Compile + full test suite + `/verify` (must be PASS before and after) |
| **documentation** | Updates project docs (AGENTS.md, REQUIREMENTS.md, API-NOTES.md, etc.) | 1. Identify stale/missing content → 2. Update → 3. Cross-reference check | Changed doc sections, linked requirements | No build required; review for accuracy and consistency |
| **research** | Explores external information (Fabric API, Minecraft version, patterns) | 1. Define question → 2. Search/verify → 3. Record in API-NOTES.md | Source URLs, version numbers, verified signatures | Record findings in API-NOTES.md with evidence |

## Multi-Label Tasks

A task may carry multiple labels when it genuinely spans categories. The primary label determines the default workflow; secondary labels add requirements.

Examples:
- "Fix HeartMath off-by-one and add regression test" → **bug-fix** (primary) + **new-feature** (test)
- "Investigate Fabric 26.3 PlayerList API and document" → **investigation** (primary) + **documentation**
- "Refactor PlayerDataManager to use Gson and fix save bug" → **refactoring** (primary) + **bug-fix**

## Classification Procedure

1. **Read the user request** and identify the core intent.
2. **Check REQUIREMENTS.md** — does it map to a specific requirement ID?
3. **Inspect git status** — are there uncommitted changes suggesting an ongoing fix?
4. **Select the primary type** from the table above.
5. **Add secondary labels** if the task spans categories.
6. **Record the classification** in the TaskSpec (see output format).

## Output: TaskSpec

The classifier produces a `TaskSpec` object used by the planner:

```json
{
  "taskId": "uuid-v4",
  "title": "Short human-readable title",
  "primaryType": "bug-fix|new-feature|investigation|refactoring|documentation|research",
  "secondaryTypes": ["bug-fix", "documentation"],
  "requirementIds": ["R5", "R6"],
  "scope": {
    "allowedFiles": ["src/main/java/com/jarda/lifesteal/combat/HeartMath.java"],
    "forbiddenFiles": ["src/main/java/com/jarda/lifesteal/LifeSteal.java"]
  },
  "expectedWorkflow": "bug-fix",
  "evidenceRequired": ["error output", "stack trace", "failing test"],
  "verificationLevel": "compile + automated tests + regression tests",
  "risk": "LOW|MEDIUM|HIGH",
  "approvalRequired": false
}
```

## Risk Assessment

| Risk | Criteria | Approval Required |
|------|----------|-------------------|
| **LOW** | Pure logic, tests only, documentation, single-file refactor | No |
| **MEDIUM** | Multi-file change, new test, configuration change, API usage | No (but verify) |
| **HIGH** | Gameplay behavior change, persistence modification, new dependency, destructive git op | **Yes** — see Autonomy Policy |

## Usage

Invoke this skill at the start of any task. The primary agent uses the TaskSpec to drive the planner and executor.

**Example:**
```
User: "Fix the off-by-one in HeartMath when calculating hearts from health"
Agent: *loads prompt-engine/classifier* → produces TaskSpec with primaryType=bug-fix, requirementIds=["R4"], risk=LOW
```