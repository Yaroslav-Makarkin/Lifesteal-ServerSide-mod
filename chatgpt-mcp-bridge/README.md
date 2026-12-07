# LifeSteal Prompt Assistant - ChatGPT MCP Bridge

A local MCP stdio server that connects the ChatGPT Desktop plugin to the existing LifeSteal Prompt Engine file-based Bridge (Phase 5).

## Overview

This bridge connects ChatGPT Desktop to the LifeSteal Prompt Engine via the existing file-based handoff protocol (Phase 5 Bridge). It exposes 4 MCP tools via stdio:

- `submit_task` - Submit a new task to the LifeSteal Prompt Engine
- `get_task_status` - Get real-time status of a running task
- `get_task_result` - Get the final result of a completed task
- `approve_action` - Approve or deny a pending action requiring user approval

## Architecture

```
ChatGPT Desktop (Plugin)
        │
        ▼ (MCP stdio)
┌─────────────────────────────┐
│  MCP Server (stdio)         │
│  chatgpt-mcp-bridge         │
└───────────────┬─────────────┘
                │
                ▼ (File-based handoff)
┌─────────────────────────────┐
│  .opencode/bridge/          │
│  ├── inbox/   (ChatGPT → OC)│
│  ├── outbox/  (OC → ChatGPT)│
│  ├── status/  (real-time)   │
│  ├── archive/ (completed)   │
│  └── lock/    (mutex)       │
└───────────────┬─────────────┘
                │
                ▼
┌─────────────────────────────┐
│  OpenCode (Execution)       │
│  • Prompt Engine (Phases 1-4)│
│  • Phase 4 Approval Enforcement│
│  • Compile/Test Gates        │
│  • TaskState persistence     │
└─────────────────────────────┘
```

## Files Created

```
chatgpt-mcp-bridge/
├── plugin.json          # Agent Plugins 1.0 manifest
├── package.json         # npm package configuration
├── tsconfig.json        # TypeScript configuration
├── jest.config.js       # Jest test configuration
├── README.md            # This file
├── src/
│   ├── index.ts                 # Main exports
│   ├── types.ts                 # TypeScript type definitions
│   ├── adapter.ts               # BridgeAdapter - reuses Phase 5 Bridge APIs
│   ├── mcp-server.ts            # MCP stdio server with 4 tools
│   └── __tests__/
│       └── bridge.test.ts       # 24 unit tests (all passing)
└── dist/                         # Compiled output (after build)
```

## Installation

### Prerequisites

- Node.js >= 20.0.0
- OpenCode installed and configured
- LifeSteal project with Phase 5 Bridge at `.opencode/bridge/`
- ChatGPT Desktop with local plugin support (Windows)

### Installation Steps

1. **Build the bridge:**
   ```bash
   cd chatgpt-mcp-bridge
   npm install
   npm run build
   ```

2. **Configure ChatGPT Desktop:**
   
   Add to your ChatGPT Desktop plugins configuration:
   ```json
   {
     "mcpServers": {
       "lifesteal-prompt-assistant": {
         "command": "node",
         "args": ["C:/Users/jaros/Desktop/LifeSteal/chatgpt-mcp-bridge/dist/mcp-server.js"],
         "cwd": "C:/Users/jaros/Desktop/LifeSteal"
       }
     }
   }
   ```
   
   Or add the plugin directory to ChatGPT Desktop's local plugin folder.

3. **Verify OpenCode project path:**
   Ensure the `cwd` in the config points to your LifeSteal project root (where `.opencode/bridge/` exists).

### Verify Installation

1. Start OpenCode in your LifeSteal project:
   ```bash
   cd C:\Users\jaros\Desktop\LifeSteal
   opencode
   ```

2. In ChatGPT Desktop, the `lifesteal-prompt-assistant` plugin should appear in the plugin list.

3. Test with a simple task:
   ```
   Submit a task: "Fix HeartMath off-by-one error" with requirements ["R4"] and risk "LOW"
   ```

## MCP Tools Reference

### 1. submit_task
Submit a new task to the LifeSteal Prompt Engine.

