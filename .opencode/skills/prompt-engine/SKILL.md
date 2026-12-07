---
name: prompt-engine
description: LifeSteal Prompt Engine — autonomous task coordination protocol built on native OpenCode primitives. Orchestrates classification, planning, execution, state, approvals, and external bridges. Use for any non-trivial task to engage the full engine.
---

# LifeSteal Prompt Engine (Phase 5 — ChatGPT Bridge)

This is the main entry point for the Prompt Engine. It coordinates six sub-skills:

1. **`prompt-engine/classifier`** — Task classification into standard types
2. **`prompt-engine/planner`** — PhasePlan from TaskSpec + ContextBundle
3. **`prompt-engine/state`** — TaskState persistence, save/load/recover, handoff protocol
4. **`prompt-engine/approvals`** — Autonomy boundaries, approval enforcement, audit trails
5. **`prompt-engine/executor`** — Subagent orchestration, gate integration, bounded repair loops, approval enforcement
6. **`prompt-engine/bridge`** — ChatGPT ↔ OpenCode bridge via file-based handoff protocol

## Engine Workflow (Phase 4 — Approval Enforcement)

```
User Request
     │
     ▼
┌──────────────────────────────────────┐
│  CLASSIFIER (prompt-engine/classifier)│
│  Input: User request + git status    │
│  Output: TaskSpec { type, scope,     │
│           requirements[], risk }     │
└──────────────────────────────────────┘
     │
     ▼
┌──────────────────────────────────────┐
│  CONTEXT DISCOVERY (DevKit)          │
│  Calls: project_map, fabric_inspect, │
│         workspace_health, git_review,│
│         search_text, read_file       │
│  Output: ContextBundle               │
└──────────────────────────────────────┘
     │
     ▼
┌──────────────────────────────────────┐
│  PLANNER (prompt-engine/planner)     │
│  Input: TaskSpec + ContextBundle     │
│  Output: PhasePlan { phases[],       │
│           acceptance, verification } │
└──────────────────────────────────────┘
     │
     ▼
┌──────────────────────────────────────┐
│  EXECUTOR (prompt-engine/executor)   │
│  For each phase in PhasePlan:        │
│  1. Check dependencies (prev VERIFIED)│
│  2. checkPhaseApprovals() → requireApproval()│
│     • Phase transitions (HIGH risk)  │
│     • Subagent spawns (HIGH risk)    │
│     • File modifications (MEDIUM)    │
│     • Git operations, REQUIREMENTS.md│
│  3. Build handoff with approvalsRequired│
│  4. save(state, "phase_start")       │
│  5. Spawn via OpenCode subagent tool │
│  6. compile-gate triggers on .java   │
│  7. test-gate triggers on idle       │
│  8. save(state, "subagent_return")   │
│  9. Handle subagent requiresApproval │
│ 10. Invoke `/verify <req IDs>`       │
│ 11. save(state, "verification_complete")│
│ 12. On PASS → VERIFIED, save state   │
│ 13. On FAIL → bounded repair (max 3) │
│     save(state, "repair_attempt")    │
│ 14. On BLOCKED → stop, report        │
└──────────────────────────────────────┘
     │
     ▼
┌──────────────────────────────────────┐
│  STATE PERSISTENCE (prompt-engine/   │
│  state)                              │
│  Atomic save() at 8 checkpoints      │
│  load() with backup fallback         │
│  recover() with interruption classify│
│  Repair counters persist across rest │
│  Approvals: expire pending, mark used│
└──────────────────────────────────────┘
```

## Quick Start

For any non-trivial task, the primary agent should:

```markdown
1. Load `prompt-engine` skill (this file)
2. Load `prompt-engine/classifier` → produce TaskSpec
3. Run DevKit tools → build ContextBundle
4. Load `prompt-engine/planner` → produce PhasePlan
5. Load `prompt-engine/approvals` → check approval gates
6. Load `prompt-engine/state` → create initial TaskState
7. Begin Phase 1 execution
```

