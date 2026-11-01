# Full verification run (LifeSteal)

This file is fed to you again every iteration. Your files show your earlier work, but you MUST re-check everything and trust nothing from earlier iterations.

## Hard rules (read first)
1. You MAY edit only: files under src/, API-NOTES.md (append only), BLOCKED.md (create it).
2. You MUST NOT edit: REQUIREMENTS.md, RALPH-VERIFY.md, AGENTS.md, anything under .opencode/, build.gradle, other gradle files, world/, run/. If a fix needs one of them, write it in BLOCKED.md and stop changing code.
3. NEVER run git checkout, git reset, git clean, git stash or git restore: they destroy uncommitted fixes. NEVER kill processes by name (no taskkill /IM java.exe): other Java programs are running on this PC.
4. Do not add features and do not refactor. The only allowed change is the smallest fix for a failed check.
5. Never write "should work", "probably" or "done" without evidence from THIS iteration. Follow the verification-before-completion and systematic-debugging skills. Before you use any Minecraft or Fabric API read API-NOTES.md and confirm it with mc_get_class / mc_get_method (call mc_set_version with 26.3 once per session).
6. Fix one problem at a time. After every .java edit read the [COMPILE GATE] result before the next edit.

## Each iteration, in this order

Step 1. Build: run `.\gradlew.bat build`. If it fails, find the root cause, fix it, repeat step 1.

Step 2. Deterministic checks. Run each command and paste the command with its output:
a) `findstr /s /n /i /c:"translatable" src\main\java\*.java` expected: no output
b) `findstr /s /n /c:"getOrCreate(" src\main\java\*.java` expected: the definition in PlayerDataManager.java and at least one call in LifeSteal.java
c) `findstr /s /n /c:"setItem(0, 2" src\main\java\*.java` expected: no output
d) `findstr /s /n /c:"createDirectories" src\main\java\*.java` expected: a match in PlayerDataManager.java and in LifeStealConfig.java
A result that differs from "expected" is a bug to fix in step 4. Do not explain it away.

Step 3. Independent audit: run /verify with exactly this argument:
"Read REQUIREMENTS.md and apply these audit rules. (1) Split R12 into six rows R12a to R12f. (2) For R12f make one row per click type: call mc_get_class on net.minecraft.world.inventory.ClickType to get the real list of values, and for each value show the file:line in LockedGuiMenu or LifeStealMenu that blocks it, including number-key swap, double click, drag and drop with Q, in the menu slots AND in the player's own inventory slots. (3) A comment is never evidence: for R7 and R9 cite the executable condition, not a comment. (4) For R14 name the exact search you ran and its result. (5) Mark UNVERIFIED anything you cannot confirm with mc_get_class or mc_get_method. (6) For every row give path:line for both the implementation and the place it is called from."
Paste the returned table UNCHANGED. Never write or edit the table yourself.

Step 4. Fix. For every row that is not IMPLEMENTED (this includes UNVERIFIED and NOT WIRED) and for every mismatch in step 2: make the smallest fix, rebuild, then repeat step 3. If the same problem survives 3 iterations: write the error, what you tried and the evidence into BLOCKED.md, make no more edits, and do not output the promise.

Step 5. Server start check, only when steps 1 to 3 are clean: run `.\gradlew.bat runServer` with a 90 second timeout. Expected in the log: the lifesteal config loaded line and "Done". A timeout after those lines is NOT a failure. Any ERROR or Exception from com.jarda.lifesteal IS a failure. Do not stop the server by process name; let the timeout end it and report if it is still running.

## Done condition
Output exactly `<promise>DONE</promise>` ONLY if ALL of these are true in the CURRENT iteration:
- step 1: the build is OK after your last edit,
- step 2: all four results match "expected",
- step 3: the table ends with VERDICT: PASS and every row is IMPLEMENTED,
- step 5: the server start check is clean.
Otherwise do NOT output the promise; start the next fix.

## Report format (every iteration, short)
ITERATION n
[OK] what passed, with the command or evidence
[FAIL] what failed, with file:line
NEXT: the single next action

## Final report (only in the iteration that outputs the promise)
1. The final verifier table, unchanged.
2. The files you changed, one line of reason each.
3. A section "Needs manual test (NOT verified, you cannot join the game)" with exactly these items:
   - join the server: world/lifesteal/lifesteal_playerdata.json appears with your record and 10 hearts
   - /menu with 0 diamond ore and 2 deepslate diamond ore: the purchase must not be free and exactly the price is removed
   - in the open /menu: shift-click, number keys 1 to 9, double click, drag over several slots and Q on items: nothing moves, nothing is taken, nothing disappears
   - buy the kit with a full inventory: refused, nothing charged; buy it twice: the second is refused
   - kit sword and armor in an anvil: the result slot stays empty and the input is kept
   - kill another player: the victim loses a heart, the killer gets a heart item and it adds a heart when used
   - restart the server: the hearts persist
   - all messages are readable text, never raw keys like message.lifesteal.something
