---
name: verification-before-completion
description: Use before you claim that any work is done, fixed, implemented, compiling or working. Requires fresh evidence (command output, file:line, call site) instead of statements like "should work".
---

# Verification before completion

You may not say that something is done, fixed, implemented, compiling or working unless you ran the check in THIS turn and read its output. Words like "should", "probably", "I believe" and "looks correct" are not allowed in a completion report.

## What counts as evidence
- "It compiles": the output of `.\gradlew.bat compileJava` with exit code 0, run after your last edit.
- "The build passes": `.\gradlew.bat build` ending with BUILD SUCCESSFUL, run after your last edit.
- "Tests pass": the output of `.\gradlew.bat test`, run after your last edit.
- "The mod loads": the `.\gradlew.bat runServer` log lines that show the mod loaded and no ERROR or Exception from lifesteal. Stop the server afterwards.
- "Requirement X is implemented": the file:line of the implementation AND the file:line where it is called or registered. Defined but never called means NOT implemented.
- "The bug is fixed": the same command or condition that failed before now succeeds, and you show the output.
- "The phase is done": /verify returned VERDICT: PASS in this session, the build is OK and the server runs.

## Procedure
1. Write down every claim you are about to make.
2. For each claim run the command or open the file now. Results from before any later edit are stale.
3. Read the whole output, not only the last line. Look for warnings and errors from your own classes.
4. If the evidence contradicts the claim, do not report. Fix it and repeat from step 2.
5. Report each claim together with its evidence: the command and the key output line, or file:line.

## What you cannot verify
You cannot join the game. Anything that needs a player (GUI clicks, kills, anvil, respawn, restart persistence) is NOT VERIFIED. List it under "Needs manual test" with exact steps. Never write that it works.

## Forbidden
- Editing REQUIREMENTS.md, the verifier files or the tests to make a check pass.
- Skipping a check because the change was small.
- Reporting from memory of an earlier run.
- Reporting success when a command timed out or was cut off. Say that it timed out and what you did not see.
