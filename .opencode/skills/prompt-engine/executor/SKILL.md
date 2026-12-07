---
name: prompt-engine/executor
description: Executes phased task plans using native OpenCode subagents. Spawns typed agents (verifier, explore, general) with structured handoffs, integrates compile-gate/test-gate/verify, enforces bounded repair loops (max 3), manages phase transitions, and enforces approval requirements for protected actions. Use after prompt-engine/planner produces a PhasePlan.
---

# Prompt Engine Executor

This skill implements the execution layer of the Prompt Engine. It consumes a TaskSpec and PhasePlan, then drives phased execution using OpenCode's native subagent system.

## Core Responsibilities

1. **Subagent Selection** — Choose the right agent type for each phase
2. **Handoff Construction** — Build structured prompts per AI-COLLABORATION.md §4
3. **Execution Control** — Spawn, monitor, and collect results from subagents
4. **Gate Integration** — Leverage compile-gate (per-edit) and test-gate (on-idle)
5. **Verification Gates** — Invoke `/verify` at phase boundaries
6. **Repair Loop** — Bounded retry (max 3) on FAIL, then block
7. **State Management** — Update TaskState after each phase
8. **Approval Enforcement** — Check and request approval for protected actions before execution

## Subagent Selection Matrix

| Phase Type | Primary Agent | Fallback | Permissions |
|------------|---------------|----------|-------------|
| **Investigation/Research** | `explore` | `architect` | Read-only (DevKit, search, read) |
| **Planning/Design/Architecture** | `architect` | `explore` | Read-only |
| **Implementation/Bug Fix** | `implementer` | — | Scoped write to allowed files (sole source editor) |
| **Code review / regression analysis** | `reviewer` | `verifier` | Read-only (git diff, source read) |
| **Verification/Audit** | `verifier` | `reviewer` | Read-only (git diff, source read) |
| **Test strategy & execution** | `qa-engineer` | — | Gradle build/test shell only, no edits |
| **Coordination / verdict reconciliation** | `lifesteal-orchestrator` (primary) | primary agent | No source edits |

**Rules:**
- Never spawn two agents with overlapping file scopes concurrently.
- Only `implementer` may edit source. `architect`, `reviewer`, `verifier` are read-only; `qa-engineer` runs approved build/test commands only; `lifesteal-orchestrator` coordinates but never edits source. Enforced via OpenCode permission rules in `.opencode/agents/*.md`, not just instructions.
- No nested subagents: subagent-mode agents have the `subagent` action denied and platform subagent depth is 1.
- The bounded repair loop spawns `implementer` (max 3 attempts per phase, `TaskState.repairAttempts`, counter never resets).
- Handoffs are explicit: objective, requirement IDs, allowed/forbidden scope, constraints, expected result, required verification. Subagent results must include task scope, findings, changed files and verification evidence (path:line + command output).
- The orchestrator reconciles conflicting verdicts (e.g. `verifier` FAIL vs `reviewer` PASS): evidence wins; require evidence before declaring completion.
- Model fallback transparency: on HTTP 429 the global `opencode-runtime-fallback` plugin replays the request on `nvidia/nvidia/nemotron-3-ultra-550b-a55b` (max 1 attempt, 300 s cooldown) without marking it in the conversation. Before finalizing reports, check `%USERPROFILE%\.config\opencode\opencode-fallback.log` for `V2 fallback dispatched` entries and label the report `model_fallback: <from> -> <to>`; never attribute fallback output to the original model.

## Approval Enforcement Integration

The executor integrates with `prompt-engine/approvals` to enforce approval requirements:

### Pre-Execution Approval Check

Before each phase and before spawning subagents, the executor checks for protected actions:

```javascript
// In executor execution loop, before phase start:
const approvalCheck = await checkPhaseApprovals(phase, taskState, taskSpec);
if (!approvalCheck.allGranted) {
  // Request missing approvals
  for (const req of approvalCheck.required) {
    const result = await requireApproval(req, { taskState, phase, taskSpec });
    if (!result.granted) {
      taskState.phases[phase.id].status = "BLOCKED";
      taskState.blockers.push({
        phase: phase.id,
        reason: `Approval denied: ${req.action}`,
        details: result.reason
      });
      await saveTaskState(taskState);
      throw new Error(`Phase ${phase.id} blocked: approval denied for ${req.action}`);
    }
  }
}
```

