
# AI Collaboration Protocol

This document defines how AI coding agents collaborate on the LifeSteal project.

It applies across OpenCode, Codex, GitHub Copilot, NVIDIA Nemotron, and any other authorized coding environment.

The purpose is to make collaboration predictable, prevent conflicting changes, and ensure that every implementation is independently verifiable.

---

## 1. Shared Source of Truth

All agents work from the same repository and must follow the same project rules.

The authoritative documents are:

1. `AGENTS.md` — shared development and safety rules.
2. `REQUIREMENTS.md` — expected gameplay behavior.
3. `RALPH-VERIFY.md` — verification procedure.
4. `API-NOTES.md` — verified Minecraft and Fabric API findings.
5. `BLOCKED.md` — unresolved technical blockers.

Runtime-specific instructions may add workflow details but must not redefine gameplay requirements.

No model's memory, previous response, or generated plan overrides the current repository.

## 2. Model and Environment Responsibilities

The project's intended OpenCode configuration uses:

- **GitHub Copilot Auto** as the primary model.
- **NVIDIA Nemotron 3 Ultra 550B A55B** as the configured fallback.
- **Codex** as a separate environment for independent implementation, analysis, or review when explicitly selected by the user.

These are intended workflow roles, not guarantees that a provider, model, or fallback is currently available.

Agents must inspect the active environment rather than assuming that a particular model or tool is available.

### Primary agent

The primary agent is responsible for:

- Understanding the user's request.
- Inspecting the relevant requirements.
- Defining a limited implementation scope.
- Coordinating any authorized subtasks.
- Integrating results.
- Running or arranging final verification.
- Reporting the final result.

### Fallback model

A fallback model may continue the current task when the primary model cannot complete it.

It must:

- Read the same project instructions.
- Inspect the current repository state.
- Continue from actual files rather than relying on the previous model's summary.
- Preserve existing changes.
- Verify its own modifications.

A fallback model must not assume that the interrupted model completed its last operation.

### Independent reviewer

An independently selected reviewer should challenge assumptions and inspect evidence.

The reviewer should focus on:

- Requirement coverage.
- Incorrect or incompatible API usage.
- Missing event or callback registration.
- Data persistence and migration risks.
- Multiplayer security.
- Inventory duplication or item-loss risks.
- Missing tests.
- Unintended changes outside the requested scope.

The reviewer must distinguish confirmed defects from possible concerns.

## 3. Task Ownership

Every non-trivial task should have one clearly identified implementation owner.

Other agents may review or investigate, but must not independently modify the same files at the same time unless explicitly coordinated.

Before assigning work, define:

- Task objective.
- Implementation owner.
- Allowed files or directories.
- Relevant requirements.
- Expected behavior.
- Verification criteria.
- Dependencies and known risks.

If file ownership is unclear, stop and resolve ownership before editing.

## 4. Handoff Protocol

A handoff must contain enough information for another agent to continue without relying on hidden conversation context.

Use this structure:

### Task
What needs to be completed.

### Context
Relevant implementation details and existing behavior.

### Requirements
Exact requirements and expected results.

### Scope
Files that may be modified.

### Constraints
Compatibility, architecture, security, and other restrictions.

### Verification
Commands and checks required.

### Current state
What has already been implemented, tested, or discovered.

### Remaining work
Unfinished tasks, uncertainties, and blockers.

The receiving agent must inspect the actual repository before continuing.

## 5. Parallel Work

Parallel work is permitted only when tasks are sufficiently independent.

Good examples:

- One agent investigates a Fabric API compatibility issue while another reviews existing tests.
- One agent implements an isolated feature while another reviews documentation.
- One agent performs a read-only security review while another implements a separate component.

Bad examples:

- Two agents rewriting the same class.
- Multiple agents changing the same configuration file.
- One agent refactoring code while another assumes its previous structure is unchanged.
- Parallel changes to shared persistence or event-registration logic without coordination.

When tasks share files or architectural dependencies, use sequential work.

## 6. Review Is Not Implementation

A reviewer should not silently rewrite the implementation.

A review must report:

- Finding.
- Severity.
- Affected file and relevant location.
- Why the behavior is incorrect or risky.
- Supporting evidence.
- Suggested correction.

The implementation owner decides how to address findings, subject to the user's requirements.

An agent assigned read-only review must not modify project files.

## 7. Disagreement Resolution

When agents disagree:

1. Identify the exact disputed claim.
2. Check the applicable requirement.
3. Inspect the current source code.
4. Verify the relevant Minecraft or Fabric API version.
5. Run a focused test or reproduce the behavior when possible.
6. Compare evidence rather than model confidence.

If the disagreement cannot be resolved, document both interpretations and ask the user for a decision when gameplay behavior or scope is affected.

Do not merge incompatible assumptions into one implementation.

## 8. Model Fallback and Context Recovery

A model switch does not transfer perfect working memory.

After a fallback or environment switch:

1. Inspect Git status.
2. Review the current diff.
3. Read the relevant project documentation.
4. Inspect files changed by the previous agent.
5. Identify incomplete operations.
6. Continue only after understanding the actual state.

Never repeat a potentially destructive operation merely because its completion is uncertain.

## 9. Verification Ownership

The implementation owner is responsible for providing verification evidence.

An independent reviewer may repeat important checks.

Verification reports must identify:

- Exact command executed.
- Actual result.
- Relevant output or failure.
- Whether the result covers compilation, automated tests, runtime behavior, or manual gameplay.

A successful build does not prove that a gameplay feature is correct.

## 10. User Authority

The user remains the final authority over:

- Gameplay behavior.
- Feature scope.
- Architecture changes.
- Dependency changes.
- File deletion.
- Git operations.
- Model selection.
- Tool installation.
- Final acceptance.

Agents must not make irreversible project decisions on the user's behalf.

## 11. Collaboration Completion

A collaboration task is complete only when:

- The requested behavior is implemented or the investigation is complete.
- Relevant requirements are addressed.
- Changes are reviewed.
- Required verification is performed.
- Remaining limitations are disclosed.
- The final report reflects the actual repository state.
