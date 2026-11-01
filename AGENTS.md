# LifeSteal rewrite

## Project

Fabric mod for Minecraft 26.3. Server-side rewrite of LifeSteal (Java, Gradle).
Vanilla clients must be able to join with no mod and no required resource pack.

## Hard limits

* Server-side only. No client entrypoint, no client mixins, no custom registered items/blocks/entities.
* A "custom item" is a vanilla item with changed data components (custom\_data, custom\_name, lore, enchantments). Never use the legacy NBT API.
* Menus are vanilla chest-style container GUIs driven entirely by the server.

## Rules

1. All code comments are in Czech. Identifiers are in English.
2. Read files one at a time, never all at once.
3. Do only the current phase. No extra features, refactors or dependencies that were not asked for.
4. After every phase run .\\gradlew.bat build, then start the dev server with .\\gradlew.bat runServer and confirm the mod loads without errors. Report the result before continuing.
5. Ask before deleting files or changing the project structure.
6. Make one change at a time. If the build fails, diagnose and fix it yourself; do not paste whole stack traces back.
7. If you notice you are repeating the same thought or the same attempt, STOP immediately and tell me what you tried and what failed. Maximum 3 attempts for any single problem; after that keep the current working code and ask me.
8. Never write that something is complete or implemented unless you can point to the exact file and line that implements it. Notes and earlier summaries are not evidence; only the code is. If you cannot point to it, write NOT IMPLEMENTED.
9. Verify loop. After every phase, and before you report anything as done:
a. Run `/verify` with the requirements of the phase.
b. For every row that is not IMPLEMENTED, fix it yourself, then run `/verify` again.
c. Repeat until the verifier returns VERDICT: PASS. Maximum 3 loops; after that stop, keep the working code and ask me (see rule 7).
d. Only after PASS run the build and runServer from rule 4.
e. Your report must paste the final verifier table unchanged. Never edit the verifier files and never write the table yourself.
f. Never report a phase as done on your own word. Done means: verifier PASS, build OK, server runs.



## Versions and API

Minecraft 26.3 is newer than your training data. Never guess an API from memory.
Before using any Minecraft or Fabric class or method, verify its exact signature in the project sources (genSources task) or on docs.fabricmc.net. If you cannot verify it, say so instead of guessing.
Do not change Gradle plugin IDs or config you do not recognise (for example fabric-loom-remap) until you have searched the exact string.
Java: Minecraft 26.3 needs Java 25+. Compile with options.release = 25.

10. Compile gate, API notes, skills.
   a. After every .java edit the compile gate appends the compile result to the tool output. Fix every error before you touch another file.
   b. Before you use any Minecraft or Fabric class, method or constant that is not already used in this project, find its declaration in the sources (path in API-NOTES.md) and read the signature. Never use an import, a name or an argument order from memory.
   c. After you verify something new, append one line to API-NOTES.md.
   d. Pure logic (payment, kill attribution, clamping) lives in classes without Minecraft imports and has JUnit tests. Run .\gradlew.bat test before /verify.
   e. One requirement or one file per step. Build between steps.
   f. If the mcdev MCP is available: call mc_set_version once per session, then use mc_get_class and mc_get_method to read a declaration before you use it.
   g. Before you report anything as done follow the verification-before-completion skill. When something fails follow the systematic-debugging skill.