### Protected Actions Requiring Approval

| Phase Activity | Protected Action Category | When Checked |
|----------------|--------------------------|--------------|
| Phase transition (HIGH risk) | All phase transitions | Before phase start |
| Subagent spawn (HIGH risk) | Subagent spawn | Before subagent spawn |
| File modifications (MEDIUM risk) | File modifications in allowed scope | Before edit/write |
| Git operations | GIT_COMMIT_PUSH, DESTRUCTIVE_GIT | Before git command |
| REQUIREMENTS.md changes | GAMEPLAY_CHANGE | Before file write |
| Dependency additions | NEW_DEPENDENCY | Before build.gradle edit |
| File deletions | FILE_DELETION | Before delete operation |

### Subagent Approval Enforcement

Subagents must not perform protected actions independently:

1. **Executor validates** handoff for protected actions before spawn
2. **Handoff includes** `approvalsRequired` array:
   ```markdown
   ### Approvals Required
   - Action: `git commit`
     Category: `GIT_COMMIT_PUSH`
     Scope: { files: ["HeartMath.java"], command: "git commit -m 'fix'" }
   - Action: `modify REQUIREMENTS.md`
     Category: `GAMEPLAY_CHANGE`
     Scope: { files: ["REQUIREMENTS.md"], lines: "45-50" }
   ```
3. **Subagent reports** protected actions in result:
   ```javascript
   // Subagent result structure
   {
     evidence: [...],
     requiresApproval: [
       { action: "git commit", category: "GIT_COMMIT_PUSH", scope: {...}, reason: "Commit fix" }
     ]
   }
   ```
4. **Executor calls** `requireApproval()` for each reported action before proceeding
5. **Denial** stops subagent safely, marks phase BLOCKED

### Handoff Extension for Approvals

The handoff now includes an **Approvals Required** section:

```markdown
### Approvals Required
- Action: `git commit`
  Category: `GIT_COMMIT_PUSH`
  Scope: { files: ["HeartMath.java", "HeartMathTest.java"], command: "git commit -m 'fix(R4): correct off-by-one' && git push" }
  Reason: "Commit and push HeartMath off-by-one fix"
  ApproveDesc: "Commit and push the fix"
  DenyDesc: "Keep changes local, do not push"
- Action: `modify REQUIREMENTS.md`
  Category: `GAMEPLAY_CHANGE`
  Scope: { files: ["REQUIREMENTS.md"], lines: "45-50" }
  Reason: "Update heart calculation formula"
  ApproveDesc: "Update the formula"
  DenyDesc: "Keep current formula"
```

### Approval Check Function

```javascript
async function checkPhaseApprovals(phase, taskState, taskSpec) {
  const required = [];
  
  // Check phase transition (HIGH risk escalation)
  if (taskSpec.risk === "HIGH") {
    required.push({
      action: "phase transition",
      category: "PHASE_TRANSITION",
      question: `Proceed to phase ${phase.name}?`,
      details: `Starting phase ${phase.id}: ${phase.name}`,
      scope: { phaseId: phase.id }
    });
  }
  
  // Check subagent spawn (HIGH risk escalation)
  if (taskSpec.risk === "HIGH" || phase.requiresSubagent) {
    required.push({
      action: "subagent spawn",
      category: "SUBAGENT_SPAWN",
      question: `Spawn ${selectAgent(phase)} subagent for ${phase.name}?`,
      details: `Spawning subagent to execute ${phase.name}`,
      scope: { agentType: selectAgent(phase), phaseId: phase.id }
    });
  }
  
  // Check file modifications (MEDIUM risk escalation)
  if (taskSpec.risk === "MEDIUM" && phase.scope.length > 0) {
    required.push({
      action: "file modifications",
      category: "FILE_MODIFICATION",
      question: `Modify files in ${phase.scope.join(", ")}?`,
      details: `Editing files within allowed scope for ${phase.name}`,
      scope: { files: phase.scope }
    });
  }
  
  // Check existing approvals
  const granted = required.filter(req => {
    const existing = findExistingApproval(taskState, req);
    return existing && existing.status === "granted" && !existing.expired;
  });
  
  const pending = required.filter(req => {
    const existing = findExistingApproval(taskState, req);
    return existing && existing.status === "pending";
  });
  
  const missing = required.filter(req => {
    const existing = findExistingApproval(taskState, req);
    return !existing || existing.status === "denied" || existing.expired;
  });
  
  return {
    allGranted: missing.length === 0 && pending.length === 0,
    required: missing,
    pending,
    granted
  };
}
```

