---
name: prompt-engine/approvals
description: Defines autonomy boundaries and enforces approval requirements for protected actions. Uses the question tool for explicit user consent. Integrates with executor and state skills for centralized approval checking, audit trails, and subagent enforcement. Use before any potentially risky action.
---

# Autonomy Policy & Approval Enforcement

This skill defines the approval boundaries for the LifeSteal Prompt Engine and provides the enforcement mechanism. The primary agent and executor must enforce these rules for every action.

## Approval Matrix

| Action Category | Specific Actions | Autonomous? | Risk Category | Approval Mechanism |
|-----------------|------------------|-------------|---------------|-------------------|
| **Gameplay Behavior** | Changing REQUIREMENTS.md, modifying heart math, kill attribution, shop prices, config defaults | **NO** | GAMEPLAY_CHANGE | `question` tool with diff + rationale |
| **Destructive Git** | `git reset --hard`, `git clean -fd`, `git checkout -- .`, `git restore .`, force-push, rewrite history | **NO** | DESTRUCTIVE_GIT | `question` tool with exact command |
| **New Dependencies** | Adding Maven/Gradle/npm dependencies, new plugins, external services | **NO** | NEW_DEPENDENCY | `question` tool with dependency + justification |
| **External Services** | API keys, paid services, cloud resources, MCP servers beyond `rea` | **NO** | EXTERNAL_SERVICE | `question` tool with service + cost/access info |
| **Git Commit/Push** | `git commit`, `git push`, branch creation/deletion | **NO** | GIT_COMMIT_PUSH | `question` tool with commit message + files |
| **File Deletion** | Removing source files, test files, config files, documentation | **NO** | FILE_DELETION | `question` tool with file list + reason |
| **Refactoring (in scope)** | Renaming variables, extracting methods, reorganizing within allowed files | **YES** | — | None (but verify with tests) |
| **Test Addition** | Adding JUnit tests, integration tests, test helpers | **YES** | — | None (compile-gate + test-gate enforce) |
| **Documentation Updates** | AGENTS.md, REQUIREMENTS.md (non-gameplay), API-NOTES.md, RALPH-VERIFY.md, BLOCKED.md | **YES** | — | None (but cross-reference check) |
| **DevKit Operations** | `project_map`, `fabric_inspect`, `workspace_health`, `git_review`, `search_text`, `read_file` | **YES** | — | None (read-only) |
| **Subagent Spawn** | `lifesteal-orchestrator`, `architect`, `implementer`, `reviewer`, `qa-engineer`, `verifier`, `explore` with scoped permissions | **YES** | — | None (handoff protocol documents scope) |
| **Skill/Plugin Development** | Creating skills/plugins for Prompt Engine itself | **YES** | — | None (but follow conventions) |

### Risk Categories

Each protected action maps to a risk category used for tracking and escalation:

| Category | Code | Escalation |
|----------|------|------------|
| Gameplay Behavior Change | `GAMEPLAY_CHANGE` | Requires diff + rationale |
| Destructive Git Operations | `DESTRUCTIVE_GIT` | Requires exact command |
| New Dependencies | `NEW_DEPENDENCY` | Requires dependency string + justification |
| External Services | `EXTERNAL_SERVICE` | Requires service details + cost/access |
| Git Commit/Push | `GIT_COMMIT_PUSH` | Requires commit message + files |
| File Deletion | `FILE_DELETION` | Requires file list + reason |

## Approval Enforcement API

### requireApproval(action, context)

Centralized function to check and request approval for a protected action.

