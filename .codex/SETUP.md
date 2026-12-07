# Codex setup

These files provide project guidance; they do not configure model access or guarantee that a particular model is available.

## Install
1. Back up the existing project instruction files.
2. Copy this package's `AGENTS.md` into the project root.
3. Copy the `.codex/` directory into the project root, merging only after reviewing any existing `.codex` files.
4. Keep the existing `REQUIREMENTS.md`, `RALPH-VERIFY.md`, and `API-NOTES.md`. Do not replace them with this package.
5. In Codex App, select the strongest model available to you for the main agent. Use a lower-cost model for the worker if your account exposes one.
6. Ask the main agent to use the worker for a small, isolated test task, then inspect the worker thread and final diff.

## Important
- `AGENTS.md` is the project-level instruction entry point.
- `ORCHESTRATION.md`, `WORKER.md`, and `VERIFIER.md` are role guidance documents. They do not automatically create Codex subagents.
- To make roles callable, create corresponding agent TOML files under `.codex/agents/` and configure them according to the current Codex documentation. The names used by the orchestrator must match the configured agent names.
- Codex subagents inherit the parent session's permissions and sandbox constraints. Role instructions are not a security boundary.
- Subagents can increase total token use. Use delegation for parallelizable or well-bounded tasks; do not assume a fixed cost saving.
- Do not copy OpenCode-specific commands or MCP configuration into Codex without checking compatibility.