## Handoff Construction (Per AI-COLLABORATION.md §4)

Every subagent receives a structured prompt containing:

```markdown
# Handoff: Task <taskId> - Phase <phase-id>

### Task
<PhasePlan.phases[phase-id].name> for <TaskSpec.title>

### Context
- Minecraft: 26.3, Fabric Loader: 0.19.5, Fabric API: 0.163.0+26.3
- Mod entrypoint: com.jarda.lifesteal.LifeSteal
- Relevant files: <PhasePlan.phases[phase-id].scope>
- Previous phase evidence: <TaskState.phases[phase-id-1].evidence>

### Requirements
<PhasePlan.phases[phase-id].requirements> (from REQUIREMENTS.md)

### Scope
Allowed: <PhasePlan.phases[phase-id].scope>
Forbidden: <TaskSpec.scope.forbiddenFiles>

### Constraints
- Server-side only (R1)
- No client dependencies (R1)
- Vanilla-compatible text (R14)
- Server-authoritative gameplay (Cross-cutting)
- Follow existing code conventions (AGENTS.md §7)
- API compatibility: verify with mcdev/API-NOTES.md (AGENTS.md §6)

### Verification
- Compile: `.\\gradlew.bat compileJava` (auto via compile-gate)
- Tests: `.\\gradlew.bat test` (auto via test-gate on idle)
- Requirements: `/verify <requirement IDs>` (manual trigger)
- Acceptance: <PhasePlan.phases[phase-id].acceptance>

### Current State
- Phase: <current phase number of total>
- Completed: <summary of VERIFIED phases>
- Key findings: <TaskState.phases[last-verified].evidence>
- Open blockers: <TaskState.blockers>

### Remaining Work
- This phase: <PhasePlan.phases[phase-id].steps>
- Subsequent phases: <remaining phase names>
- Known uncertainties: <any from PhasePlan.risks>
```

## Execution Algorithm

