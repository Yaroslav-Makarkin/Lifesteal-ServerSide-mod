# LifeSteal requirements (checked by /verify)

R1. Server-side only: no client entrypoint, no client mixins, no custom registered items, blocks or entities.
R2. Config file loads, creates defaults when missing, and validates: starting hearts, min hearts, max hearts, hearts gained per kill, hearts lost per death, kill attribution window, heart item id, loseHeartOnNonPlayerDeath.
R3. A player record with the starting hearts is created on the first join (the record must really be created, not only read), saved in the world folder, loaded on server start and saved on server stop.
R4. Max health follows the stored hearts on join, on respawn and after any change of hearts.
R5. Kill attribution: direct melee by a player counts, a projectile counts for its owner, an explosion counts for the TNT owner, an indirect death inside the attribution window counts for the last attacker, no player means no killer, suicide counts for nobody.
R6. On a kill the victim loses hearts per config and the killer receives a heart ITEM (vanilla item with custom data, custom name and lore, no legacy NBT API). The killer's kills and the victim's deaths are recorded.
R7. A victim at the minimum hearts loses nothing, no heart item drops and there is no ban.
R8. Using the heart item consumes exactly one item, adds hearts up to the configured maximum, sends a message, and does nothing when the player is at the maximum.
R9. A death without a player killer takes a heart only when loseHeartOnNonPlayerDeath is true, and nobody receives a heart.
R10. Kit items cannot be modified in the anvil, and no other item can be lost or deleted by that protection.
R11. Admin command /lifesteal sethearts <player> <hearts> works for operators only, clamps to min and max, and applies the max health.
R12. /menu command (available to all players) opens a locked 3-row chest-style GUI, all texts via Component.literal:
 a) Info: the player's hearts, kills and deaths.
 b) Shop: stone and dirt, each sold for diamond ore or deepslate diamond ore (both accepted), amounts and prices from config.
 c) Kit button: one purchase gives iron helmet, chestplate, leggings, boots, diamond sword, 1 golden apple and 2 ender pearls, all marked lifesteal_kit, with Curse of Vanishing and light PvP enchants (armor Protection I, sword Sharpness I).
 d) Payment: total ore is checked first, then exactly the price is removed (diamond ore first, then deepslate); nothing is removed on failure; a purchase with not enough free inventory space is refused before charging.
 e) A player who already carries any lifesteal_kit item (inventory, armor, offhand) cannot buy another kit.
 f) The GUI is fully locked: no item can be taken, placed, shift-clicked, dragged, swapped by number key or double-clicked, in the GUI or in the player's own inventory slots while it is open.
R13. Player data save creates the world/lifesteal folder when it does not exist.
R14. No Component.translatable with mod-own keys anywhere (vanilla clients have no translations); every player-facing message is Component.literal.
