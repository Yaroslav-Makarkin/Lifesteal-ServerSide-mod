---
name: prompt-engine/bridge
description: ChatGPT ↔ OpenCode bridge using file-based handoff protocol. Enables task submission, status reporting, and result retrieval without network exposure. Works as primary fallback when direct ACP/API connection is unavailable.
---

# ChatGPT / OpenCode Bridge

This skill implements a secure, practical integration between ChatGPT (planning/control interface) and local OpenCode (execution environment) using a **file-based handoff protocol** as the primary mechanism. Direct ACP/API connections are documented as secondary options for users with compatible infrastructure.

## Verified Capabilities (No Assumptions)

| Mechanism | Status | Verification | Constraints |
|-----------|--------|--------------|-------------|
| **File-based handoff** | ✅ Primary | Works via local filesystem | Manual copy/paste or shared directory |
| **ACP Server** | ✅ Native | `opencode acp` starts server | Requires ChatGPT ACP client support |
| **OpenCode API** | ✅ Native | `opencode api` REST/WebSocket | Requires running OpenCode server |
| **Session Export/Import** | ✅ Native | `opencode session export/import` | Manual JSON transfer |
| **MCP Bridge** | ❌ Not viable | `rea` is read-only only | No session control via MCP |
| **Direct ChatGPT → localhost** | ❌ Not supported | ChatGPT cannot access localhost | Security boundary |

## Architecture

```
┌─────────────────────────────────────────────────────────────────┐
│                    CHATGPT (Planning/Control)                   │
│  • Task submission                                              │
│  • Plan review & approval                                       │
│  • Result review & follow-up                                    │
└─────────────────────────────┬───────────────────────────────────┘
                              │ File-based handoff
                              ▼
┌─────────────────────────────────────────────────────────────────┐
│  .opencode/bridge/                                              │
│  ├── inbox/           # ChatGPT → OpenCode task submissions    │
│  ├── outbox/          # OpenCode → ChatGPT results/status      │
│  ├── status/          # Real-time execution status             │
│  └── archive/         # Completed task records                 │
└─────────────────────────────┬───────────────────────────────────┘
                              │ File-based handoff
                              ▼
┌─────────────────────────────────────────────────────────────────┐
│                    OPENCODE (Execution)                         │
│  • Task polling & validation                                    │
│  • Prompt Engine execution (Phases 1-4)                         │
│  • Approval enforcement (Phase 4)                               │
│  • Result writing & status updates                              │
└─────────────────────────────────────────────────────────────────┘
```

## Bridge Directory Structure

```
.opencode/bridge/
├── inbox/
│   └── task-<uuid>.json          # Task submission from ChatGPT
├── outbox/
│   └── result-<uuid>.json        # Execution result for ChatGPT
├── status/
│   └── task-<uuid>.json          # Real-time status updates
├── archive/
│   ├── task-<uuid>.json          # Archived submissions
│   └── result-<uuid>.json        # Archived results
└── lock/
    └── task-<uuid>.lock          # Prevents duplicate execution
```

## Task Submission Format (ChatGPT → OpenCode)

```json
{
  "schemaVersion": 1,
  "bridgeId": "bridge-uuid-v4",
  "taskId": "task-uuid-v4",
  "submittedAt": "ISO8601",
  "source": "chatgpt",
  "payload": {
    "objective": "Short description of the task goal",
    "requirements": ["R4", "R5"],
    "risk": "LOW|MEDIUM|HIGH",
    "context": {
      "gitStatus": "clean|dirty",
      "currentBranch": "main",
      "relevantFiles": ["src/main/java/..."]
    },
    "constraints": [
      "No gameplay changes without approval",
      "No destructive git operations",
      "Preserve existing user modifications"
    ],
    "approvalRequired": ["GIT_COMMIT_PUSH", "GAMEPLAY_CHANGE"]
  },
  "metadata": {
    "chatgptSessionId": "optional-session-id",
    "priority": "normal",
    "timeoutMinutes": 60
  }
}
```

## Execution Result Format (OpenCode → ChatGPT)

```json
{
  "schemaVersion": 1,
  "bridgeId": "bridge-uuid-v4",
  "taskId": "task-uuid-v4",
  "completedAt": "ISO8601",
  "source": "opencode",
  "status": "COMPLETED|FAILED|BLOCKED|APPROVAL_REQUIRED",
  "result": {
    "verdict": "PASS|PARTIAL|FAIL|BLOCKED",
    "phasesCompleted": 3,
    "phasesTotal": 4,
    "evidence": [
      "HeartMathTest.java:42 - failing test shows off-by-one",
      "HeartMath.java:28 - calculation uses health/2 instead of (health+1)/2"
    ],
    "changedFiles": [
      "src/main/java/com/jarda/lifesteal/combat/HeartMath.java",
      "src/test/java/com/jarda/lifesteal/combat/HeartMathTest.java"
    ],
    "approvals": [
      {
        "action": "git commit",
        "category": "GIT_COMMIT_PUSH",
        "status": "granted",
        "decidedAt": "ISO8601"
      }
    ],
    "blockers": []
  },
  "taskStateRef": ".opencode/task-state/task-<taskId>.json"
}
```