## Integration with Existing Infrastructure

| Component | Role in Engine |
|-----------|----------------|
| **OpenCode Subagents** | `lifesteal-orchestrator` (primary coordinator), `architect`, `implementer` (sole source editor), `reviewer`, `qa-engineer`, `verifier` (read-only audit), `explore` (search) |
| **compile-gate plugin** | Auto-compile after every `.java` edit (triggers in subagent sessions) |
| **test-gate plugin** | Auto-build + deterministic checks on idle (max 3 attempts per prompt) |
| **`/verify` command** | Spawns `verifier` subagent for manual verification at phase boundaries |
| **DevKit tools** | Read-only context discovery (`project_map`, `fabric_inspect`, etc.) |
| **Prompt Master** | Crafts structured prompts for subagent handoffs |
| **Session export/import** | Persistent TaskState across restarts (native OpenCode) |
| **AI-COLLABORATION.md** | Handoff protocol (§4) and multi-agent rules |
| **`subagent` tool** | Native OpenCode mechanism to spawn typed agents with scoped permissions |
| **`opencode session export/import`** | Atomic state persistence with backup fallback (Phase 3) |
| **TaskState schema v1** | Versioned JSON with repairAttempts, checkpoint metadata (Phase 3) |
| **`question` tool** | User approval for protected actions (Phase 4) |
| **Approval audit trail** | TaskState.approvals[] with full decision history (Phase 4) |

## Phase 1 Scope (Skeleton)

✅ **Implemented in Phase 1:**
- Task classification system with 6 types + multi-label support
- Planning format with phases, acceptance criteria, verification plan
- TaskState schema with session export/import persistence
- Handoff protocol aligned with AI-COLLABORATION.md §4
- Autonomy policy with approval matrix and question tool integration
- Risk-based escalation (LOW/MEDIUM/HIGH)
- Evidence standards (verifiable file:line, command output, VERDICT)

## Phase 2 Scope (Orchestration)

✅ **Implemented in Phase 2:**
- **`prompt-engine/executor`** skill for subagent spawning with structured handoffs
- Subagent selection matrix (explore/general/verifier per phase type)
- Handoff construction per AI-COLLABORATION.md §4 (7 required sections)
- Execution algorithm with dependency checking, approval gates, state updates
- **compile-gate integration** — automatic per-edit in subagent sessions
- **test-gate integration** — automatic on-idle with 3-attempt bounded repair
- **`/verify` command integration** — manual verification at phase boundaries
- Bounded repair loops (max 3 attempts per phase, counter never resets)
- Phase transition rules (PASS→next, FAIL→repair, BLOCKED→stop)
- State persistence after each phase via session export

## Phase 3 Scope (Persistence & Recovery)

✅ **Implemented in Phase 3:**
- **TaskState schema v1** — schemaVersion, phasePlan, repairAttempts, checkpoint metadata
- **Atomic save()** — temp file + backup + schema validation (8 checkpoints)
- **load() with backup fallback** — schema validation, schemaVersion check
- **recover()** — interruption classification, safe fallback for uncertain subagent state
- **Checkpoint boundaries** — task_init, planning_complete, phase_start, subagent_spawn, subagent_return, verification_complete, repair_attempt, task_complete
- **Repair counter persistence** — survives restarts, never resets
- **Workspace reconciliation** — detects changes from interrupted subagents
- **Corruption handling** — backup fallback, explicit error reporting

## Phase 4 Scope (Approval Enforcement)

✅ **Implemented in Phase 4:**
- **Centralized `requireApproval()` API** — checks autonomy matrix, risk escalation, existing approvals
- **Approval enforcement in executor** — `checkPhaseApprovals()` before each phase and subagent spawn
- **Subagent approval enforcement** — handoff includes `approvalsRequired`, subagent reports `requiresApproval`
- **Approval audit trail** — TaskState.approvals[] with full schema (id, category, status, timestamps, scope)
- **Risk-based escalation** — LOW/MEDIUM/HIGH risk adjusts approval requirements automatically
- **Approval recovery handling** — pending approvals expire on restart, granted marked single-use
- **Question tool integration** — structured prompts with Approve/Deny/Modify options

