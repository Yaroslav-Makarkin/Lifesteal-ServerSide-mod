---
name: test-driven-development
description: Use for pure Java logic changes that can be tested without Minecraft or Fabric runtime classes.
---

# Test-driven development

1. Read the target code, all callers, and the existing test before changing behavior.
2. Add one focused JUnit test for the intended behavior and run `.\gradlew.bat test`. Confirm it fails for the expected reason.
3. Make the smallest production change. Keep pure logic free of Minecraft and Fabric imports.
4. After every Java edit, run the compile gate before editing another file. Then run the full test suite and confirm it passes.
5. Do not weaken or remove assertions just to make the gate pass. If a behavior needs a running game, report that it still needs manual verification instead of adding a brittle unit test.

Follow the project's one-file-at-a-time and API verification rules. For Minecraft or Fabric API changes, verify exact declarations with mcdev or the local 26.3 sources and update `API-NOTES.md`.
