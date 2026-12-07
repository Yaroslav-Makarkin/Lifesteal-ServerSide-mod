---
name: prompt-engine/state
description: Manages persistent task state and handoff protocol for multi-agent collaboration. Defines the TaskState schema, save/load/recover operations, and handoff format aligned with AI-COLLABORATION.md. Use to persist progress across sessions and hand off work to other agents.
---

# Task State and Handoff Protocol

This skill defines the shared state format and handoff protocol for LifeSteal tasks. It enables persistent progress tracking and clean agent-to-agent handoffs using OpenCode's native session export/import.

## TaskState Schema (JSON)

Stored via OpenCode session export (`opencode session export <session-id>`). The primary agent maintains this as the single source of truth.

```json
{
  "schemaVersion": 1,
  "taskId": "uuid-v4",
  "objective": "Short description of the task goal",
  "phase": 2,
  "totalPhases": 4,
  "taskSpec": {
    "primaryType": "bug-fix|new-feature|investigation|refactoring|documentation|research",
    "secondaryTypes": [],
    "requirementIds": ["R4", "R5"],
    "risk": "LOW|MEDIUM|HIGH"
  },
  "phasePlan": {
    "phases": [
      { "id": "phase-1", "name": "...", "scope": [...], "requirements": [...], "acceptance": "...", "verification": "...", "dependencies": [] }
    ],
    "acceptanceCriteria": [...],
    "verificationPlan": { "compile": "...", "tests": "...", "verify": "...", "manual": [...] },
    "risks": [...],
    "approvalGates": [...]
  },
  "phases": [
    {
      "id": "phase-1",
      "name": "Reproduce & Root Cause",
      "status": "VERIFIED",
      "scope": ["src/main/java/com/jarda/lifesteal/combat/HeartMath.java"],
      "requirements": ["R4"],
      "acceptance": "Root cause identified at file:line with evidence",
      "evidence": [
        "HeartMathTest.java:42 - failing test shows off-by-one",
        "HeartMath.java:28 - calculation uses health/2 instead of (health+1)/2"
      ],
      "subagentSessionId": "ses_abc123",
      "commandsRun": [
        ".\\gradlew.bat test --tests HeartMathTest",
        "git diff src/main/java/com/jarda/lifesteal/combat/HeartMath.java"
      ],
      "completedAt": "2026-11-16T10:30:00Z",
      "verificationResult": { "verdict": "PASS", "details": "..." }
    },
    {
      "id": "phase-2",
      "name": "Minimal Fix + Regression Test",
      "status": "IN_PROGRESS",
      "scope": ["src/main/java/com/jarda/lifesteal/combat/HeartMath.java", "src/test/java/com/jarda/lifesteal/combat/HeartMathTest.java"],
      "requirements": ["R4"],
      "acceptance": "Fix applied, regression test passes, compile OK",
      "evidence": [],
      "subagentSessionId": "ses_def456",
      "commandsRun": [],
      "startedAt": "2026-11-16T10:35:00Z"
    }
  ],
  "blockers": [],
  "approvals": [
    {
      "id": "appr-uuid-v4",
      "action": "git commit",
      "category": "GIT_COMMIT_PUSH",
      "reason": "Commit fix for HeartMath off-by-one",
      "details": "Files: HeartMath.java, HeartMathTest.java. Message: 'fix: correct off-by-one in heart calculation (R4)'",
      "scope": { "files": ["HeartMath.java", "HeartMathTest.java"], "command": "git commit -m 'fix(R4): correct off-by-one' && git push" },
      "status": "granted",
      "requestedAt": "2026-11-16T10:39:00Z",
      "decidedAt": "2026-11-16T10:40:00Z",
      "decidedBy": "user",
      "taskId": "task-uuid-v4",
      "phaseId": "phase-2",
      "requestedBy": "primary-agent",
      "emergency": false
    }
  ],
  "repairAttempts": { "phase-2": 1 },
  "createdAt": "2026-11-16T10:25:00Z",
  "updatedAt": "2026-11-16T10:35:00Z",
  "lastCheckpoint": "2026-11-16T10:35:00Z",
  "checkpointReason": "phase_start"
}
```

