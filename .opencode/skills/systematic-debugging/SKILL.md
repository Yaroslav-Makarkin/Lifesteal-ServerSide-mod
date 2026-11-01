---
name: systematic-debugging
description: Use when a build fails, an exception or crash appears, a mixin does not apply or behavior is wrong. Finds the root cause with evidence before changing code, one change at a time.
---

# Systematic debugging

No fix without a root cause. Guessing and stacking changes is how bugs like a wrong argument order that deleted items got in.

## Phase 1: Read the evidence
1. Read the complete error. Compile error: file, line, the symbol and location lines. Runtime: the first stack frame in com.jarda.lifesteal and the "Caused by" line. Crash: the newest file in run/crash-reports/. Log: run/logs/latest.log.
2. Write down what you expected and what happened.

## Phase 2: Reproduce
Reproduce with the same command that showed the problem (compileJava, runServer or test). If you cannot reproduce it, say so. Do not fix blindly.

## Phase 3: Find the cause
1. Trace backwards from the error to the first wrong value or call.
2. If a Minecraft or Fabric API is involved, check API-NOTES.md, then open the real declaration in the sources (or use the mcdev MCP tools) and read the signature and the argument order.
3. Compare with a similar call that already works in this project.
4. Write one hypothesis: "X happens because Y". Find evidence that confirms or rejects it (log line, print, test).

## Phase 4: Fix
1. Change one thing, for that cause only.
2. Rebuild and rerun the same reproduction.
3. If it fails or something else breaks, revert that change (do not stack another on top) and return to phase 3 with the new evidence.
4. After 3 failed attempts stop and ask the user (rule 7). Give: the error, what you tried, what the evidence says.
5. If the logic has no Minecraft imports, add a regression test.

## Typical causes in this project
- Wrong argument order or meaning in a Minecraft call, for example setItem(slot, stateId, stack).
- An import from the wrong package. Verify it in the sources.
- A value that is read but never created (a map or record that is never filled).
- A folder that does not exist before a file is written.
- A mixin target or signature that differs from the sources.
- Gson trying to serialize a Path. Such fields must be transient.
- Component.translatable with the mod's own key shows the raw key on vanilla clients.