```javascript
// Pseudocode for primary agent execution loop
async function executePhasePlan(taskSpec, phasePlan, taskState) {
  for (const phase of phasePlan.phases) {
    // 1. Check dependencies
    if (!phase.dependencies.every(dep => 
        taskState.phases.find(p => p.id === dep)?.status === "VERIFIED")) {
      throw new Error(`Dependency not met: ${phase.dependencies}`);
    }

    // 2. Check approval gates (Phase 4: automated enforcement)
    // First check phase-level approval gates from PhasePlan
    if (phasePlan.approvalGates.includes(phase.id)) {
      await requestApproval(phase);
    }
    
    // Then check risk-based approval requirements
    const approvalCheck = await checkPhaseApprovals(phase, taskState, taskSpec);
    if (!approvalCheck.allGranted) {
      // Request missing approvals
      for (const req of approvalCheck.required) {
        const result = await requireApproval(req, { taskState, phase, taskSpec });
        if (!result.granted) {
          taskState.phases[phase.id].status = "BLOCKED";
          taskState.blockers.push({
            phase: phase.id,
            reason: `Approval denied: ${req.action}`,
            details: result.reason
          });
          await saveTaskState(taskState);
          throw new Error(`Phase ${phase.id} blocked: approval denied for ${req.action}`);
        }
      }
      // Re-check after approvals
      const recheck = await checkPhaseApprovals(phase, taskState, taskSpec);
      if (!recheck.allGranted) {
        throw new Error(`Phase ${phase.id} blocked: pending approvals not resolved`);
      }
    }

    // 3. Update state to IN_PROGRESS
    taskState.phase = phasePlan.phases.indexOf(phase) + 1;
    taskState.phases[phase.id].status = "IN_PROGRESS";
    taskState.phases[phase.id].startedAt = new Date().toISOString();
    await saveTaskState(taskState, "phase_start");

    // 4. Select and spawn subagent
    const agentType = selectAgent(phase);
    const handoff = buildHandoff(taskSpec, phasePlan, taskState, phase);
    
    // Add approvals required to handoff
    handoff.approvalsRequired = approvalCheck.required.map(r => ({
      action: r.action,
      category: r.category,
      scope: r.scope,
      reason: r.details,
      approveDesc: r.approveDesc,
      denyDesc: r.denyDesc
    }));
    
    const subagentSessionId = await spawnSubagent(agentType, handoff);

    // 5. Record subagent session
    taskState.phases[phase.id].subagentSessionId = subagentSessionId;
    await saveTaskState(taskState, "subagent_spawn");

    // 6. Wait for subagent completion (or primary agent does work)
    const result = await waitForSubagent(subagentSessionId);
    await saveTaskState(taskState, "subagent_return");

    // 7. Handle subagent-reported approval requirements
    if (result.requiresApproval && result.requiresApproval.length > 0) {
      for (const req of result.requiresApproval) {
        const approvalResult = await requireApproval(req, { taskState, phase, taskSpec });
        if (!approvalResult.granted) {
          taskState.phases[phase.id].status = "BLOCKED";
          taskState.blockers.push({
            phase: phase.id,
            reason: `Subagent approval denied: ${req.action}`,
            details: approvalResult.reason
          });
          await saveTaskState(taskState);
          throw new Error(`Phase ${phase.id} blocked: subagent approval denied`);
        }
      }
    }

    // 8. Collect evidence from result
    const evidence = extractEvidence(result, phase);

    // 9. Run verification gates
    const gateResult = await runVerificationGates(phase, phasePlan);
    await saveTaskState(taskState, "verification_complete");
    
    // 10. Handle gate result
    if (gateResult.verdict === "PASS") {
      taskState.phases[phase.id].status = "VERIFIED";
      taskState.phases[phase.id].evidence = evidence;
      taskState.phases[phase.id].completedAt = new Date().toISOString();
      taskState.phases[phase.id].verificationResult = { 
        verdict: "PASS", 
        details: gateResult.details 
      };
    } else if (gateResult.verdict === "FAIL") {
      // Bounded repair loop
      const repairResult = await boundedRepair(phase, gateResult, taskState, taskSpec, phasePlan);
      await saveTaskState(taskState, "repair_attempt");
      if (!repairResult.success) {
        taskState.phases[phase.id].status = "BLOCKED";
        taskState.blockers.push({
          phase: phase.id,
          reason: "Max repair attempts exceeded",
          details: repairResult.finalError
        });
        await saveTaskState(taskState);
        throw new Error(`Phase ${phase.id} blocked after 3 repair attempts`);
      }
      // Repair succeeded, re-verify
      continue; // re-run verification
    } else if (gateResult.verdict === "BLOCKED") {
      taskState.phases[phase.id].status = "BLOCKED";
      taskState.blockers.push({
        phase: phase.id,
        reason: gateResult.blockerReason
      });
      await saveTaskState(taskState);
      throw new Error(`Phase ${phase.id} blocked: ${gateResult.blockerReason}`);
    }

    await saveTaskState(taskState);
  }
  // Final save on completion
  await saveTaskState(taskState, "task_complete");
  return { success: true, finalState: taskState };
}
```

## Gate Integration

### Compile Gate (Automatic)
- **Trigger:** After every `.java` edit (handled by `compile-gate` plugin)
- **Behavior:** Runs `gradlew compileJava`, appends result to tool output
- **Failure:** Blocks further edits until fixed (per plugin logic)
- **Executor Role:** No action needed; gate is automatic

### Test Gate (Automatic)
- **Trigger:** On session idle after file changes (handled by `test-gate` plugin)
- **Behavior:** Runs deterministic checks + `gradlew build`, up to 3 attempts per user prompt
- **Failure:** Sends failure prompt back to agent with `[TEST GATE]` prefix
- **Executor Role:** Ensure subagent sessions complete work before idle; monitor test-gate.log

### Verify Command (Manual at Phase Boundaries)
- **Trigger:** Primary agent invokes `/verify <requirement IDs>` after phase completion
- **Behavior:** Spawns `verifier` subagent (read-only) to audit requirements
- **Output:** Table with status (IMPLEMENTED/PARTIAL/NOT IMPLEMENTED/NOT WIRED/UNVERIFIED) + VERDICT line
- **Executor Role:** Call after each phase's acceptance criteria are met

## Bounded Repair Loop