### Schema Fields

| Field | Required | Description |
|-------|----------|-------------|
| `schemaVersion` | Yes | Integer, current = 1. Enables future migration. |
| `taskId` | Yes | UUID v4, unique per task. |
| `objective` | Yes | Human-readable task description. |
| `phase` | Yes | Current phase index (1-based). |
| `totalPhases` | Yes | Total phases in PhasePlan. |
| `taskSpec` | Yes | Output from classifier. |
| `phasePlan` | Yes | Full PhasePlan from planner (for recovery without re-planning). |
| `phases` | Yes | Array of phase states with evidence and verification. |
| `blockers` | Yes | Array of blocker objects. |
| `approvals` | Yes | Array of approval records with full audit trail. |
| `repairAttempts` | Yes | Object mapping phaseId → attempt count (persists across restarts). |
| `createdAt` | Yes | ISO8601 timestamp. |
| `updatedAt` | Yes | ISO8601 timestamp, updated on every save. |
| `lastCheckpoint` | Yes | ISO8601 timestamp of last successful save. |
| `checkpointReason` | Yes | Reason for checkpoint (see Checkpoint Boundaries). |

### Approval Record Schema

```json
{
  "id": "appr-uuid-v4",
  "action": "git commit",
  "category": "GIT_COMMIT_PUSH",
  "reason": "Human-readable reason",
  "details": "Full details of the action",
  "scope": { "files": [], "command": "..." },
  "status": "pending|granted|denied|cancelled|expired",
  "requestedAt": "ISO8601",
  "decidedAt": "ISO8601",
  "decidedBy": "user",
  "taskId": "task-uuid-v4",
  "phaseId": "phase-2",
  "requestedBy": "primary-agent|subagent-type",
  "emergency": false
}
```

### Approval Status Values

| Status | Meaning |
|--------|---------|
| `pending` | Request sent, awaiting user response |
| `granted` | User approved, action may proceed (single-use) |
| `denied` | User denied, action blocked |
| `cancelled` | User cancelled or request expired |
| `expired` | Approval valid for single use only |

### Schema Fields

| Field | Required | Description |
|-------|----------|-------------|
| `schemaVersion` | Yes | Integer, current = 1. Enables future migration. |
| `taskId` | Yes | UUID v4, unique per task. |
| `objective` | Yes | Human-readable task description. |
| `phase` | Yes | Current phase index (1-based). |
| `totalPhases` | Yes | Total phases in PhasePlan. |
| `taskSpec` | Yes | Output from classifier. |
| `phasePlan` | Yes | Full PhasePlan from planner (for recovery without re-planning). |
| `phases` | Yes | Array of phase states with evidence and verification. |
| `blockers` | Yes | Array of blocker objects. |
| `approvals` | Yes | Array of approval records. |
| `repairAttempts` | Yes | Object mapping phaseId → attempt count (persists across restarts). |
| `createdAt` | Yes | ISO8601 timestamp. |
| `updatedAt` | Yes | ISO8601 timestamp, updated on every save. |
| `lastCheckpoint` | Yes | ISO8601 timestamp of last successful save. |
| `checkpointReason` | Yes | Reason for checkpoint (see Checkpoint Boundaries). |

### Phase Status Values

| Status | Meaning |
|--------|---------|
| `PENDING` | Phase not yet started |
| `IN_PROGRESS` | Phase actively being worked on |
| `VERIFIED` | Phase complete; `/verify` or test-gate PASS; evidence recorded |
| `BLOCKED` | Cannot proceed; blocker documented in `blockers` array |

### Phase State Object

```json
{
  "id": "phase-1",
  "name": "Phase name",
  "status": "VERIFIED",
  "scope": ["file patterns"],
  "requirements": ["R1", "R2"],
  "acceptance": "Observable acceptance condition",
  "evidence": ["file:line", "command output", "VERDICT: PASS"],
  "subagentSessionId": "ses_xxx",
  "commandsRun": ["command1", "command2"],
  "startedAt": "ISO8601",
  "completedAt": "ISO8601",
  "verificationResult": { "verdict": "PASS", "details": "..." }
}
```