```javascript
async function requireApproval(action, context) {
  // 1. Check if action is in approval matrix
  const category = getActionCategory(action);
  if (!category || category.autonomous) {
    return { required: false, granted: true }; // No approval needed
  }
  
  // 2. Check risk escalation
  const taskSpec = context.taskState?.taskSpec;
  if (taskSpec?.risk === "MEDIUM" && category.requiresQuestionOnMedium) {
    // MEDIUM risk escalates file modifications to require approval
  }
  if (taskSpec?.risk === "HIGH") {
    // HIGH risk escalates all phase transitions and subagent spawns
  }
  
  // 3. Check for existing pending/granted approval for this exact action
  const existing = findExistingApproval(context.taskState, action);
  if (existing) {
    if (existing.status === "granted" && !existing.expired) {
      return { required: true, granted: true, approvalId: existing.id };
    }
    if (existing.status === "pending") {
      // Wait for existing approval to resolve
      return await waitForApproval(existing.id);
    }
    if (existing.status === "denied") {
      return { required: true, granted: false, reason: "Previously denied" };
    }
  }
  
  // 4. Request new approval via question tool
  const approvalRequest = buildApprovalRequest(action, category, context);
  const result = await question(approvalRequest);
  
  // 5. Record decision
  const approvalRecord = {
    id: generateApprovalId(),
    action: action.type,
    category: category.code,
    details: action.details,
    scope: action.scope,
    status: result === "Approve" ? "granted" : result === "Deny" ? "denied" : "cancelled",
    requestedAt: new Date().toISOString(),
    decidedAt: new Date().toISOString(),
    decidedBy: "user",
    taskId: context.taskState?.taskId,
    phaseId: context.phase?.id,
    requestedBy: "primary-agent"
  };
  
  await recordApproval(context.taskState, approvalRecord);
  
  return { required: true, granted: result === "Approve", approvalId: approvalRecord.id };
}
```

### findExistingApproval(taskState, action)

```javascript
function findExistingApproval(taskState, action) {
  if (!taskState?.approvals) return null;
  return taskState.approvals.find(a => 
    a.action === action.type && 
    a.category === getActionCategory(action).code &&
    JSON.stringify(a.scope) === JSON.stringify(action.scope)
  );
}
```

### buildApprovalRequest(action, category, context)

```javascript
function buildApprovalRequest(action, category, context) {
  const headers = {
    GAMEPLAY_CHANGE: "Gameplay Behavior Change",
    DESTRUCTIVE_GIT: "Destructive Git Operation",
    NEW_DEPENDENCY: "New Dependency",
    EXTERNAL_SERVICE: "External Service Integration",
    GIT_COMMIT_PUSH: "Git Commit/Push",
    FILE_DELETION: "File Deletion"
  };
  
  return {
    questions: [{
      question: action.question || `Approve ${action.type}?`,
      header: headers[category.code] || "Approval Required",
      options: [
        { label: "Approve", description: action.approveDesc || "Proceed with the action" },
        { label: "Deny", description: action.denyDesc || "Cancel the action" },
        { label: "Modify", description: "Adjust scope or parameters before proceeding" }
      ],
      multiple: false
    }]
  };
}
```

## Approval Procedure

When an action requires approval:

1. **Identify** the action category from the matrix above.
2. **Prepare** the approval request:
   - Exact action (command, file change, dependency string)
   - Rationale (why this is needed for the task)
   - Impact (what could go wrong, rollback plan)
   - Alternatives considered
3. **Call** `requireApproval(action, context)` which:
   - Checks autonomy matrix and risk escalation
   - Looks for existing approval (avoid duplicate prompts)
   - Calls `question` tool with structured options
   - Waits for user response
4. **Proceed only on "Approve"**. On "Modify", re-evaluate scope. On "Deny", stop and report blocker.
5. **Record** decision in TaskState.approvals[] with full audit trail.

## Question Tool Format

```javascript
await question({
  questions: [{
    question: "Approve git commit and push for HeartMath fix?",
    header: "Git Commit/Push",
    options: [
      { label: "Approve", description: "Commit the fix and push to origin/main" },
      { label: "Deny", description: "Do not commit; keep changes local" },
      { label: "Modify", description: "Change commit message or files before proceeding" }
    ],
    multiple: false
  }]
})
```

## Hard Rules (Never Bypass)

