

\# Ralph Verification Protocol



\*\*Project:\*\* LifeSteal  

\*\*Purpose:\*\* Systematic implementation verification and regression prevention.



This document defines the verification process for all non-trivial changes to the LifeSteal project.



The objective is to establish whether the implementation satisfies the functional requirements, not merely whether the project compiles.



\---



\## 1. Verification Principles



Every verification must be:



\- Evidence-based.

\- Reproducible.

\- Relevant to the changed functionality.

\- Independent of assumptions made during implementation.

\- Honest about untested behavior.



Never report a successful verification without executing the corresponding checks.



Never infer that a feature works merely because a method, class, event, or identifier exists.



A build is necessary but is not sufficient evidence of gameplay correctness.



\## 2. Required Initial Inspection



Before verification:



1\. Read `AGENTS.md`.

2\. Read `REQUIREMENTS.md`.

3\. Read the relevant API notes.

4\. Inspect the current Git state.

5\. Identify modified files.

6\. Identify the requirements affected by the changes.



Commands:



```powershell

git status --short

git diff --stat

```



Do not modify files during a read-only verification task.



\## 3. Requirement-to-Code Traceability



Every requirement under review must be traced through the implementation.



For each requirement, identify:



| Evidence | What to inspect |

|---|---|

| Entry point | Where the behavior starts |

| Registration | Whether callbacks, commands, or events are registered |

| Implementation | Where the actual logic executes |

| State | Where relevant data is stored and updated |

| Persistence | Whether state survives restarts |

| Failure handling | What happens when an operation fails |

| Tests | Which tests cover the behavior |



A method existing in the repository does not prove that it is reachable.



A registered event does not prove that its callback implements the required behavior.



A passing unit test does not prove that the full runtime integration works.



\## 4. Build Verification



Use the Gradle wrapper from the repository root.



Run:



```powershell

.\\gradlew.bat build

```



Record:



\- Exact command.

\- Exit code.

\- Whether compilation succeeded.

\- Whether tests executed.

\- Relevant warnings or errors.



If the build fails:



1\. Identify the first relevant failure.

2\. Distinguish compilation errors from dependency, environment, or test failures.

3\. Do not hide errors by changing unrelated code.

4\. Report the failure accurately.



Do not claim a successful build when the command was interrupted or timed out.



\## 5. Automated Test Verification



Run:



```powershell

.\\gradlew.bat test

```



Inspect the test reports generated under:



```text

build/reports/tests/

build/test-results/

```



Verify that:



\- Expected test classes were discovered.

\- Tests actually executed.

\- Failures and skipped tests were inspected.

\- Test coverage is relevant to the changed behavior.



A successful test task with zero relevant tests is not sufficient evidence of correctness.



Do not add tests that merely reproduce the implementation's assumptions without checking expected behavior.



\## 6. Functional Verification Matrix



Use the following matrix when auditing the complete mod.



\### Configuration — R2



\- \[ ] Missing configuration creates a valid default.

\- \[ ] Existing configuration is loaded.

\- \[ ] Invalid values are handled safely.

\- \[ ] Heart limits are validated.

\- \[ ] All required properties are configurable.



\### Player data — R3, R13



\- \[ ] New player receives starting hearts.

\- \[ ] Player data is persisted.

\- \[ ] Existing data is loaded correctly.

\- \[ ] Storage directory is created automatically.

\- \[ ] Server restart preserves player data.

\- \[ ] Save failures do not silently erase data.



\### Health synchronization — R4



\- \[ ] Health is synchronized on join.

\- \[ ] Health is synchronized on respawn.

\- \[ ] Health is synchronized after heart changes.

\- \[ ] Stored heart count remains authoritative.



\### Kill attribution — R5



\- \[ ] Direct melee kills.

\- \[ ] Player-owned projectile kills.

\- \[ ] Player-owned TNT kills.

\- \[ ] Delayed damage within attribution window.

\- \[ ] Expired attribution.

\- \[ ] Environmental deaths.

\- \[ ] Suicide.

\- \[ ] Unrelated attackers are not credited.



\### Kill rewards — R6, R7



\- \[ ] Valid killer receives a heart item.

\- \[ ] Victim loses the configured number of hearts.

\- \[ ] Kill and death statistics update correctly.

\- \[ ] Minimum-heart protection works.

\- \[ ] No reward is generated when heart loss is prevented.

\- \[ ] Zero heart-loss configuration is handled correctly.



\### Heart item — R8



\- \[ ] Exactly one item is consumed.

\- \[ ] Heart count increases correctly.

\- \[ ] Maximum heart limit is respected.

\- \[ ] Item remains untouched when the player is at maximum hearts.

\- \[ ] Health synchronization works.

\- \[ ] Repeated interaction cannot duplicate rewards.



\### Non-player deaths — R9



\- \[ ] Disabled setting prevents heart loss.

\- \[ ] Enabled setting applies configured heart loss.

\- \[ ] No player receives a kill reward.

\- \[ ] Minimum-heart protection remains effective.



\### Kit protection — R10



\- \[ ] Kit items cannot be modified in an anvil.

\- \[ ] Normal non-kit items retain normal anvil behavior.