## Persistence Architecture

### Storage Location

```
.opencode/task-state/
├── task-<taskId>.json          # Current task state (atomic write)
├── task-<taskId>.json.backup   # Previous valid state (for corruption recovery)
└── index.json                  # Optional: maps taskId → filename for multi-task support
```

### Atomic Write Strategy

1. Write to `.opencode/task-state/task-<taskId>.json.tmp`
2. Validate JSON is well-formed and schema-valid
3. If existing file exists, copy to `.backup`
4. Rename `.tmp` → target (atomic on POSIX, near-atomic on Windows)
5. Update `lastCheckpoint` and `updatedAt`

### Schema Validation

On load, validate:
- `schemaVersion` == 1 (current)
- Required fields present
- `taskId` is valid UUID
- `phase` in range [0, totalPhases]
- All phase statuses are valid enum values
- `repairAttempts` values ≤ 3

## Checkpoint Boundaries

`save()` is automatically triggered at these boundaries:

| Boundary | Trigger | checkpointReason |
|----------|---------|------------------|
| Task initialization | After classifier + planner complete | `task_init` |
| After planning | PhasePlan created and approved | `planning_complete` |
| Before phase start | Phase status → IN_PROGRESS | `phase_start` |
| Before subagent spawn | Handoff constructed, about to spawn | `subagent_spawn` |
| After subagent return | Subagent completed, before verification | `subagent_return` |
| After verification | Verification gates executed | `verification_complete` |
| After repair attempt | Repair loop iteration complete | `repair_attempt` |
| Task completion | All phases VERIFIED | `task_complete` |

**Failed checkpoint handling:** If `save()` fails (IO error, validation error), the error is surfaced immediately. Execution pauses and reports the failure — never silently continues with unsaved state.

## State Operations

### save(taskState, reason)

```javascript
async function save(taskState, checkpointReason) {
  const stateDir = join(process.cwd(), ".opencode", "task-state");
  await mkdir(stateDir, { recursive: true });
  
  const fileName = `task-${taskState.taskId}.json`;
  const filePath = join(stateDir, fileName);
  const tmpPath = filePath + ".tmp";
  const backupPath = filePath + ".backup";
  
  // Update timestamps
  taskState.updatedAt = new Date().toISOString();
  taskState.lastCheckpoint = taskState.updatedAt;
  taskState.checkpointReason = checkpointReason;
  
  // Validate schema before write
  const validation = validateSchema(taskState);
  if (!validation.valid) {
    throw new Error(`Schema validation failed: ${validation.errors.join(", ")}`);
  }
  
  // Atomic write: tmp → validate → backup → rename
  const json = JSON.stringify(taskState, null, 2);
  await writeFile(tmpPath, json, "utf8");
  
  // Re-read and validate
  const reRead = JSON.parse(await readFile(tmpPath, "utf8"));
  const reValidation = validateSchema(reRead);
  if (!reValidation.valid) {
    await unlink(tmpPath).catch(() => {});
    throw new Error(`Post-write validation failed: ${reValidation.errors.join(", ")}`);
  }
  
  // Backup existing
  try {
    await copyFile(filePath, backupPath);
  } catch {} // Ignore if no existing file
  
  // Atomic rename
  await rename(tmpPath, filePath);
  
  return { success: true, path: filePath };
}
```

### load(taskId)

```javascript
async function load(taskId) {
  const filePath = join(process.cwd(), ".opencode", "task-state", `task-${taskId}.json`);
  
  let json;
  try {
    json = JSON.parse(await readFile(filePath, "utf8"));
  } catch (e) {
    // Try backup
    const backupPath = filePath + ".backup";
    try {
      json = JSON.parse(await readFile(backupPath, "utf8"));
    } catch {
      throw new Error(`No valid state file found for task ${taskId}`);
    }
  }
  
  // Validate schema
  const validation = validateSchema(json);
  if (!validation.valid) {
    throw new Error(`State schema invalid: ${validation.errors.join(", ")}`);
  }
  
  // Check schema version
  if (json.schemaVersion !== 1) {
    throw new Error(`Unsupported schema version: ${json.schemaVersion}`);
  }
  
  return json;
}
```

