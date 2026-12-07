

\# LifeSteal — Functional Requirements



\*\*Document role:\*\* Authoritative functional specification.



This document defines the required behavior of the LifeSteal mod.



All implementation agents, reviewers, and verification tools must use these requirements as the source of truth.



A requirement marked as specified is not automatically implemented. Its implementation status must be established through source inspection and verification.



\---



\## 1. Global Requirements



\### R1 — Server-side architecture



The mod must operate entirely on the server.



Requirements:



\- No client entrypoint.

\- No client-only mixins.

\- No custom registered items.

\- No custom registered blocks.

\- No custom registered entities.

\- No mandatory client-side mod dependency.

\- Players must be able to join using an unmodified vanilla client.



Player-facing messages must use vanilla-compatible text components.



\### R2 — Configuration



The mod must load its configuration and create a default configuration when the file does not exist.



The configuration must validate all relevant values.



Required configurable properties:



\- Starting hearts.

\- Minimum hearts.

\- Maximum hearts.

\- Hearts gained per player kill.

\- Hearts lost per death.

\- Kill attribution window.

\- Heart item identifier.

\- `loseHeartOnNonPlayerDeath`.

\- Stone shop amount and price.

\- Dirt shop amount and price.

\- Kit price.



Configuration validation must prevent invalid gameplay values and inconsistent heart limits.



Invalid or missing configuration values must be handled safely.



Do not silently accept invalid values or allow them to corrupt player data.



\---



\## 2. Player Data and Health



\### R3 — Player data lifecycle



A player record must be created on the player's first join.



The record must contain the configured starting heart count.



Important: creating a record must actually persist the record in the player's data storage. Merely reading a default value without creating a record does not satisfy this requirement.



Player data must:



\- Be saved inside the world folder.

\- Be loaded when the server starts.

\- Be saved when the server stops.

\- Preserve existing player records.

\- Create the required storage directory if it does not exist.



\### R4 — Maximum health synchronization



A player's maximum health must reflect the number of hearts stored in the player's record.



The health attribute must be synchronized:



\- When the player joins.

\- When the player respawns.

\- Whenever the player's heart count changes.



The stored heart count is authoritative.



Health synchronization must not accidentally overwrite the player's persistent heart count.



\### R13 — Storage directory creation



The player data save operation must create the `world/lifesteal` directory when it does not exist.



The operation must not fail merely because the directory has not previously been created.



\---



\## 3. Combat and Kill Attribution



\### R5 — Kill attribution



The mod must correctly determine which player caused a death.



Supported cases:



| Situation | Expected attribution |

|---|---|

| Direct melee attack by a player | Attacking player |

| Projectile fired by a player | Projectile owner |

| Explosion caused by player-owned TNT | TNT owner |

| Indirect death within the attribution window | Last valid attacker |

| Combat logout (disconnect while combat-tagged) | Player who dealt the most damage |

| Death without a player attacker | No killer |

| Suicide | No killer |



The configured kill attribution window determines how long a previous attacker remains eligible for attribution.



Attribution must not assign a kill to an unrelated player.



\### R6 — Player kill rewards



When a valid player kill occurs:



1\. The victim loses the configured number of hearts, subject to the minimum-heart rule.

2\. The killer receives a heart item.

3\. The killer's kill statistic increases.

4\. The victim's death statistic increases.



The heart reward must be a vanilla Minecraft item with:



\- Custom data.

\- Custom display name.

\- Lore.



Do not use a legacy NBT API.



The item must remain usable by vanilla clients.



\### R7 — Minimum-heart protection



A victim who is already at the configured minimum heart count must not lose hearts.



In this situation:



\- No hearts are deducted.

\- No heart item is awarded to the killer.

\- No ban is applied.



This protection must not accidentally suppress an otherwise valid kill statistic update.



The behavior must remain correct when the configured heart-loss value is zero.



\---



\## 4. Heart Item



\### R8 — Heart item consumption



Using a valid heart item must:



1\. Consume exactly one heart item.

2\. Increase the player's stored heart count.

3\. Never exceed the configured maximum heart count.

4\. Synchronize the player's maximum health.

5\. Send the player a confirmation message.



If the player is already at the maximum heart count:



\- The heart count must remain unchanged.

\- The item must not be consumed.

\- The player must receive appropriate feedback.



The operation must not duplicate items or grant multiple heart increases from a single item.



\### R9 — Non-player deaths



A death without a player killer must only remove hearts when `loseHeartOnNonPlayerDeath` is enabled.



When enabled:



\- Apply the configured heart loss.

\- Do not award a heart item to anyone.



When disabled:



\- Do not remove hearts.



A non-player death must never generate a player kill reward.



\---



\## 5. Kit Item Protection



\### R10 — Anvil protection



Kit items must not be modifiable in an anvil.



The protection must not cause unrelated items to be lost, deleted, or modified.



The implementation must preserve normal anvil behavior for non-kit items.



The protection must be based on reliable identification of kit items rather than display names alone.



\---



\## 6. Administrative Command



\### R11 — `/lifesteal sethearts`



Command syntax:



```text

/lifesteal sethearts <player> <hearts>

```



Requirements:



\- Available to operators only.

\- Accepts a target player.

\- Accepts a requested heart count.

\- Clamps the requested value to the configured minimum and maximum.

\- Updates the target's stored heart count.

\- Applies the corresponding maximum health.

\- Provides appropriate command feedback.



Unauthorized players must not be able to execute the command.



Invalid arguments must be handled safely.



\---



