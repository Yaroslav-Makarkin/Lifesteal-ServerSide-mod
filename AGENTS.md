
# AGENTS.md — LifeSteal Project Rules

These instructions apply to every AI agent working in this repository, regardless of model, provider, IDE, or execution environment.

The rules in this file are mandatory unless the user explicitly authorizes an exception.

---

## 1. Project Identity

This repository contains a server-side Minecraft LifeSteal mod built with Fabric.

The primary goal is to implement and maintain the requested gameplay features while preserving stability, compatibility, data integrity, and maintainability.

### Core project constraints

- The mod must operate server-side.
- Players must be able to join using an unmodified vanilla client.
- Do not introduce mandatory client-side mod dependencies.
- Do not require a custom client installation or resource pack unless the user explicitly changes this requirement.
- Persistent gameplay data must survive server restarts.
- Gameplay behavior must follow `REQUIREMENTS.md`.

Do not assume that a documented feature is already implemented.

---

## 2. Instruction Priority

When instructions conflict, follow this order:

1. Explicit instructions from the user in the current task.
2. This `AGENTS.md`.
3. `REQUIREMENTS.md` for functional behavior.
4. `AI-COLLABORATION.md` for collaboration and handoff rules.
5. Relevant verification instructions in `RALPH-VERIFY.md`.
6. Runtime-specific instructions in `.codex/`, `.opencode/`, and `.agents/`.

A lower-priority document must not silently override a higher-priority rule.

If two requirements at the same priority conflict, stop and report the conflict instead of choosing one arbitrarily.

---

## 3. Mandatory Initial Inspection

Before modifying anything:

1. Read this file.
2. Read the relevant sections of `REQUIREMENTS.md`.
3. Read the applicable verification instructions.
4. Inspect the repository structure and relevant source files.
5. Inspect the current Git state.
6. Identify existing uncommitted changes.
7. Determine the smallest reasonable scope for the task.

Use:

```bash
git status --short
git diff --stat
```

Do not assume the working tree is clean.

Do not overwrite, discard, revert, or reformat unrelated user changes.

If the repository contains unexpected changes that could be affected by the task, stop and ask before proceeding.

---

## 4. Scope Control

Work only on files necessary for the requested task.

- Do not perform unrelated refactoring.
- Do not rename packages, classes, methods, or configuration keys without a clear reason.
- Do not reorganize directories without authorization.
- Do not modify global OpenCode, Codex, IDE, or operating-system configuration.
- Do not install or remove tools, plugins, dependencies, or skills without authorization.
- Do not modify generated files unless the task requires it.
- Do not introduce new dependencies merely for convenience.

If the task requires expanding its original scope, explain why and obtain approval first.

Never interpret a request to fix one feature as permission to redesign the entire mod.

---

## 5. Requirements Are Authoritative

`REQUIREMENTS.md` is the functional source of truth.

Before implementing a feature:

- Identify the exact requirement being addressed.
- Understand its expected behavior.
- Check related requirements and possible side effects.
- Inspect the current implementation.
- Identify relevant edge cases.
- Determine how the result can be verified.

Do not:

- Invent missing gameplay rules.
- Change numerical values without authorization.
- Remove behavior because it seems unnecessary.
- Replace an explicit requirement with a personal design preference.
- Treat an implementation detail as a requirement unless documented as one.

If a requirement is ambiguous, ask one focused question before implementing behavior that depends on it.

---

## 6. Minecraft and Fabric API Accuracy

Never guess Minecraft or Fabric API signatures.

Before using an unfamiliar API:

1. Identify the exact Minecraft version configured in the project.
2. Identify the corresponding Fabric Loader and Fabric API versions.
3. Inspect the project's existing dependencies and mappings.
4. Consult matching documentation, source code, or available project tooling.
5. Verify that the proposed method, class, field, and callback exist in the configured version.

Do not copy examples from another Minecraft version without checking compatibility.

Do not invent methods or assume that an API from a newer version exists in the current project.

When documentation is incomplete, inspect the actual dependency or mapped source.

Record important verified API findings in `API-NOTES.md` when they are useful for future work.

---

## 7. Java and Fabric Implementation Standards

Follow the existing architecture and coding conventions.

### General rules

- Prefer small, focused changes.
- Keep responsibilities clearly separated.
- Avoid unnecessary global state.
- Avoid duplicated gameplay logic.
- Use clear names and explicit control flow.
- Handle invalid input and unexpected states.
- Keep server-authoritative gameplay logic on the server.
- Avoid blocking server threads with unnecessary work.
- Avoid expensive operations on every tick unless justified.
- Do not swallow exceptions silently.
- Do not use broad exception handling as a substitute for correct error handling.

### Event and callback handling

- Verify event registration and callback signatures.
- Avoid registering the same event multiple times.
- Prevent duplicate execution caused by repeated initialization.
- Check relevant player, world, entity, and server states before accessing them.
- Ensure callbacks do not accidentally execute gameplay logic on the client.

### Persistent data

- Use the project's established persistence architecture.
- Preserve data across server restarts.
- Handle missing, malformed, or outdated data safely.
- Avoid accidental overwrites during save operations.
- Consider migration and backward compatibility when changing stored data.
- Do not silently reset player data to defaults when loading fails.

### Inventory and item operations

- Prevent item duplication and unintended item loss.
- Validate inventory contents before completing transactions.
- Handle full inventories and invalid slots.
- Avoid consuming items before confirming that an operation can succeed.
- Ensure a transaction cannot be completed twice through repeated interaction.

### Commands and permissions

