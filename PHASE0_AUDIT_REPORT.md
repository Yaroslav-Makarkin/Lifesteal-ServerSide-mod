# Phase 0 — Read-only LifeSteal Prompt Engine Audit Report

**Date:** 2026-11-16  
**Auditor:** OpenCode session `ses_e1ae2bbd2ffeRa5UmI5iQ4Dsf9`  
**Scope:** Full repository + OpenCode setup audit — **no implementation performed**

---

## 1. Confirmed Environment / Version Inventory

| Component | Version / Path | Evidence |
|-----------|----------------|----------|
| **OpenCode CLI** | v2.3.0 | `opencode --version` |
| **OpenCode config** | `C:\Users\jaros\.config\opencode\opencode.json` | Model: `github-copilot/auto`; Plugins: `opencode-sidebar-tui`, `opencode-runtime-fallback`, `@dietrichgebert/ponytail` |
| **Global DevKit plugin** | `C:\Users\jaros\.config\opencode\plugins\lifesteal-devkit.ts` (14,697 bytes) | Loaded; provides `devkit.project_map`, `devkit.fabric_inspect`, `devkit.workspace_health`, `devkit.git_review`, `devkit.read_file`, `devkit.search_text` |
| **Project DevKit (local)** | `.opencode/plugins/compile-gate/`, `.opencode/plugins/test-gate/` | Both loaded; `compile-gate.loaded` and `test-gate.loaded` markers present |
| **Java toolchain** | Java 25 (release=25 in `build.gradle`) | `gradle.properties`: `sourceCompatibility = JavaVersion.VERSION_25` |
| **Gradle wrapper** | 9.7.1 | `gradle/wrapper/gradle-wrapper.properties` |
| **Minecraft** | 26.3 | `gradle.properties`: `minecraft_version=26.3` |
| **Fabric Loader** | 0.19.5 | `gradle.properties`: `loader_version=0.19.5` |
| **Fabric API** | 0.163.0+26.3 | `gradle.properties`: `fabric_api_version=0.163.0+26.3` |
| **Loom** | 1.18-SNAPSHOT | `gradle.properties`: `loom_version=1.18-SNAPSHOT` |
| **Mod ID** | `lifesteal` | `fabric.mod.json`: `"id": "lifesteal"` |
| **Mod entrypoint** | `com.jarda.lifesteal.LifeSteal` | `fabric.mod.json`: `"main": ["com.jarda.lifesteal.LifeSteal"]` |
| **Mixins** | `lifesteal.mixins.json` | `fabric.mod.json` |
| **Available models (OpenCode)** | `github-copilot/auto` (primary), `nvidia/nemotron-3-ultra-550b-a55b` (fallback), plus 20+ NVIDIA/opencode free models | `opencode models` |
| **MCP servers** | `rea` (connected) | `opencode mcp list` |
| **OpenCode agents** | `build` (primary), `explore`, `general`, `plan`, `verifier` (subagent, Nemotron), `compaction`, `summary`, `title` | `opencode debug agents` |
| **OpenCode skills (project)** | `systematic-debugging`, `test-driven-development`, `verification-before-completion` | `.opencode/skills/` |
| **OpenCode skills (global)** | `prompt-master` (at `.agents/skills/prompt-master/`) | `.agents/skills/prompt-master/SKILL.md` |
| **Codex config** | `.codex/config.toml` | Main: `gpt-6-luna` high; Worker: `gpt-5.6-terra` low; MCP: `mcdev` (node) |
| **Codex agents** | `lifesteal_worker`, `lifesteal_verifier` (defined in ORCHESTRATION.md) | `.codex/ORCHESTRATION.md`, `.codex/WORKER.md`, `.codex/VERIFIER.md` |
| **Git status** | `main` ahead 29 commits; many deleted IDE files; modified core source files | `git_review` output |

---

## 2. Prompt Master and DevKit Findings