**Input:**
```json
{
  "objective": "Fix HeartMath off-by-one error in heart calculation",
  "requirements": ["R4"],
  "risk": "LOW",
  "context": {
    "gitStatus": "clean",
    "currentBranch": "main",
    "relevantFiles": ["src/main/java/com/jarda/lifesteal/combat/HeartMath.java"]
  },
  "approvalRequired": ["GIT_COMMIT_PUSH"]
}
```

**Output:**
```json
{
  "success": true,
  "bridgeId": "bridge-uuid-v4",
  "taskId": "task-uuid-v4",
  "status": "submitted"
}
```

### get_task_status
Get real-time status of a running task.

**Input:**
```json
{ "taskId": "task-uuid-v4" }
```

**Output (running):**
```json
{
  "status": "running",
  "phase": 2,
  "phaseName": "Minimal Fix + Regression Test",
  "phaseStatus": "IN_PROGRESS",
  "currentAction": "Running subagent: general",
  "subagentSessionId": "ses_abc123",
  "pendingApprovals": [{ "action": "git commit", "category": "GIT_COMMIT_PUSH" }],
  "lastCheckpoint": "2026-11-16T20:05:00.000Z"
}
```

**Output (completed):**
```json
{
  "status": "completed",
  "verdict": "PASS",
  "phasesCompleted": 3,
  "phasesTotal": 4,
  "evidence": ["HeartMathTest.java:42 - failing test shows off-by-one"],
  "changedFiles": ["src/main/java/.../HeartMath.java"],
  "approvals": [{ "action": "git commit", "category": "GIT_COMMIT_PUSH", "status": "granted", "decidedAt": "..." }],
  "blockers": []
}
```

### get_task_result
Get the final result of a completed task.

**Input:**
```json
{ "taskId": "task-uuid-v4" }
```

**Output:**
```json
{
  "status": "completed",
  "verdict": "PASS",
  "phasesCompleted": 3,
  "phasesTotal": 4,
  "evidence": ["HeartMathTest.java:42 - failing test shows off-by-one"],
  "changedFiles": ["src/main/java/.../HeartMath.java"],
  "approvals": [{ "action": "git commit", "category": "GIT_COMMIT_PUSH", "status": "granted", "decidedAt": "..." }],
  "blockers": [],
  "taskStateRef": ".opencode/task-state/task-uuid.json"
}
```

### approve_action
Approve or deny a pending action that requires user approval.

**Input:**
```json
{
  "taskId": "task-uuid-v4",
  "action": "git commit",
  "category": "GIT_COMMIT_PUSH",
  "decision": "approve",
  "scope": { "files": ["HeartMath.java"] }
}
```

**Output:**
```json
{ "success": true, "message": "Action approved" }
```

## Task Payload Schema

```json
{
  "objective": "string (required)",
  "requirements": ["R4", "R5"],
  "risk": "LOW|MEDIUM|HIGH",
  "context": {
    "gitStatus": "clean|dirty",
    "currentBranch": "main",
    "relevantFiles": ["src/..."]
  },
  "approvalRequired": ["GIT_COMMIT_PUSH", "GAMEPLAY_CHANGE"]
}
```

## Approval Categories

| Category | Description |
|----------|-------------|
| `GAMEPLAY_CHANGE` | Changes to REQUIREMENTS.md or gameplay mechanics |
| `DESTRUCTIVE_GIT` | `git reset --hard`, `git clean -fd`, force-push |
| `NEW_DEPENDENCY` | Adding Maven/Gradle/npm dependencies |
| `EXTERNAL_SERVICE` | API keys, paid services, cloud resources |
| `GIT_COMMIT_PUSH` | `git commit`, `git push`, branch operations |
| `FILE_DELETION` | Removing source/test/config files |
| `FILE_MODIFICATION` | Editing files in allowed scope (MEDIUM risk) |
| `PHASE_TRANSITION` | Phase transitions (HIGH risk) |
| `SUBAGENT_SPAWN` | Spawning subagents (HIGH risk) |

## Approval Decisions

| Decision | Effect |
|----------|--------|
| `approve` | Grants permission, marks as single-use |
| `deny` | Blocks the action permanently |
| `modify` | Cancels current request, allows resubmission with modified scope |

## Security

- **No network exposure**: All communication via local filesystem (`.opencode/bridge/`)
- **No credentials in files**: Task payloads contain no API keys, tokens, or secrets
- **Approval enforcement preserved**: Phase 4 approval checks run normally
- **Input validation**: All payloads validated against schema before processing
- **Duplicate prevention**: Lock files (5 min TTL) prevent concurrent execution
- **No arbitrary shell execution**: MCP tools only interact with Bridge files