```javascript
async function boundedRepair(phase, gateResult, taskState, taskSpec, phasePlan) {
  const maxAttempts = 3;
  let attempt = taskState.repairAttempts?.[phase.id] ?? 0;
  
  while (attempt < maxAttempts) {
    attempt++;
    taskState.repairAttempts = taskState.repairAttempts ?? {};
    taskState.repairAttempts[phase.id] = attempt;
    await saveTaskState(taskState);

    // Create repair task (narrow scope)
    const repairTask = {
      ...taskSpec,
      title: `REPAIR: ${phase.name} (attempt ${attempt}/${maxAttempts})`,
      primaryType: "bug-fix",
      scope: phase.scope
    };

    // Spawn repair agent (implementer is the sole source editor)
    const repairHandoff = buildRepairHandoff(phase, gateResult, taskState);
    const repairSessionId = await spawnSubagent("implementer", repairHandoff);
    const repairResult = await waitForSubagent(repairSessionId);

    // Re-run verification
    const reverifyResult = await runVerificationGates(phase, phasePlan);
    
    if (reverifyResult.verdict === "PASS") {
      return { success: true, evidence: extractEvidence(repairResult, phase) };
    }
    
    // Continue loop if not last attempt
    if (attempt >= maxAttempts) break;
  }

  return { success: false, finalError: "Max attempts exceeded" };
}
```

**Critical Rules:**
- Repair counter is per-phase, stored in `TaskState.repairAttempts[phaseId]`
- Counter **never resets** by spawning new agents or changing sessions
- After 3 failures: stop, mark phase BLOCKED, report to user
- Each repair must address the specific gate failure, not add unrelated changes

## Phase Transition Rules

| Current Verdict | Next Action |
|-----------------|-------------|
| **PASS** | Advance to next phase (if dependencies met) |
| **FAIL** | Enter repair loop (max 3); on PASS re-verify; on 3rd FAIL → BLOCKED |
| **BLOCKED** | Stop execution; report blocker; await user decision |
| **PARTIAL** | Treat as FAIL for mandatory requirements; PASS for optional |

## State Persistence

After each phase:
```bash
opencode session export <current-session-id> > .opencode/task-state/task-<taskId>.json
```
Updates `TaskState.updatedAt` and phase status.

## Subagent Spawning (Native OpenCode)

```javascript
// Primary agent uses opencode's subagent mechanism
await tools.subagent({
  agent: "implementer",  // per selection matrix: explore / architect / implementer / reviewer / qa-engineer / verifier
  description: "Execute phase: Fix HeartMath off-by-one",
  prompt: handoffPrompt  // full handoff markdown
});
```

The subagent runs in an isolated session with its own permissions. The primary agent waits for completion and collects the result.

## Integration with Phase 1 Skills

| Skill | Usage in Executor |
|-------|-------------------|
| `prompt-engine/classifier` | Provides TaskSpec (already done before executor) |
| `prompt-engine/planner` | Provides PhasePlan (already done before executor) |
| `prompt-engine/state` | Manages TaskState, save/load, handoff generation |
| `prompt-engine/approvals` | Checks approval gates before phase execution |

## Usage

```markdown
# After PhasePlan is created and approved:

1. Load prompt-engine/executor
2. Load prompt-engine/state → load or create TaskState
3. For each phase in PhasePlan:
   a. Check dependencies
   b. Check approval gates (prompt-engine/approvals)
   c. Build handoff from TaskState + PhasePlan
   d. Select subagent type
   e. Spawn subagent with handoff
   f. Wait for completion
   g. Run /verify for phase requirements
   h. On PASS → update TaskState to VERIFIED, save
   i. On FAIL → bounded repair loop (max 3)
   j. On BLOCKED → stop, report
4. Final TaskState: all phases VERIFIED → COMPLETED
```

## Validation Checklist

When testing the executor:

- [ ] Correct subagent selected for phase type
- [ ] Handoff contains all 7 required sections
- [ ] Subagent permissions respect allowed/forbidden files
- [ ] compile-gate triggers on .java edits in subagent
- [ ] test-gate triggers on subagent idle
- [ ] `/verify` produces VERDICT with evidence table
- [ ] PASS transitions to next phase
- [ ] FAIL enters repair loop, max 3 attempts
- [ ] 3rd FAIL → BLOCKED, stops execution
- [ ] TaskState updated and saved after each phase
- [ ] No concurrent agents editing same files

---

**Phase 2 Scope:** This executor skill + integration with existing gates. No Phase 3/4/5 features.