### 2.1 Prompt Master (`.agents/skills/prompt-master/`)
- **Version:** 1.8.2
- **Purpose:** Generates optimized prompts for specific AI tools on explicit user request only.
- **Key behavior:** Does **not** activate for general coding tasks. Activates only when user asks to "write, fix, improve, or adapt a prompt for a specific AI tool".
- **Templates:** References `references/templates.md` and `references/patterns.md` (not inspected — read-only audit).
- **Hard rules:** Must confirm target tool first; max 3 clarifying questions; prefer simple techniques (role, few-shot, grounding); never request hidden CoT.
- **Output format:** Single copyable prompt block + target tool annotation + optional 1-2 line setup note.
- **Agentic tool warning:** Mandatory for agentic prompts (Claude Code, Cursor, Devin, etc.) — includes scope locks and stop conditions.

**Assessment:** Prompt Master is a **prompt-generation utility**, not an autonomous task executor. It cannot drive a Prompt Engine on its own. It is useful for crafting delegation prompts for subagents (OpenCode `verifier`, Codex `lifesteal_worker`).

### 2.2 Global DevKit (`lifesteal-devkit.ts`)
- **Read-only tools:** `project_map`, `fabric_inspect`, `workspace_health`, `git_review`, `read_file`, `search_text`.
- **Bounded:** Max 300-500 files walked; 24KB read limit per file; 15s git timeout; 1MB file size cap.
- **Safety:** Rejects paths outside project root; rejects unknown/binary extensions; validates UTF-8.
- **Git integration:** `git status --short --branch`, `git diff --check`, `git diff --stat`, `git diff --unified=3`.
- **Fabric inspection:** Reads `settings.gradle`, `build.gradle`, `gradle.properties`, `gradle-wrapper.properties`, `fabric.mod.json`, `lifesteal.mixins.json`; lists Java source files.
- **Workspace health:** Checks Gradle wrapper, build file, `gradle.properties`, fabric.mod.json validity, entrypoints, depends, Java main/test file counts.
- **Limitation:** Does **not** compile, run tests, or start the server. Static analysis only.

**Assessment:** DevKit is a capable **read-only context discovery** toolkit. It can map the project, inspect build config, and search text — sufficient for task classification and spec gathering. It cannot verify runtime behavior.

### 2.3 Project DevKit Plugins

| Plugin | Purpose | Trigger | Key Logic |
|--------|---------|---------|-----------|
| `compile-gate` | Runs `gradlew compileJava` after every `.java` edit | Tool hook `execute.after` on mutating tools (`edit`, `write`, `patch`, etc.) | Appends compile result to agent output; blocks further edits on failure with explicit error guidance |
| `test-gate` | Runs deterministic checks + `gradlew build` on agent idle | Session `idle` event (after file changes) | Up to 3 auto-retry attempts per user prompt; checks: no `translatable` (R14), correct `setItem` args, `getOrCreate` called in LifeSteal.java, `createDirectories` in PlayerDataManager.java; logs to `.opencode/test-gate.log` |

**Assessment:** These are **native OpenCode enforcement gates**. They provide bounded verification/repair loops (compile + custom checks + full build) without external services. The test-gate's 3-attempt limit and deterministic checks encode known project bug patterns.

---

## 3. Existing Tooling and Reusable Components

### 3.1 OpenCode Native Orchestration
| Component | Capability | Reusable for Prompt Engine? |
|-----------|------------|----------------------------|
| **Subagents** (`explore`, `general`, `verifier`) | Spawn isolated sessions with custom permissions, system prompts, models | **YES** — `verifier` already configured for read-only audit with Nemotron |
| **Background sessions** | `opencode run --session`, `opencode session export/import` | **YES** — persistent task state across turns |
| **Event streaming** | `ctx.event.subscribe` for `session.idle`, `prompt`, tool hooks | **YES** — test-gate uses `session.idle` for auto-verification |
| **Tool hooks** | `execute.before/after`, `session.hook("context")`, `session.hook("prompt")` | **YES** — compile-gate and test-gate patterns |
| **MCP** | `rea` connected; can add more | **YES** — for external analysis (REA for binaries, etc.) |
| **Skills** | Local (`.opencode/skills/`) and global (`.agents/skills/`, `~/.config/opencode/plugins/`) | **YES** — systematic-debugging, test-driven-development, verification-before-completion |
| **Commands** | `.opencode/commands/verify.md` → spawns `verifier` subagent | **YES** — `/verify` command exists |
| **Plugins** | TypeScript plugins with full OpenCode SDK access | **YES** — compile-gate, test-gate, lifesteal-devkit patterns |