\## 7. Player Menu and Shop



\### R12 — `/menu`



The `/menu` command must be available to all players.



It opens a locked, chest-style GUI with three rows.



All player-facing GUI text must use `Component.literal`.



\### R12.1 — Information section



The GUI must display:



\- The player's current hearts.

\- The player's kills.

\- The player's deaths.



Values must reflect the player's current stored data.



\### R12.2 — Stone shop



Players must be able to purchase stone.



\- The amount is configurable.

\- The price is configurable.

\- Payment may use diamond ore or deepslate diamond ore.



\### R12.3 — Dirt shop



Players must be able to purchase dirt.



\- The amount is configurable.

\- The price is configurable.

\- Payment may use diamond ore or deepslate diamond ore.



\### R12.4 — Kit purchase



The kit contains exactly:



| Item | Amount |

|---|---:|

| Iron Helmet | 1 |

| Iron Chestplate | 1 |

| Iron Leggings | 1 |

| Iron Boots | 1 |

| Diamond Sword | 1 |

| Golden Apple | 1 |

| Ender Pearl | 2 |



Every kit item must carry the `lifesteal\_kit` identifier.



Enchantments:



\- Armor: Protection I.

\- Sword: Sharpness I.

\- All kit items: Curse of Vanishing.



One successful purchase grants one complete kit.



\### R12.5 — Payment validation



Diamond ore and deepslate diamond ore are both valid payment items.



Before removing anything:



1\. Calculate the total amount of valid payment items.

2\. Check whether the player has enough.

3\. Check whether the player has enough free inventory space for the purchase.

4\. Refuse the purchase if either check fails.



When payment succeeds:



\- Remove exactly the configured price.

\- Remove diamond ore first.

\- Remove deepslate diamond ore only for the remaining amount.

\- Deliver the purchased items.



When payment fails:



\- Do not remove any items.

\- Do not deliver purchased items.



A transaction must not partially charge the player.



\### R12.6 — Kit ownership restriction



A player who already possesses any item identified by `lifesteal\_kit` must not be able to purchase another kit.



Search all relevant player inventory locations:



\- Main inventory.

\- Armor slots.

\- Offhand.



The restriction must not rely on item names or lore alone.



\### R12.7 — Complete GUI locking



The menu must be fully locked while open.



Players must not be able to move items into or out of the menu or manipulate their own inventory through it.



Block all relevant interaction paths, including:



\- Taking items.

\- Placing items.

\- Shift-clicking.

\- Dragging.

\- Number-key swapping.

\- Double-click collection.

\- Other slot interactions that could modify the inventory.



The protection applies to both:



\- GUI slots.

\- The player's inventory slots while the GUI is open.



The GUI must remain safe even when players use unusual interaction sequences or rapidly repeat clicks.



\---



\## 8. Text and Client Compatibility



\### R14 — Literal player-facing messages



Do not use `Component.translatable` with mod-owned translation keys anywhere in the project.



All player-facing messages must use `Component.literal`.



This applies to:



\- Chat messages.

\- Command feedback.

\- GUI titles.

\- GUI labels.

\- Item names.

\- Item lore.

\- Error messages.

\- Purchase confirmations.



The goal is to ensure that vanilla clients can display all mod-provided text without requiring a mod-specific translation file.



\---



\## 9. Cross-Cutting Correctness Requirements



These rules apply to all requirements above.



\### Data integrity



\- Do not duplicate heart items.

\- Do not consume more than one heart item per use.

\- Do not partially charge failed purchases.

\- Do not lose unrelated inventory items.

\- Do not silently reset persistent player data.

\- Do not exceed configured heart limits.



\### Server authority



All gameplay-changing operations must be validated on the server.



The client must not be trusted to determine:



\- Heart counts.

\- Kill rewards.

\- Shop prices.

\- Payment success.

\- Kit ownership.

\- Administrative permissions.



\### Compatibility



\- Use the Minecraft and Fabric API versions configured in the project.

\- Do not introduce mandatory client dependencies.

\- Do not rely on APIs from another Minecraft version without verification.



\---



\## 10. Acceptance and Verification



A requirement is considered complete only when its behavior is supported by implementation evidence and appropriate verification.



For each requirement, verification should identify:



1\. Relevant source files and methods.

2\. The actual execution path.

3\. Relevant edge cases.

4\. Automated test coverage, where applicable.

5\. Runtime or in-game checks still required.



A source-code search alone is not sufficient proof of correct behavior.



A successful compilation alone is not sufficient proof of correct gameplay behavior.



\### Requirement status vocabulary



Use only these statuses in verification reports:



\- `NOT IMPLEMENTED` — required behavior is missing.

\- `PARTIALLY IMPLEMENTED` — some required behavior exists, but coverage is incomplete.

\- `IMPLEMENTED` — source implementation covers the specified behavior.

\- `TESTED` — the relevant automated or runtime tests passed.

\- `BLOCKED` — verification or implementation cannot proceed because of a documented blocker.



Do not mark a requirement `TESTED` based only on source inspection.



Do not mark the entire project complete while any mandatory requirement remains unimplemented or unresolved.



\---



\## 11. Change Control



These requirements must not be changed implicitly.



If the user requests a gameplay change:



1\. Identify the affected requirement IDs.

2\. Explain the current and proposed behavior.

3\. Update this document.

4\. Update related tests and implementation.

5\. Verify the changed behavior.



Do not weaken or remove a requirement merely to make an implementation pass.



Any intentional change to the specification must be traceable to an explicit user decision.