## Status Update Format (Real-time)

```json
{
  "schemaVersion": 1,
  "bridgeId": "bridge-uuid-v4",
  "taskId": "task-uuid-v4",
  "updatedAt": "ISO8601",
  "phase": 2,
  "phaseName": "Minimal Fix + Regression Test",
  "phaseStatus": "IN_PROGRESS|VERIFIED|BLOCKED",
  "currentAction": "Running subagent: general",
  "subagentSessionId": "ses_abc123",
  "pendingApprovals": [
    { "action": "git commit", "category": "GIT_COMMIT_PUSH" }
  ],
  "lastCheckpoint": "ISO8601"
}
```

## Bridge Operations

### submitTask(taskPayload)

1. Generate `bridgeId` and `taskId` (UUID v4)
2. Validate payload against schema
3. Write to `.opencode/bridge/inbox/task-<taskId>.json`
4. Create lock file `.opencode/bridge/lock/task-<taskId>.lock`
5. Return `{ bridgeId, taskId, status: "submitted" }`

### pollTasks() → OpenCode background task

1. List files in `.opencode/bridge/inbox/`
2. For each task file:
   - Check lock file exists and is not stale (> 5 min)
   - Read and validate task payload
   - Move to processing (rename inbox → status/)
   - Execute via Prompt Engine (`prompt-engine/executor`)
   - Write status updates to `.opencode/bridge/status/`
   - On completion, write result to `.opencode/bridge/outbox/`
   - Move task to `.opencode/bridge/archive/`
   - Release lock

### getResult(taskId) → ChatGPT retrieval

1. Read `.opencode/bridge/outbox/result-<taskId>.json`
2. Return result or `{ status: "pending" }` if not ready

### getStatus(taskId) → ChatGPT status check

1. Read `.opencode/bridge/status/task-<taskId>.json`
2. Return current status or `{ status: "not_found" }`

## Security Model

- **No network exposure**: All communication via local filesystem
- **No credentials in files**: Task payloads contain no API keys, tokens, or secrets
- **Approval enforcement preserved**: Phase 4 approval checks run normally
- **Input validation**: All payloads validated against schema before processing
- **Duplicate prevention**: Lock files prevent concurrent execution of same task
- **Stale lock detection**: Locks older than 5 minutes are considered abandoned

## ACP/API Integration (Optional, Secondary)

For users with compatible infrastructure:

### ACP Server Setup
```bash
# Start OpenCode ACP server
opencode acp

# In ChatGPT (if ACP client supported), connect to:
# ws://localhost:<port>/acp
```

### OpenCode API Usage
```bash
# Start OpenCode API server
opencode api

# Submit task via REST
curl -X POST http://localhost:<port>/api/sessions \
  -H "Content-Type: application/json" \
  -d '{ "prompt": "Execute task: Fix HeartMath off-by-one" }'
```

**Note**: These require the user to have ACP/API client support in their ChatGPT environment. The file-based protocol remains the primary supported mechanism.

## Integration with Prompt Engine

The bridge uses existing Prompt Engine skills:

```markdown
# Bridge execution flow:
1. pollTasks() detects new task in inbox/
2. Load prompt-engine/bridge skill
3. Load prompt-engine/executor skill
4. Load prompt-engine/state skill
5. Create TaskState from task payload
6. Execute via executePhasePlan()
7. Write status updates during execution
8. Write final result to outbox/
9. Archive task files
```

## Usage Instructions

### For ChatGPT (Task Submission)

```javascript
// 1. Prepare task payload
const task = {
  objective: "Fix HeartMath off-by-one error in heart calculation",
  requirements: ["R4"],
  risk: "LOW",
  context: { relevantFiles: ["src/main/java/.../HeartMath.java"] }
};

// 2. Submit via bridge
const result = await submitTask(task);
// Returns: { bridgeId, taskId, status: "submitted" }

// 3. Poll for status
const status = await getStatus(taskId);
// Returns: { phase: 2, phaseStatus: "IN_PROGRESS", ... }

// 4. Retrieve result when complete
const result = await getResult(taskId);
// Returns: { status: "COMPLETED", verdict: "PASS", ... }
```

### For OpenCode (Task Execution)

```bash
# Start bridge polling (runs in background)
opencode run --agent build --prompt "Start bridge polling"

# Or manually execute a submitted task
opencode run --agent build --prompt "Execute bridge task: task-uuid-v4"
```

## Validation Checklist

When testing the bridge:

- [ ] Task submission creates valid inbox file with schemaVersion=1
- [ ] Polling detects task within 5 seconds
- [ ] Lock file prevents duplicate execution
- [ ] Status updates written during execution
- [ ] Result written to outbox on completion
- [ ] Task files archived after completion
- [ ] Approval enforcement works (Phase 4)
- [ ] Malformed payloads rejected with clear error
- [ ] Stale locks cleaned up automatically
- [ ] Works with existing TaskState save/load/recovery

---

**Phase 5 Status:** File-based handoff protocol implemented as primary mechanism. ACP/API documented as secondary options.