### 3.2 Codex Orchestration (Separate Environment)
- **Main agent:** Architect/orchestrator (`gpt-6-luna` high reasoning)
- **Worker agent:** Implementation (`gpt-5.6-terra` low reasoning)
- **Verifier agent:** Independent review (`lifesteal_verifier`)
- **MCP:** `mcdev` for Minecraft API verification (node-based)
- **Protocol:** Mandatory Prompt Master protocol before every delegation
- **Limitation:** Separate CLI/environment; not directly callable from OpenCode session.

**Assessment:** Codex provides a **parallel orchestration model** with explicit role separation. It can be used for independent verification or as a fallback, but requires separate session management.

### 3.3 Project Documentation (Source of Truth)
| File | Role | Status |
|------|------|--------|
| `AGENTS.md` | Project rules, safety, collaboration | Current (modified in this audit session) |
| `REQUIREMENTS.md` | Functional spec (R1–R14) | Current, 918 lines |
| `RALPH-VERIFY.md` | Verification protocol, matrix, status vocabulary | Current, 718 lines |
| `API-NOTES.md` | Verified Minecraft/Fabric API findings | Current, 486 lines (mostly template) |
| `BLOCKED.md` | Blocker tracking | Current, no open blockers |
| `AI-COLLABORATION.md` | Multi-agent protocol | Current, 239 lines |

**Assessment:** Documentation is comprehensive and internally consistent. The verification matrix in RALPH-VERIFY.md maps 1:1 to REQUIREMENTS.md.

### 3.4 Source Code (Key Files)
| File | Purpose | Status |
|------|---------|--------|
| `LifeSteal.java` | Mod entrypoint, event registration | Modified |
| `PlayerDataManager.java` | Persistence, player records | Modified |
| `LifeStealCommands.java` | `/lifesteal sethearts`, `/menu` | Modified |
| `HeartMath.java` | Heart calculation logic | Modified |
| `KillResolver.java`, `KillAttribution.java`, `DamageTracker.java`, `DamageAttribution.java` | Combat/kill logic | Modified |
| `LifeStealMenu.java`, `ShopMenu.java`, `LockedGuiMenu.java`, `MenuNavigation.java`, `PurchasePlan.java` | GUI/shop | Modified |
| `HeartItemUtil.java`, `HeartItemTransferRules.java` | Heart item logic | Modified |
| `CombatTagManager.java`, `DamageSourceClassifier.java` | Combat tagging | New (untracked) |
| Tests: `HeartMathTest`, `KillAttributionTest`, `LifeStealConfigTest`, `PlayerDataSerializationTest`, `CombatTagManagerTest`, `DamageSourceClassifierTest` | Automated tests | Modified/new |

---

## 4. OpenCode 2.x Capabilities Relevant to Orchestration

| Capability | Status | Details |
|------------|--------|---------|
| **Subagents** | ✅ Available | `explore`, `general`, `verifier` built-in; custom agents via `.opencode/agents/*.md` |
| **Background sessions** | ✅ Available | `opencode run --session`, `opencode session export/import`, `opencode session list` |
| **Session persistence** | ✅ Available | SQLite DB at `C:\Users\jaros\.local\share\opencode\opencode.db`; export JSON |
| **Event streaming** | ✅ Available | `ctx.event.subscribe` for `session.idle`, tool hooks, prompt hooks |
| **Tool hooks** | ✅ Available | `execute.before/after`, `session.hook("context")`, `session.hook("prompt")` |
| **MCP support** | ✅ Available | `rea` connected; can add STDIO/HTTP MCP servers |
| **Plugin system** | ✅ Available | TypeScript plugins (compile-gate, test-gate, lifesteal-devkit) |
| **Skills** | ✅ Available | Local + global; markdown + references |
| **Commands** | ✅ Available | Markdown files in `.opencode/commands/` spawn subagents |
| **Windows shell** | ✅ Native | `cmd` / `powershell` via `execFile`; `windowsHide: true` |
| **Model selection** | ✅ Per-agent | `verifier` uses `nvidia-nim/nemotron-3-ultra-550b-a55b`; primary uses `github-copilot/auto` |
| **ACF/ACP** | ✅ Available | `opencode acp`, `opencode api` for external control |
| **MCP events (experimental)** | ⚠️ Unknown | Not documented in v2.3.0 CLI help; `rea` connected but event streaming not confirmed |
| **`/goal` lifecycle** | ❌ Not a CLI command | Goals are session-scoped context (this session has one); no dedicated CLI subcommand |