### recover(taskId)

```javascript
async function recover(taskId) {
  const taskState = await load(taskId);
  
  // 1. Detect interruption type
  const currentPhase = taskState.phases.find(p => p.id === `phase-${taskState.phase}`);
  
  if (!currentPhase) {
    // Phase index mismatch - possible corruption
    throw new Error(`Phase ${taskState.phase} not found in state`);
  }
  
  // 2. Classify interruption
  let recoveryAction;
  
  if (currentPhase.status === "VERIFIED") {
    // Clean state - resume at next phase
    recoveryAction = { type: "resume_next", phase: taskState.phase + 1 };
  } else if (currentPhase.status === "IN_PROGRESS") {
    // Interrupted during phase execution
    if (currentPhase.subagentSessionId) {
      // Subagent was spawned - check if it completed
      const subagentCompleted = await checkSubagentCompletion(currentPhase.subagentSessionId);
      if (subagentCompleted) {
        // Subagent finished but verification not run
        recoveryAction = { type: "verify_pending", phase: taskState.phase };
      } else {
        // Subagent interrupted - mark phase as needs restart
        recoveryAction = { type: "restart_phase", phase: taskState.phase };
      }
    } else {
      // Phase started but no subagent spawned yet
      recoveryAction = { type: "restart_phase", phase: taskState.phase };
    }
  } else if (currentPhase.status === "BLOCKED") {
    // Blocked - requires user decision
    recoveryAction = { type: "blocked", phase: taskState.phase, blockers: taskState.blockers };
  } else {
    // PENDING or unknown
    recoveryAction = { type: "restart_phase", phase: taskState.phase };
  }
  
  // 3. Reconcile with workspace
  const workspaceChanges = await getWorkspaceChanges(taskState);
  
  // 4. Return recovery plan
  return {
    taskState,
    recoveryAction,
    workspaceChanges,
    preserved: {
      completedPhases: taskState.phases.filter(p => p.status === "VERIFIED"),
      repairAttempts: taskState.repairAttempts,
      approvals: taskState.approvals,
      evidence: taskState.phases.flatMap(p => p.evidence)
    }
  };
}
```

### validateSchema(taskState)