## Testing

Run the test suite:
```bash
cd chatgpt-mcp-bridge
npm test
```

All 24 tests pass:
- Type utilities: 10 tests
- submitTask: 6 tests
- getTaskStatus: 2 tests
- getTaskResult: 2 tests
- approveAction: 2 tests
- Lock Management: 2 tests

## Verification Results

| Area | Status | Evidence |
|------|--------|----------|
| DevKit search_text fix | PASS | include filters work correctly |
| Live subagent orchestration | PASS | explore agent invoked successfully |
| Multi-phase repair workflow | PASS | FAIL → fix → PASS demonstrated |
| Crash recovery (8 scenarios) | PASS | All scenarios return correct action |
| Approval recovery | PASS | Pending→expired, Granted→singleUse |
| Atomic write (Windows) | PASS | tmp→validate→backup→rename verified |
| Unit tests | PASS | 24/24 tests passing |
| Build | PASS | `npm run build` succeeds |
| Gradle build/tests | PASS | `gradlew compileJava` + `gradlew test` pass |

## Security Limitations

| Limitation | Mitigation |
|------------|------------|
| No direct ChatGPT ACP client | File-based handoff is primary mechanism |
| Manual OpenCode session required | Documented in setup instructions |
| Windows atomic write not fully atomic | Backup file provides recovery |
| Model quota limits | Free models available for testing |

## Manual Setup Required

1. **ChatGPT Desktop Plugin Configuration:**
   - Add MCP server config to ChatGPT Desktop settings
   - Point to `dist/mcp-server.js` with correct working directory

2. **OpenCode Running:**
   - OpenCode must be running in the LifeSteal project directory
   - `.opencode/bridge/` directory must exist

3. **Model Quota:**
   - Primary model (GitHub Copilot) may have quota limits
   - Free models available for testing (`opencode/deepseek-v4.1-flash-free`)

## File Structure

### Changed/Created Files

```
C:\Users\jaros\.config\opencode\plugins\lifesteal-devkit.ts  (DevKit fix)
C:\Users\jaros\Desktop\LifeSteal\chatgpt-mcp-bridge\
├── plugin.json
├── package.json
├── tsconfig.json
├── jest.config.js
├── README.md
├── src/
│   ├── index.ts
│   ├── types.ts
│   ├── adapter.ts
│   ├── mcp-server.ts
│   └── __tests__/bridge.test.ts
└── dist/ (generated after build)
```

### Existing Files Modified

- `C:\Users\jaros\.config\opencode\plugins\lifesteal-devkit.ts` - DevKit search_text include filter fix

### New Directories Created

- `.opencode/bridge/inbox/`
- `.opencode/bridge/outbox/`
- `.opencode/bridge/status/`
- `.opencode/bridge/archive/`
- `.opencode/bridge/lock/`
- `.opencode/task-state/`

## Verification Checklist

- [x] DevKit `search_text` include filter fixed and tested
- [x] Live subagent orchestration tested with `explore` agent
- [x] Multi-phase repair workflow tested (FAIL → fix → PASS)
- [x] Crash recovery tested for 8 scenarios
- [x] Approval recovery (pending→expired, granted→singleUse) verified
- [x] Atomic write on Windows tested
- [x] All 24 unit tests passing
- [x] Build succeeds (`npm run build`)
- [x] LifeSteal mod compiles and tests pass
- [x] MCP server starts without errors

## Known Limitations

1. **ChatGPT Desktop ACP support**: Not officially supported; file-based handoff is the working mechanism
2. **Model quota**: Primary models may have monthly quota limits
3. **Manual OpenCode required**: OpenCode must be running for bridge to process tasks
4. **Windows atomic write**: Near-atomic via tmp→backup→rename; backup provides recovery

## Support

For issues or questions:
- Check existing Bridge logs in `.opencode/bridge/`
- Verify OpenCode is running with correct project path
- Ensure Node.js >= 20 is installed

---

**Built for LifeSteal Prompt Engine Phase 8**  
**Compatible with:** OpenCode v2.3.0+, Node.js 20+, ChatGPT Desktop (Windows)