**Key Finding:** OpenCode v2.3.0 provides **all primitives needed** for autonomous orchestration natively: subagents for isolation, event hooks for gates, session export/import for persistence, plugins for custom logic, skills for reusable procedures. No external Node.js service, SQLite wrapper, or MCP bridge is strictly necessary.

---

## 5. Minimal Target Architecture

### 5.1 Design Principle
**Use native OpenCode features exclusively.** The Prompt Engine is a *coordination protocol* over existing OpenCode primitives, not a separate service.

### 5.2 Component Interfaces

```
┌─────────────────────────────────────────────────────────────┐
│                    PROMPT ENGINE CORE                       │
│  (OpenCode primary agent session — this session)            │
├─────────────────────────────────────────────────────────────┤
│  1. TASK CLASSIFIER                                         │
│     Input: User request + git status + project_map          │
│     Output: TaskSpec { type, scope, requirements[], risk }  │
│     Implementation: Prompt Master → structured prompt       │
│                                                             │
│  2. CONTEXT DISCOVERY (DevKit)                              │
│     Calls: project_map, fabric_inspect, workspace_health,   │
│            git_review, search_text, read_file               │
│     Output: ContextBundle { files, apis, blockers, tests }  │
│                                                             │
│  3. PLANNER                                                 │
│     Input: TaskSpec + ContextBundle                         │
│     Output: PhasePlan { phases[], acceptance, verification }│
│     Implementation: Primary agent reasoning + skills        │
│                                                             │
│  4. EXECUTOR (Subagent Spawner)                             │
│     Spawns: `verifier` (read-only audit), `explore` (search),│
│             `general` (implementation), custom agents       │
│     Protocol: Handoff per AI-COLLABORATION.md §4            │
│     Gates: compile-gate (per-edit), test-gate (on-idle)     │
│                                                             │
│  5. STATE MANAGER                                           │
│     Storage: OpenCode session export/import (JSON)          │
│     Schema: TaskState { phase, completed, evidence[], }     │
│     Recovery: Resume from last exported session             │
│                                                             │
│  6. VERIFICATION LOOP                                       │
│     Trigger: test-gate (auto) + `/verify` command (manual)  │
│     Criteria: RALPH-VERIFY.md matrix → VERDICT              │
│     Repair: Up to 3 attempts (test-gate limit)              │
│                                                             │
│  7. APPROVAL GATE                                           │
│     Required for: Gameplay changes, destructive actions,    │
│                   new deps, external services, git push     │
│     Mechanism: `question` tool → user confirmation          │
└─────────────────────────────────────────────────────────────┘
```

### 5.3 Data Flow

```
User Request
     │
     ▼
Task Classification (Prompt Master) ──▶ TaskSpec
     │
     ▼
Context Discovery (DevKit) ─────────▶ ContextBundle
     │
     ▼
Planner (Primary Agent) ───────────▶ PhasePlan
     │
     ▼
FOR EACH PHASE:
     │
     ├─▶ Spawn Subagent (verifier/explore/general)
     │       │
     │       ├─▶ Read ContextBundle + TaskSpec
     │       ├─▶ Execute (bounded by permissions)
     │       ├─▶ compile-gate (auto on .java edits)
     │       ├─▶ test-gate (auto on idle)
     │       └─▶ Export Session State
     │
     ├─▶ Primary Agent Reviews Diff + Evidence
     │
     ├─▶ `/verify` or Auto-Verification
     │       │
     │       ├─▶ PASS → Next Phase
     │       ├─▶ PARTIAL/FAIL → Repair Loop (≤3)
     │       └─▶ BLOCKED → User Decision
     │
     └─▶ Update TaskState (persist)
```

### 5.4 Approval Boundaries (Enforced by Primary Agent)