```javascript
function validateSchema(state) {
  const errors = [];
  
  if (!state.schemaVersion || state.schemaVersion !== 1) {
    errors.push("schemaVersion must be 1");
  }
  if (!state.taskId || !/^[0-9a-f-]{36}$/i.test(state.taskId)) {
    errors.push("taskId must be valid UUID");
  }
  if (!state.objective) {
    errors.push("objective is required");
  }
  if (typeof state.phase !== "number" || state.phase < 0) {
    errors.push("phase must be non-negative number");
  }
  if (typeof state.totalPhases !== "number" || state.totalPhases < 1) {
    errors.push("totalPhases must be >= 1");
  }
  if (state.phase > state.totalPhases) {
    errors.push("phase cannot exceed totalPhases");
  }
  if (!state.taskSpec || !state.taskSpec.primaryType) {
    errors.push("taskSpec.primaryType required");
  }
  if (!state.phasePlan || !Array.isArray(state.phasePlan.phases)) {
    errors.push("phasePlan.phases required");
  }
  if (!Array.isArray(state.phases)) {
    errors.push("phases must be array");
  }
  if (!Array.isArray(state.blockers)) {
    errors.push("blockers must be array");
  }
  if (!Array.isArray(state.approvals)) {
    errors.push("approvals must be array");
  }
  if (!state.repairAttempts || typeof state.repairAttempts !== "object") {
    errors.push("repairAttempts must be object");
  }
  for (const [phaseId, attempts] of Object.entries(state.repairAttempts)) {
    if (typeof attempts !== "number" || attempts < 0 || attempts > 3) {
      errors.push(`repairAttempts.${phaseId} must be 0-3`);
    }
  }
  
  const validStatuses = ["PENDING", "IN_PROGRESS", "VERIFIED", "BLOCKED"];
  for (const phase of state.phases) {
    if (!validStatuses.includes(phase.status)) {
      errors.push(`phase ${phase.id} has invalid status: ${phase.status}`);
    }
    if (phase.repairAttempts !== undefined && (phase.repairAttempts < 0 || phase.repairAttempts > 3)) {
      errors.push(`phase ${phase.id} repairAttempts out of range`);
    }
  }
  
  // Validate approval records
  const validApprovalStatuses = ["pending", "granted", "denied", "cancelled", "expired"];
  const validCategories = ["GAMEPLAY_CHANGE", "DESTRUCTIVE_GIT", "NEW_DEPENDENCY", "EXTERNAL_SERVICE", "GIT_COMMIT_PUSH", "FILE_DELETION", "PHASE_TRANSITION", "SUBAGENT_SPAWN", "FILE_MODIFICATION"];
  for (const approval of state.approvals) {
    if (!approval.id || !/^[0-9a-f-]{36}$/i.test(approval.id)) {
      errors.push(`approval ${approval.action || "unknown"} missing valid id`);
    }
    if (!approval.action) {
      errors.push(`approval ${approval.id} missing action`);
    }
    if (!approval.category || !validCategories.includes(approval.category)) {
      errors.push(`approval ${approval.id} has invalid category: ${approval.category}`);
    }
    if (!validApprovalStatuses.includes(approval.status)) {
      errors.push(`approval ${approval.id} has invalid status: ${approval.status}`);
    }
    if (!approval.requestedAt || !isValidISO8601(approval.requestedAt)) {
      errors.push(`approval ${approval.id} missing valid requestedAt`);
    }
    if (approval.status !== "pending" && (!approval.decidedAt || !isValidISO8601(approval.decidedAt))) {
      errors.push(`approval ${approval.id} missing valid decidedAt for status ${approval.status}`);
    }
    if (!approval.taskId || !/^[0-9a-f-]{36}$/i.test(approval.taskId)) {
      errors.push(`approval ${approval.id} missing valid taskId`);
    }
    if (approval.phaseId && typeof approval.phaseId !== "string") {
      errors.push(`approval ${approval.id} phaseId must be string`);
    }
  }
  
  return { valid: errors.length === 0, errors };
}

function isValidISO8601(dateString) {
  const date = new Date(dateString);
  return date instanceof Date && !isNaN(date) && date.toISOString() === dateString;
}
```

## Recovery Behavior

### Interruption Scenarios

| Scenario | Detection | Recovery Action |
|----------|-----------|-----------------|
| Clean shutdown after VERIFIED | `status: VERIFIED`, no IN_PROGRESS | Resume at next phase |
| Crash during subagent execution | `IN_PROGRESS` + `subagentSessionId` set | Check subagent session; if incomplete → restart phase |
| Crash before subagent spawn | `IN_PROGRESS` + no `subagentSessionId` | Restart phase (no work lost) |
| Crash during verification | `IN_PROGRESS` + verificationResult missing | Re-run verification |
| Crash during repair attempt | `repairAttempts` incremented, no new verification | Continue repair loop (counter preserved) |
| Crash during approval wait | `IN_PROGRESS` + pending approvals | Preserve pending approvals, wait for resolution |
| State file corrupted | JSON parse error or schema invalid | Try backup; if both fail → report corruption, require manual intervention |
| Schema version mismatch | `schemaVersion` != 1 | Report incompatibility, require manual migration |

### Approval Handling in Recovery

**Critical Rule:** A restart must **never** silently convert pending approval into approved status.

```javascript
function handleApprovalsInRecovery(taskState) {
  const pendingApprovals = taskState.approvals.filter(a => a.status === "pending");
  const grantedApprovals = taskState.approvals.filter(a => a.status === "granted");
  
  // Mark all pending approvals as expired (they require fresh user input)
  for (const approval of pendingApprovals) {
    approval.status = "expired";
    approval.expiredAt = new Date().toISOString();
    approval.expiredReason = "Session restarted - approval request expired";
  }
  
  // Single-use granted approvals remain granted but marked as used
  for (const approval of grantedApprovals) {
    if (!approval.usedAt) {
      approval.usedAt = new Date().toISOString();
    }
    approval.singleUse = true; // Prevent reuse
  }
  
  return {
    expiredCount: pendingApprovals.length,
    grantedCount: grantedApprovals.length,
    message: pendingApprovals.length > 0 
      ? "Pending approvals expired - new approval required"
      : "Approvals preserved"
  };
}
```