🚫 **NOT in Phase 4 (deferred to later phases):**
- External bridges (ChatGPT/Codex ACP/API) (Phase 5 — optional)
- New orchestration service (never — using native OpenCode)

## Verification of Phase 1, 2, 3 & 4

To verify the Prompt Engine is complete and consistent:

1. **All five sub-skills exist** in `.opencode/skills/prompt-engine/{classifier,planner,state,approvals,executor}/SKILL.md`
2. **Each skill follows conventions**: name, description, structured markdown, examples
3. **No duplicate functionality** with existing skills (systematic-debugging, test-driven-development, verification-before-completion, prompt-master)
4. **Cross-references work**: classifier → planner → state → approvals → executor
5. **AGENTS.md compliance**: No destructive ops, preserves user changes, follows safety rules
6. **RALPH-VERIFY.md alignment**: Verification plan references matrix and VERDICT vocabulary
7. **Executor integrates native OpenCode**: subagent tool, compile-gate, test-gate, /verify command
8. **Bounded repair enforced**: max 3 attempts tracked in TaskState, never resets
9. **Persistence operations implemented**: save(), load(), recover() with schema validation
10. **Atomic writes with backup**: temp file → validate → backup → rename
11. **Recovery handles all interruption types**: clean, subagent crash, verification crash, repair crash, corruption
12. **Repair counters persist across restarts**: stored in TaskState, never reset by session change
13. **Approval enforcement implemented**: requireApproval() checks matrix, risk, existing approvals
14. **Subagent approval enforcement**: handoff includes approvalsRequired, subagent reports requiresApproval
15. **Approval audit trail**: TaskState.approvals[] with full schema and status tracking
16. **Risk-based escalation works**: LOW/MEDIUM/HIGH adjust approval requirements
17. **Approval recovery safe**: pending expire on restart, granted marked single-use

## Usage Example

```
User: "Add a /heart command to check own hearts"

Primary Agent:
1. Load prompt-engine/classifier
   → TaskSpec: primaryType=new-feature, requirementIds=[R11], risk=MEDIUM
2. Run DevKit tools → ContextBundle
3. Load prompt-engine/planner
   → PhasePlan: 4 phases (Design → Implement Command → Test → Verify)
4. Load prompt-engine/approvals
   → Risk=MEDIUM → file modifications need question confirmation
5. Load prompt-engine/state
   → Create TaskState, save via session export
6. Present PhasePlan to user for approval (risk=MEDIUM)
7. On approval: Begin Phase 1 with subagent handoff
```

## Files Created in Phase 1, 2, 3 & 4

```
.opencode/skills/prompt-engine/
├── SKILL.md                    (this file — main entry point)
├── classifier/SKILL.md         (Task Classifier)
├── planner/SKILL.md            (Task Planner)
├── state/SKILL.md              (Task State, Persistence & Handoff Protocol)
├── approvals/SKILL.md          (Autonomy Policy & Approval Enforcement)
└── executor/SKILL.md           (Subagent Orchestration, Gates & Approval Enforcement)
```

## Next Steps (Phase 5)

Phase 5 will add optional external bridges:
- ChatGPT/Codex ACP/API integration for cross-environment review
- Session export format compatible with Codex `lifesteal_verifier` input
- Documentation: How to run joint review

---

**Phase 4 Status:** Approval Enforcement complete. Centralized requireApproval() API, executor integration with checkPhaseApprovals(), subagent enforcement via handoff, approval audit trail in TaskState, risk-based escalation, and recovery-safe approval handling. Ready for validation and user authorization to proceed to Phase 5.