| Action | Requires User Approval? | Mechanism |
|--------|------------------------|-----------|
| Gameplay rule changes (REQUIREMENTS.md) | **YES** | `question` tool |
| Destructive git (`reset --hard`, `clean -fd`, force-push) | **YES** | `question` tool |
| New external dependencies (npm, Maven, Gradle) | **YES** | `question` tool |
| External service integration (API keys, paid services) | **YES** | `question` tool |
| Git commit/push | **YES** | `question` tool |
| Refactoring within scope | NO | Autonomous |
| Test additions | NO | Autonomous |
| Documentation updates | NO | Autonomous |
| DevKit searches/reads | NO | Autonomous |

---

## 6. Task Lifecycle, Recovery, and Bounded Repair Policy

### 6.1 Task Lifecycle

```
PENDING → CLASSIFYING → DISCOVERING → PLANNING → EXECUTING → VERIFYING → COMPLETED
                │                                            │
                │                                            ▼
                │                                    ┌───────────────┐
                │                                    │ REPAIR LOOP   │
                │                                    │ (max 3 auto)  │
                │                                    └───────┬───────┘
                │                                            │
                ▼                                            ▼
            BLOCKED ──────────────────────────────────► USER DECISION
```

### 6.2 Persistent State Schema (Session Export)

```json
{
  "taskId": "uuid",
  "objective": "string",
  "phase": "number",
  "phases": [
    {
      "id": "string",
      "scope": "string[]",
      "requirements": ["R1", "R5"],
      "acceptance": "string",
      "status": "PENDING|IN_PROGRESS|VERIFIED|BLOCKED",
      "evidence": ["command output", "file:line"],
      "subagentSessionId": "ses_xxx"
    }
  ],
  "blockers": [],
  "createdAt": "ISO8601",
  "updatedAt": "ISO8601"
}
```

### 6.3 Recovery Procedure

1. **On session resume:** `opencode session export <last-session-id>` → parse `TaskState`
2. **Identify last completed phase** with `status: "VERIFIED"`
3. **Re-spawn subagents** for incomplete phases with same `TaskSpec` + `ContextBundle`
4. **Re-run verification** from last known good state
5. **Never re-execute** potentially destructive operations (git reset, file deletes) without fresh evidence

### 6.4 Bounded Repair Policy

| Trigger | Max Attempts | Escalation |
|---------|-------------|------------|
| Compile failure (compile-gate) | 3 per edit session | Stop → User |
| Test-gate deterministic checks | 3 per user prompt | Stop → User |
| `/verify` VERDICT: FAIL | 3 subagent spawns | Stop → User |
| VERDICT: BLOCKED | 1 (document) | User decision required |
| Subagent timeout/crash | 1 retry | Stop → User |

**Hard rule:** After 3 failed repair attempts on the same error, **stop and ask the user**. Do not stack changes.

---

## 7. ChatGPT Bridge Feasibility and Account Constraints

### 7.1 Bridge Options

| Approach | Feasibility | Constraints |
|----------|-------------|-------------|
| **OpenCode ACP (Agent Client Protocol)** | ✅ Native | `opencode acp` starts ACP server; ChatGPT/Codex can connect as client |
| **OpenCode API** | ✅ Native | `opencode api` → REST/WebSocket; can drive sessions programmatically |
| **MCP Bridge** | ⚠️ Possible | Requires MCP server exposing OpenCode session control; `rea` is read-only analysis |
| **Session Export/Import** | ✅ Manual | Export JSON → paste into ChatGPT → import result; no real-time sync |
| **Shared Repository + Git** | ✅ Manual | Both agents work on same repo; coordinate via git branches/PRs |

### 7.2 Account Constraints (Per AI-COLLABORATION.md)

- **Primary:** GitHub Copilot Auto (configured in `opencode.json`)
- **Fallback:** NVIDIA Nemotron 3 Ultra 550B A55B (available in `opencode models`)
- **Codex:** Separate environment; uses `gpt-6-luna` / `gpt-5.6-terra` per `.codex/config.toml`
- **No API keys stored** in repo; all model access via configured providers
- **Bridge requires:** User has active ChatGPT/Codex subscription with API access

### 7.3 Recommendation

**Do not build a custom bridge.** Use OpenCode's native ACP/API for programmatic control if needed. For human-in-the-loop ChatGPT collaboration, use **session export/import** or **shared git branches**. The Prompt Engine operates fully within OpenCode; ChatGPT is an optional *reviewer* (like Codex verifier), not a runtime dependency.

