
# LifeSteal SMP

A server-side Minecraft LifeSteal mod built with Fabric.

The mod manages player hearts, kill rewards, heart items, statistics, an admin command, and an in-game menu with a small shop and kit system.

## Project status

The project is under active development.

The intended behavior is defined in [`REQUIREMENTS.md`](REQUIREMENTS.md). Do not assume that a feature is complete just because it is described there. Check the implementation and verification evidence before making that claim.

## Core principles

- **Server-side operation:** Players should be able to join with an unmodified vanilla client.
- **Persistent player data:** Heart counts and player statistics are stored in the server world.
- **Configurable gameplay:** Relevant gameplay values are controlled by the mod configuration.
- **Safe inventory handling:** Purchases and GUI interactions must not consume, duplicate, move, or delete unrelated items.
- **Verified API usage:** Minecraft and Fabric API calls must be checked against the actual project version.
- **Evidence-based completion:** A successful build alone does not prove that every gameplay requirement works.

## Technical environment

The versions below reflect the current project configuration. If the Gradle configuration changes, update this section accordingly.

| Component | Version |
|---|---|
| Minecraft | 26.3 |
| Fabric Loader | 0.19.5 |
| Fabric API | 0.163.0+26.3 |
| Java target | 25 |
| Fabric Loom | 1.18-SNAPSHOT |
| Mod ID | `lifesteal` |
| Main entrypoint | `com.jarda.lifesteal.LifeSteal` |

## Build and test

Run these commands from the project root in PowerShell:

```powershell
.\gradlew.bat build
```

Run the automated tests:

```powershell
.\gradlew.bat test
```

Start the development server:

```powershell
.\gradlew.bat runServer
```

A successful build confirms compilation and configured build tasks. It does not replace runtime checks or in-game testing.

## Documentation map

| File | Purpose |
|---|---|
| `AGENTS.md` | Shared instructions for AI coding agents |
| `AI-COLLABORATION.md` | Collaboration rules and model responsibilities |
| `REQUIREMENTS.md` | Authoritative functional requirements |
| `RALPH-VERIFY.md` | Full verification procedure and completion criteria |
| `API-NOTES.md` | Minecraft and Fabric API findings verified for this project |
| `BLOCKED.md` | Unresolved blockers and their supporting evidence |

### Agent-specific documentation

- `.codex/` contains Codex workflow instructions.
- `.opencode/` contains OpenCode agents, commands, and project-specific tooling.
- `.agents/skills/` contains reusable agent skills.

These files supplement the shared rules. They must not contradict `AGENTS.md` or `REQUIREMENTS.md`.

## Development rules

Before changing code, an agent must:

1. Read `AGENTS.md`.
2. Read `REQUIREMENTS.md` and the relevant verification instructions.
3. Inspect the current implementation and working-tree changes.
4. Identify the smallest set of files needed for the task.
5. Verify unfamiliar Minecraft and Fabric API signatures instead of guessing.

After changing code, the agent must:

1. Run the relevant compilation and test commands.
2. Inspect the resulting diff.
3. Check that unrelated files and user changes remain untouched.
4. Report exactly what was changed and what was actually verified.
5. Clearly list anything that still requires manual testing.

## Important

- Do not silently change functional requirements.
- Do not introduce client-side dependencies or require a custom client installation.
- Do not add unrelated features or perform broad refactors without authorization.
- Do not claim that a test passed unless it was actually executed and its result was inspected.
- Do not treat comments, documentation, or another agent's claims as proof of implementation.