- Follow the project's existing command architecture.
- Validate arguments and target players.
- Apply permission checks on the server.
- Return clear feedback for success and failure.
- Do not expose administrative functionality to unauthorized players.

---

## 8. Security and Multiplayer Integrity

All important gameplay decisions must be validated by the server.

Never trust client-provided data for:

- Player heart counts.
- Kill rewards.
- Purchases.
- Item consumption.
- Permissions.
- Cooldowns.
- Player statistics.
- Administrative operations.

Validate interaction targets, item stacks, player state, and relevant world state.

Protect against:

- Duplicate event execution.
- Repeated packet or interaction processing.
- Invalid or manipulated inventory actions.
- Unauthorized commands.
- Negative or otherwise invalid gameplay values.
- State inconsistencies after player death, disconnect, or server restart.

Do not add client-controlled mechanisms that can directly modify authoritative server data.

---

## 9. Testing and Verification

A code change is not complete merely because it looks correct.

After modifying Java or build-related files:

1. Run the most relevant automated tests.
2. Run the project build.
3. Inspect the complete error output.
4. Review the resulting Git diff.
5. Verify that the implementation is connected to the actual runtime entrypoints.
6. Identify any behavior that still requires manual testing.

Use the project's Gradle wrapper.

Typical commands:

```powershell
.\gradlew.bat test
.\gradlew.bat build
```

Run only the checks relevant to the change when a narrower verification is sufficient, but explain what was and was not tested.

### Verification honesty

Never claim:

- A build succeeded if it was not executed successfully.
- Tests passed if they were not run.
- A feature works in-game based only on compilation.
- A bug is fixed without verifying the relevant behavior.
- An API is compatible without checking the configured version.

Distinguish clearly between:

- Implemented.
- Compiled.
- Automated tests passed.
- Runtime tested.
- Manually verified in-game.

---

## 10. Documentation Maintenance

Documentation must describe the actual project, not an imagined implementation.

When changing behavior:

- Update the relevant requirement documentation if the user authorized a requirement change.
- Update API notes when a verified API finding is reusable.
- Update blocker documentation when a blocker is resolved or new evidence changes its status.
- Keep setup instructions consistent with the actual configuration.
- Do not mark unfinished work as completed.

Do not duplicate large sections of documentation across multiple files.

Use links to the authoritative document instead.

---

## 11. Git and File Safety

Never perform destructive Git operations without explicit user approval.

Do not run commands such as:

```bash
git reset --hard
git clean -fd
git checkout -- .
git restore .
```

Do not:

- Delete user files.
- Replace entire directories unnecessarily.
- Force-push.
- Rewrite commit history.
- Commit changes unless explicitly requested.
- Change branches without authorization.
- Discard uncommitted work.

Before finishing, inspect:

```bash
git status --short
git diff --check
git diff --stat
```

Review the actual diff, not just the command's exit code.

---

## 12. Multi-Agent Collaboration

Multiple AI agents may work on this repository.

Every agent must:

- Read the shared project instructions.
- Respect the assigned task and file scope.
- Avoid modifying files owned by another active task.
- Avoid duplicating work already completed.
- Communicate important discoveries and blockers.
- Report changed files and verification evidence.

Do not assume another agent has completed a task just because it was assigned.

Do not start nested AI agents, background coding sessions, or external workflows unless the user or the active orchestration instructions authorize them.

When handing work to another agent, provide:

- The task objective.
- Relevant requirements.
- Allowed file scope.
- Existing implementation context.
- Expected result.
- Required verification.
- Known risks and blockers.

See `AI-COLLABORATION.md` for the shared collaboration protocol.

---

## 13. Completion Report

Every completed implementation task must end with a concise report containing:

### Changes
- What was changed.
- Which files were modified.
- Why the changes were necessary.

### Verification
- Commands actually executed.
- Whether they passed or failed.
- Relevant test results.
- Any checks that were not performed.

### Remaining work
- Known limitations.
- Unresolved issues.
- Manual testing still required.
- Any decisions needed from the user.

Do not hide failures or omit important limitations.

A task is complete only when its requested scope has been addressed and the result has been honestly verified.

---

## 14. Final Principle

Preserve the project before improving it.

Correctness, data integrity, server authority, compatibility, and explicit user requirements take priority over speed, unnecessary abstraction, and speculative improvements.

## graphify

This project has a knowledge graph at graphify-out/ with god nodes, community structure, and cross-file relationships.

When the user types `/graphify`, use the installed graphify skill or instructions before doing anything else.

Rules:
- When graphify-out/graph.json exists, run `graphify query "<question>"` before your first grep, search or source-file read for a codebase question, and put this rule in every subagent prompt that explores code. Read raw files only for lines the graph or an earlier read already located. Use `graphify path "<A>" "<B>"` for relationships and `graphify explain "<concept>"` for focused concepts. When the answer is under a Markdown heading, `graphify section "<heading>"` prints that section's text, so the .md need not be opened. These return a scoped subgraph, usually much smaller than GRAPH_REPORT.md or raw grep output.
- Dirty graphify-out/ files are expected after hooks or incremental updates; dirty graph files are not a reason to skip graphify. Only skip graphify if the task is about stale or incorrect graph output, or the user explicitly says not to use it.
- If graphify-out/wiki/index.md exists, use it for broad navigation instead of raw source browsing.
- Read graphify-out/GRAPH_REPORT.md only for broad architecture review or when query/path/explain do not surface enough context.
- After modifying code, run `graphify update .` to keep the graph current (AST-only, no API cost).
- A committed graphify-out/graph.json is rewritten whole on every build, so a large diff to it in a pull request is expected. Do not flag it as churn or suggest skipping the graph rebuild or its hooks.