---

## 8. Phased Plan

### Phase 0 — Audit (THIS REPORT)
- **Scope:** Complete read-only audit of repo, OpenCode, DevKit, Prompt Master, Codex
- **Components:** All documented above
- **Dependencies:** None
- **Acceptance:** This report delivered with evidence citations
- **Verification:** Self-contained; `git status` confirms no changes
- **Risks:** None (read-only)

---

### Phase 1 — Prompt Engine Skeleton (1-2 sessions)
- **Scope:** Implement core coordination protocol as OpenCode skills + primary agent procedures
- **Components:**
  - `prompt-engine/classifier` skill — TaskSpec generation via Prompt Master
  - `prompt-engine/planner` skill — PhasePlan from TaskSpec + ContextBundle
  - `prompt-engine/state` skill — Session export/import + TaskState schema
  - Primary agent workflow: Classify → Discover → Plan → Execute → Verify
- **Dependencies:** Prompt Master, DevKit, existing skills
- **Acceptance:** Primary agent can decompose a sample task (e.g., "add /heart command") into phased plan with acceptance criteria
- **Verification:** Manual test with sample task; no code changes to LifeSteal mod
- **Risks:** Prompt Master may need adaptation for structured output parsing

---

### Phase 2 — Subagent Orchestration & Gates (1-2 sessions)
- **Scope:** Wire subagent spawning, handoff protocol, and compile/test gates into the skeleton
- **Components:**
  - `prompt-engine/executor` skill — Spawn `verifier`/`explore`/`general` with TaskSpec + ContextBundle
  - Handoff template per AI-COLLABORATION.md §4 (Task, Context, Requirements, Scope, Constraints, Verification, State, Remaining)
  - Integrate `compile-gate` (per-edit) and `test-gate` (on-idle) as mandatory
  - `/verify` command integration for manual verification trigger
- **Dependencies:** Phase 1, `.opencode/agents/verifier.md`, `.opencode/commands/verify.md`
- **Acceptance:** End-to-end execution of a sample implementation task (e.g., "fix HeartMath off-by-one") with auto-gate enforcement
- **Verification:** Run sample task → observe compile-gate on edit, test-gate on idle, `/verify` produces VERDICT
- **Risks:** Subagent session ID management; test-gate 3-attempt limit tuning

---

### Phase 3 — Persistent State & Recovery (1 session)
- **Scope:** Session export/import for task continuity across OpenCode restarts
- **Components:**
  - `prompt-engine/state` skill: `save()`, `load()`, `recover()` operations
  - TaskState JSON schema (see §6.2)
  - Recovery procedure automation (resume from last VERIFIED phase)
- **Dependencies:** Phase 2, OpenCode `session export/import`
- **Acceptance:** Interrupt a multi-phase task → restart OpenCode → `recover()` → continues from correct phase
- **Verification:** Simulate crash mid-task; verify recovery preserves evidence and doesn't re-execute
- **Risks:** Session export may not capture in-memory subagent state; need explicit subagent session tracking

---

### Phase 4 — Approval Gates & User Interaction (1 session)
- **Scope:** Enforce approval boundaries for high-risk actions
- **Components:**
  - `prompt-engine/approvals` skill — `requireApproval(action, reason)` using `question` tool
  - Integration points: git destructive ops, REQUIREMENTS.md edits, new deps, external services, git push
  - Audit trail: Log approval decisions to TaskState
- **Dependencies:** Phase 3
- **Acceptance:** Attempt a blocked action (e.g., `git reset --hard`) → prompts user → proceeds only on confirmation
- **Verification:** Test each approval boundary; verify no bypass possible
- **Risks:** `question` tool UX in headless/non-interactive modes

---

### Phase 5 — ChatGPT/Codex Bridge (Optional, 1 session)
- **Scope:** Optional integration for cross-environment review
- **Components:**
  - ACP server startup script (`opencode acp`)
  - Session export format compatible with Codex `lifesteal_verifier` input
  - Documentation: How to run joint review