### Safe Fallback for Uncertain Subagent State

If exact subagent completion cannot be determined:

```javascript
async function handleUncertainSubagent(taskState, phase) {
  // 1. Inspect workspace for changes since phase started
  const changes = await getWorkspaceChangesSince(phase.startedAt);
  
  // 2. If no changes → subagent did nothing or failed early
  if (changes.length === 0) {
    return { action: "restart_phase", reason: "No workspace changes detected" };
  }
  
  // 3. If changes exist but unverified → create narrow verification task
  return {
    action: "verify_changes",
    reason: "Workspace changes detected without verification",
    scope: changes.map(c => c.path),
    task: {
      title: `Verify changes from interrupted phase ${phase.id}`,
      type: "investigation",
      scope: changes.map(c => c.path)
    }
  };
}
```

### Recovery Algorithm

```
recover(taskId):
  1. Load taskState (with backup fallback)
  2. Validate schema (including approval records)
  3. Handle approvals in recovery (expire pending, mark granted as used)
  4. Find current phase (taskState.phase)
  5. Classify interruption:
     a. VERIFIED → resume_next
     b. IN_PROGRESS + subagentSessionId → check subagent completion
        i. Completed → verify_pending
        ii. Incomplete → restart_phase
     c. IN_PROGRESS + no subagentSessionId → restart_phase
     d. IN_PROGRESS + pending approvals → blocked (wait for resolution)
     e. BLOCKED → blocked (user decision)
  6. Reconcile workspace changes
  7. If uncertain subagent state → safe fallback (verify_changes)
  8. Return recovery plan with preserved evidence and approval state
```

## Integration with Executor

The executor skill calls these operations:

```markdown
# In executor execution loop:

# Before phase start
await save(taskState, "phase_start");

# Before subagent spawn
await save(taskState, "subagent_spawn");

# After subagent returns
await save(taskState, "subagent_return");

# After verification
await save(taskState, "verification_complete");

# After repair attempt
await save(taskState, "repair_attempt");

# On task completion
await save(taskState, "task_complete");
```

## Usage

```markdown
# Save current state (called by executor at checkpoints)
await save(taskState, "phase_start");

# Load state on session resume
const taskState = await load("uuid-v4");

# Recover after crash/restart
const recovery = await recover("uuid-v4");
# recovery.recoveryAction tells you what to do next
```

---

## Handoff Protocol (Per AI-COLLABORATION.md §4)

When handing work to another agent (subagent or new session), the handoff **must** contain:

```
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
```

## Handoff Generation (Automated from TaskState)

The primary agent generates a handoff document for each subagent spawn:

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

## Subagent Session Tracking

Each subagent spawn records its `sessionID` in `TaskState.phases[].subagentSessionId`. This enables:
- Recovery: re-spawn with same context if subagent crashes
- Audit: trace which subagent did what
- Isolation: subagent permissions enforce read-only or scoped writes

## Evidence Standards

Every `evidence` entry must be **verifiable**:
- `file:line` — exact source location
- `command output` — actual terminal output (not "it passed")
- `test result` — test name + pass/fail + relevant assertion
- `VERDICT: PASS` — from `/verify` command

**Never** use: "should work", "probably fixed", "looks correct", "tested locally" without output.

## Phase 3 Status

✅ **Implemented in Phase 3:**
- TaskState schema with schemaVersion, phasePlan, repairAttempts, checkpoint metadata
- Atomic save() with temp file + backup + validation
- load() with backup fallback and schema validation
- recover() with interruption classification and safe fallback
- Checkpoint boundaries at 8 execution points
- Repair counter persistence across restarts
- Workspace reconciliation for uncertain subagent state

🚫 **NOT in Phase 3 (deferred):**
- Automated approval enforcement (Phase 4)
- External bridges (Phase 5)