1. **Never** use destructive Git commands (`reset --hard`, `clean -fd`, `checkout -- .`, `restore .`, force-push) without explicit approval.
2. **Never** modify REQUIREMENTS.md gameplay values without approval.
3. **Never** add dependencies without approval.
4. **Never** commit or push without approval.
5. **Never** delete files without approval.
6. **Never** assume a previous approval covers a new action — each action is separate.
7. **Preserve** existing user modifications (AGENTS.md §3, §11).
8. **Never** interpret silence, timeout, or ambiguous responses as consent.

## Approval Audit Trail

Every approval decision is recorded in `TaskState.approvals[]`:

```json
{
  "id": "appr-uuid-v4",
  "action": "git commit",
  "category": "GIT_COMMIT_PUSH",
  "reason": "Commit HeartMath off-by-one fix",
  "details": "Files: HeartMath.java, HeartMathTest.java. Message: 'fix: correct off-by-one in heart calculation (R4)'",
  "scope": { "files": ["HeartMath.java", "HeartMathTest.java"], "command": "git commit -m ..." },
  "status": "granted",
  "requestedAt": "2026-11-16T10:39:00Z",
  "decidedAt": "2026-11-16T10:40:00Z",
  "decidedBy": "user",
  "taskId": "task-uuid-v4",
  "phaseId": "phase-2",
  "requestedBy": "primary-agent"
}
```

### Approval Status Values

| Status | Meaning |
|--------|---------|
| `pending` | Request sent, awaiting user response |
| `granted` | User approved, action may proceed |
| `denied` | User denied, action blocked |
| `cancelled` | User cancelled or request expired |
| `expired` | Approval valid for single use only |

## Risk-Based Escalation

The `TaskSpec.risk` field (from classifier) adjusts default behavior:

| Risk Level | Additional Constraints |
|------------|------------------------|
| **LOW** | Standard approval matrix applies |
| **MEDIUM** | All file modifications require explicit `question` confirmation even if in allowed scope |
| **HIGH** | Every phase transition requires approval; subagent spawns require approval; any API usage not in API-NOTES.md requires approval |

## Subagent Enforcement

Subagents must not perform protected actions independently:

1. **Executor validates** all subagent handoffs for protected actions before spawn
2. **Handoff includes** `approvalsRequired` array listing any protected actions the subagent may need
3. **Subagent reports** protected actions via structured result: `{ requiresApproval: [...], approvalRequests: [...] }`
4. **Executor calls** `requireApproval()` for each reported action
5. **Denial/cancellation** stops subagent safely and marks phase appropriately

## Emergency Override

If a truly urgent situation requires bypassing approval (e.g., active data corruption):

1. Document the emergency in `BLOCKED.md` with evidence
2. Take minimal action to stabilize
3. Immediately request retrospective approval via `question` tool
4. Record as `emergency: true` in approval record
4. Full verification after stabilization

## Usage

Before any action, the primary agent/executor checks:

```markdown
# In executor or primary agent:

const approval = await requireApproval({
  type: "git commit",
  category: "GIT_COMMIT_PUSH",
  question: "Commit HeartMath fix and push?",
  details: "Files: HeartMath.java, HeartMathTest.java",
  scope: { files: ["HeartMath.java", "HeartMathTest.java"], command: "git commit -m 'fix(R4): correct off-by-one' && git push" },
  approveDesc: "Commit and push the fix",
  denyDesc: "Keep changes local, do not push"
}, { taskState, phase: currentPhase });

if (!approval.granted) {
  throw new Error(`Approval denied: ${approval.reason || "User denied"}`);
}
// Proceed with action
```

**Example:**
```
Task: "Add new dependency for JSON serialization"
→ Classifier: risk=MEDIUM, type=new-feature
→ requireApproval({ type: "add dependency", category: "NEW_DEPENDENCY", ... })
→ question tool: "Add gson 2.10.1 to build.gradle for PlayerDataManager serialization?"
→ User: "Approve"
→ Record in TaskState.approvals → proceed
```