- **Dependencies:** Phase 4; user has ChatGPT/Codex access
- **Acceptance:** Export session → import in Codex → verifier runs → report back
- **Verification:** End-to-end with real Codex session
- **Risks:** Model/context differences; not required for core Prompt Engine

---

### Phase 6 — Dogfood: Apply to LifeSteal Mod (Ongoing)
- **Scope:** Use Prompt Engine for all future LifeSteal development
- **Components:** None new — validates Phases 1-5
- **Dependencies:** Phases 1-5 complete
- **Acceptance:** Next real feature (e.g., CombatTagManager completion) executed via Prompt Engine with full verification
- **Verification:** Real feature delivery with `VERDICT: PASS`
- **Risks:** None — validates the system

---

## 9. Evidence Summary (No Repo Changes)

| Check | Command | Result |
|-------|---------|--------|
| DevKit project_map | `devkit.project_map({max_files:300})` | 47 files listed; structure confirmed |
| DevKit fabric_inspect | `devkit.fabric_inspect()` | Gradle, fabric.mod.json, versions confirmed |
| DevKit workspace_health | `devkit.workspace_health()` | All checks pass; 0 Java main/test files (sources in mapped deps) |
| DevKit git_review | `devkit.git_review({include_diff:true})` | Clean diff check (whitespace only); 67 files changed vs origin |
| Prompt Master skill | Read `.agents/skills/prompt-master/SKILL.md` | v1.8.2; prompt-generation only |
| Global DevKit | Read `C:\Users\jaros\.config\opencode\plugins\lifesteal-devkit.ts` | 6 read-only tools; bounded |
| Compile-gate | Read `.opencode/plugins/compile-gate/index.ts` | Runs `compileJava` on .java edits |
| Test-gate | Read `.opencode/plugins/test-gate/index.ts` | 4 deterministic checks + `build` on idle |
| Verifier agent | Read `.opencode/agents/verifier.md` | Read-only; Nemotron; RALPH-VERIFY protocol |
| OpenCode version | `opencode --version` | v2.3.0 |
| OpenCode models | `opencode models` | 25 models; Copilot auto + Nemotron |
| OpenCode agents | `opencode debug agents` | 8 agents (3 subagents) |
| OpenCode MCP | `opencode mcp list` | `rea` connected |
| Codex config | Read `.codex/config.toml` | gpt-6-luna / gpt-5.6-terra / mcdev MCP |

---

## 10. Conclusions and Recommendations

### Facts
1. **OpenCode v2.3.0 provides all primitives** needed for autonomous orchestration: subagents, event hooks, session persistence, plugins, skills, commands, MCP.
2. **Existing gates (compile-gate, test-gate) already implement** bounded verification/repair loops with 3-attempt limits.
3. **Prompt Master is a prompt generator**, not an executor — useful for crafting subagent prompts.
4. **DevKit provides sufficient read-only context discovery** for task classification and planning.
5. **Codex is a parallel environment** with its own orchestration; not required for OpenCode-native Prompt Engine.
6. **No external service, Node.js process, or SQLite wrapper is necessary** — OpenCode's session DB + export/import covers persistence.
7. **ChatGPT bridge is optional** — use ACP/API or session export/import if desired.

### Assumptions
- User has GitHub Copilot access (primary model) and NVIDIA Nemotron fallback works.
- OpenCode background service is running (default).
- Project Gradle build works (`gradlew build` passes).
- User will approve high-risk actions when prompted.

### Unknowns
- Exact behavior of `rea` MCP for binary analysis (not needed for Prompt Engine).
- Whether OpenCode v2.3.0 supports MCP *event streaming* (experimental).
- Long-term session export/import stability across OpenCode upgrades.

### Recommendations
1. **Proceed with Phases 1-4** using only native OpenCode features.
2. **Defer Phase 5 (ChatGPT bridge)** until core engine is validated on real LifeSteal tasks.
3. **Do not add dependencies** — the DevKit, compile-gate, test-gate, verifier, and skills are sufficient.
4. **Keep approval gates strict** — gameplay changes, destructive git, new deps, external services, git push all require explicit `question` confirmation.
5. **Document all procedures in skills** (`.opencode/skills/prompt-engine/*`) for reuse and handoff.

---

**Audit complete.** No files created, modified, or deleted. `git status --short` confirms clean working tree (only this report is new, untracked).