\- \[ ] Item identification does not rely only on display names.



\### Administrative command — R11



\- \[ ] Operators can execute the command.

\- \[ ] Unauthorized players cannot execute it.

\- \[ ] Target player is resolved correctly.

\- \[ ] Requested value is clamped.

\- \[ ] Persistent data is updated.

\- \[ ] Health is synchronized.

\- \[ ] Invalid arguments are handled safely.



\### Menu and shop — R12



\- \[ ] `/menu` is available to normal players.

\- \[ ] GUI has exactly three rows.

\- \[ ] Player statistics are accurate.

\- \[ ] Stone purchase works.

\- \[ ] Dirt purchase works.

\- \[ ] Both payment item types are accepted.

\- \[ ] Payment order is correct.

\- \[ ] Insufficient payment changes nothing.

\- \[ ] Full inventory prevents an invalid transaction.

\- \[ ] Kit contains exactly the specified items.

\- \[ ] Kit enchantments are correct.

\- \[ ] Kit items carry the required identifier.

\- \[ ] Existing kit ownership prevents another purchase.

\- \[ ] Ownership checks include main inventory, armor, and offhand.

\- \[ ] GUI slots cannot be manipulated.

\- \[ ] Player inventory cannot be manipulated through the GUI.

\- \[ ] Shift-click, drag, number-key swap, and double-click paths are blocked.

\- \[ ] Repeated clicks cannot complete a transaction twice.



\### Text compatibility — R14



\- \[ ] No mod-owned `Component.translatable` keys are used.

\- \[ ] Player-facing text uses `Component.literal`.

\- \[ ] GUI text is vanilla-compatible.

\- \[ ] Item names and lore are vanilla-compatible.



\## 7. Regression Analysis



After a change, inspect neighboring functionality.



Examples:



\- A heart synchronization change must not reset stored hearts.

\- A death callback change must not break projectile attribution.

\- An inventory transaction change must not duplicate items.

\- A GUI locking change must not prevent normal inventory usage after closing.

\- A persistence change must not discard existing player records.

\- A command permission change must not accidentally restrict normal player commands.



Run relevant regression tests even when they are outside the exact method modified.



\## 8. Static Analysis and Source Inspection



Inspect for:



\- Unused or unreachable methods.

\- Duplicate callback registration.

\- Missing event registration.

\- Incorrect client/server execution paths.

\- Deprecated or incompatible API calls.

\- Unsafe inventory mutation.

\- Missing persistence operations.

\- Swallowed exceptions.

\- Hard-coded gameplay values that should be configurable.

\- Unvalidated input.

\- Unnecessary dependencies.



Static inspection is supporting evidence, not a replacement for execution.



\## 9. API Compatibility Verification



For every unfamiliar or version-sensitive API:



1\. Check the configured Minecraft version.

2\. Check the configured Fabric API version.

3\. Inspect matching documentation or mapped source.

4\. Confirm the actual method signature.

5\. Confirm the expected execution environment.

6\. Record reusable findings in `API-NOTES.md`.



Do not accept an API claim solely because another model generated it.



\## 10. Verification Status



Assign one status to each requirement:



| Status | Meaning |

|---|---|

| `NOT IMPLEMENTED` | Required behavior is missing |

| `PARTIALLY IMPLEMENTED` | Some required behavior is missing |

| `IMPLEMENTED` | Source implementation covers the requirement |

| `TESTED` | Relevant tests or runtime checks passed |

| `BLOCKED` | A documented blocker prevents completion |



Do not use `TESTED` for code that has only been inspected.



A requirement may be implemented but still require runtime or manual testing.



\## 11. Blocker Handling



If verification cannot proceed:



1\. Identify the exact blocker.

2\. Capture the relevant error or missing dependency.

3\. Determine whether it is environmental or caused by project code.

4\. Record the affected requirement.

5\. Document the evidence in `BLOCKED.md`.

6\. Do not invent a successful result.



A blocker must be specific and reproducible whenever possible.



\## 12. Final Verification Report



Every full verification must include:



\### Environment

\- Minecraft version.

\- Fabric Loader version.

\- Fabric API version.

\- Java version.

\- Operating system, when relevant.



\### Commands

List every command actually executed and its result.



\### Requirement results

List requirement IDs and their statuses.



\### Findings

For every issue:



\- Severity.

\- Affected requirement.

\- Source location.

\- Explanation.

\- Evidence.

\- Recommended next action.



\### Untested behavior

Explicitly identify anything that still requires:



\- Automated tests.

\- Dedicated server testing.

\- Multiplayer testing.

\- Manual in-game testing.



\### Final verdict



Use one of these verdicts:



\- `PASS` — all requirements within the declared verification scope passed.

\- `PARTIAL` — some requirements passed, but others remain unverified or incomplete.

\- `FAIL` — at least one required behavior is demonstrably incorrect.

\- `BLOCKED` — verification could not be completed because of a documented blocker.



A `PASS` verdict for the entire project requires evidence for all mandatory requirements.



\---



\## 13. Final Rule



Verification exists to find problems, not to justify an implementation.



Report what the evidence proves, including failures, uncertainty, and incomplete work.



