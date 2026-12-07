

\# Minecraft and Fabric API Notes



\*\*Project:\*\* LifeSteal  

\*\*Purpose:\*\* Version-specific API research and compatibility reference.



This document records verified Minecraft, Fabric Loader, Fabric API, and Java API findings relevant to this project.



It is not a replacement for official documentation or the project's actual dependency sources.



\---



\## 1. Compatibility Baseline



The project currently documents the following target environment:



| Component | Target |

|---|---|

| Minecraft | 26.3 |

| Fabric Loader | 0.19.5 |

| Fabric API | 0.163.0+26.3 |

| Java | 25 |

| Fabric Loom | 1.18-SNAPSHOT |



\*\*Important:\*\* These values must be checked against the current Gradle configuration before implementation or API research.



If the project configuration changes, update this table.



Never assume that an API documented for another Minecraft version is compatible.



\## 2. Source of Truth



Use the following evidence sources, in order of practical relevance:



1\. Actual dependency and mapped source code resolved by the project.

2\. Official Minecraft and Fabric documentation for the exact target version.

3\. Official Fabric API source code and release information.

4\. Existing working project implementations.

5\. Verified examples targeting the same version.



Search results, tutorials, old GitHub repositories, and model-generated examples are not sufficient proof by themselves.



When sources disagree, inspect the actual resolved dependency.



\## 3. API Verification Procedure



Before introducing an unfamiliar API:



1\. Identify the exact class and method.

2\. Confirm that it exists in the configured version.

3\. Inspect its complete method signature.

4\. Check parameter and return types.

5\. Check nullability and relevant preconditions.

6\. Identify the expected execution environment.

7\. Inspect whether the method is static, instance-based, or callback-based.

8\. Check whether registration or initialization is required.

9\. Confirm that the API is not deprecated or replaced.

10\. Compile a minimal usage example when uncertainty remains.



Do not invent method names, fields, callbacks, constructors, or event signatures.



\## 4. Server and Client Separation



The mod is server-side.



Before using any API, establish whether it is safe in a dedicated server environment.



Check for:



\- Client-only classes.

\- Client-only rendering APIs.

\- Client initialization entrypoints.

\- Client-side packet assumptions.

\- References to classes unavailable on a dedicated server.



Do not introduce a client dependency merely to display text or implement a server-controlled GUI.



Prefer vanilla-compatible server-side functionality.



\## 5. Event and Callback Research



For every event or callback used:



\- Verify the registration method.

\- Verify the callback signature.

\- Verify callback invocation conditions.

\- Check whether it can execute more than once.

\- Check the execution thread.

\- Check the available world and player context.

\- Check whether cancellation is supported and how it behaves.

\- Check ordering relative to other callbacks.



Never assume that two events have identical timing or semantics.



For death and combat logic, pay particular attention to:



\- Direct damage.

\- Projectile damage.

\- Owner resolution.

\- Explosions.

\- Death attribution.

\- Respawn timing.

\- Disconnect handling.



\## 6. Item and Component APIs



Minecraft item data APIs are version-sensitive.



Before changing item metadata:



\- Verify the correct data component API.

\- Verify item stack mutation semantics.

\- Verify custom data serialization.

\- Verify custom name and lore construction.

\- Verify equality and identification behavior.

\- Verify compatibility with vanilla clients.



Do not use legacy NBT examples without proving compatibility.



For kit identification, use a stable machine-readable identifier rather than display names or lore.



\## 7. Inventory and Screen Handler APIs



Inventory behavior is particularly sensitive to duplication and item-loss bugs.



Before implementing inventory interactions, verify:



\- Screen handler lifecycle.

\- Slot validation.

\- Insertion and extraction behavior.

\- Quick-move behavior.

\- Drag behavior.

\- Number-key swaps.

\- Double-click collection.

\- Cursor stack handling.

\- Closing behavior.

\- Server-side validation.



A GUI that blocks ordinary slot clicks may still be vulnerable through another interaction path.



Test every relevant interaction path.



\## 8. Attributes and Health



Before changing maximum health:



\- Verify the correct attribute identifier.

\- Verify the attribute instance lookup.

\- Verify maximum-health value semantics.

\- Verify health clamping behavior.

\- Verify synchronization to the player.

\- Verify behavior during join and respawn.

\- Verify that the stored heart count remains authoritative.



Do not assume that modifying an attribute automatically updates persistent gameplay data.



\## 9. Persistence APIs



Before changing persistent storage:



\- Verify world save directory access.

\- Verify server lifecycle callbacks.

\- Verify serialization and deserialization behavior.

\- Verify file creation behavior.

\- Verify error handling.

\- Verify save ordering.

\- Verify restart behavior.



A save method must not silently replace valid player data with defaults when loading or writing fails.



\## 10. Commands



Before changing command registration:



\- Verify the command registration callback.

\- Verify argument types.

\- Verify permission checks.

\- Verify player and server source handling.

\- Verify target resolution.

\- Verify feedback behavior.

\- Verify compatibility with the target version.



Administrative commands must be validated on the server.



\## 11. Java Compatibility



Use the Java version configured by the project.



Do not introduce language features or library APIs unsupported by the target Java runtime.



Check:



\- Java language level.

\- Gradle toolchain.

\- Runtime compatibility.

\- Dependency compatibility.



Do not change the Java toolchain without authorization.



\## 12. Verified API Findings



Only add an entry to this section after checking the actual target-version source or authoritative documentation.



For each finding, use this format:



\### \[API topic]



\- \*\*API:\*\* Fully qualified class or method.

\- \*\*Version:\*\* Exact Minecraft/Fabric version.

\- \*\*Source:\*\* Documentation URL, source file, or dependency location.

\- \*\*Signature:\*\* Verified signature.

\- \*\*Behavior:\*\* What the API actually does.

\- \*\*Constraints:\*\* Relevant limitations or execution conditions.

\- \*\*Verified by:\*\* Tool, test, or source inspection.

\- \*\*Date:\*\* Verification date.



Do not fill this section with guesses or unverified examples.



If no verified findings are available, leave this section empty.



\## 13. Known Compatibility Risks



Track unresolved API uncertainties here.



Each entry must include:



\- Affected feature.

\- Suspected API issue.

\- Relevant target version.

\- Evidence collected.

\- What still needs verification.



Move resolved findings into the verified section.



Do not keep outdated warnings after their underlying issue has been resolved.



\---



\## 14. Final Rule



The configured project dependencies define what can actually compile.



Documentation explains intended behavior, but the resolved source and successful version-specific verification determine API compatibility.



