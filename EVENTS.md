# LifeSteal — Weekly Events Specification

> Source of truth for event design. This documents intended mechanics, not proof of implementation.
> **CONFIRMED** = user-approved; **IMPLEMENTATION REPORTED** = coding-agent claim, not runtime proof;
> **UNRESOLVED** = do not invent; **DRAFT** = discussed but not approved.

## 1. General event rules

- One random event each weekend.
- Events do not repeat until the full rotation has been played; persist rotation state across restarts.
- Schedule: Saturday 15:00 to Sunday 21:00, `Europe/Prague`; Monday starts a new week.
- Disconnects pause/block progression for the affected participant; the next week's event is blocked until they resume/return. Confirm exact multi-player handling against existing implementation.
- Manual start: `/lifesteal event start <event> <positive duration with unit>`; accepted examples: `60m`, `60 minutes`, `2h`, `2 hours`.
- General, error, and event logs retained for 14 days.
- Event menu/BossBar displays event details.
- Use existing event registry/lifecycle. Server-authoritative; vanilla clients.
- Never invent missing mechanics. Persist relevant state and test death, respawn, disconnect, reconnect, restart, concurrent interactions, and exploits.
- Separate unit, integration, and actual in-game/multiplayer verification.

## 2. Ghost Mode

### Confirmed behavior
- Player models, equipped armor, and held items invisible.
- Nametags and TAB player listing hidden; names remain visible in chat.
- No gameplay/stat/damage changes.
- Joiners and respawned players during the event must receive the correct state.
- Visibility must be restored on event end/cleanup.

### Reported implementation / history
- A prior report said invisibility is reapplied on tick for mid-event joiners.
- Earlier visibility/TAB bug was reported. Runtime verification is not established here.

### Tests
Start/end restoration; join/respawn mid-event; model, armor, held item, nametag, TAB, and chat independently; ensure gameplay unchanged.

## 3. Kingmaker

### Confirmed
- Crown is represented using a `block_display`.
- Display must follow the king and be cleaned up on ownership change/event end.

### Unresolved
King selection, transfer rules, objective, duration, rewards/penalties, death/disconnect/restart behavior, visual transform and announcements. Do not invent.

## 4. Assassin

### Confirmed
- Contracts/targets last 30 minutes.
- Target assignment must avoid repeating the same target consecutively, per the agreed rule.
- Environmental death penalty: −0.5 heart.

### Unresolved
Assignment algorithm, target visibility, unavailable/disconnected target handling, rewards, contract expiry/failure, exact scope of environmental penalty, restart/timer behavior.

## 5. Juggernaut

### Confirmed
- If the participant survives, they keep only their armor.

### Unresolved
Selection, objective, opponents' role, duration, win/loss, reward, exact non-armor inventory handling, death/disconnect/restart behavior. Do not infer extra bonuses or retained equipment.

## 6. Supercharged

### Confirmed
- 10% of eligible entities become elites.
- Elites have 2× HP and +50% damage.
- Each elite receives exactly 3 mutations.

### Unresolved
Eligible entity pool/exclusions, mutation pool and stacking, selection frequency, duration, rewards, cleanup, restart behavior.

## 7. Thunderstrike

### Confirmed
- 4% trigger chance.
- Cooldown: 16 minutes 40 seconds per sword, not global per player.

### Unresolved
Trigger condition, lightning/effect details, damage and side effects, sword identity, cooldown persistence, event duration/scoring/rewards.

## 8. Random Effects

### Confirmed
- One random effect every 10 minutes.
- Category distribution: Negative 50%, Neutral 20%, Positive 20%, Opposing Pair 10%.

### Unresolved
Effect pool and durations, target population, opposing-pair composition, stacking/replacement/clearing, event duration and rewards.

## 9. Lava Fishing

### Agreed mechanics
- Nether-only fishing in lava.
- Vanilla-client-compatible custom item data/model identifiers; no custom item registry.
- Luck of the Sea does not affect rarity; Lure does not reduce wait time.
- Luck of the Lava book levels I–III; applicable to intended rod and combinable through anvil.
- Latest wait-time decision: 1 minute.
- Scheduler uses `Europe/Prague`.
- Fishing hook implementation must match Minecraft 26.3 APIs.
- Do not require new resource-pack assets for event visuals unless approved.

### Unresolved
Full loot table/rarity weights, start/end/rewards, exact rarity effects and messages, and whether it is part of weekly rotation or separately scheduled. Verify status of rod auto-removal and catch/fail/epic/legendary feedback before changing.

## 10. Flag Rush

### Confirmed rules
- All players participate; no teams.
- Exactly one flag and one fixed target per round.
- No time limit; event ends only when someone delivers the flag.
- If carrier is killed by another player, flag transfers directly to killer.
- Environmental/self-inflicted death or disconnect returns flag to origin.
- Delivery validated server-side inside target area.
- Exactly one winner and one payout.
- Flag identity/state must be server-verified; name/lore alone is insufficient.
- Prevent duplication, crafting, dropping, container storage, hopper movement, and unauthorized transfer.
- Keep state consistent through death, disconnect, reconnect, chunk unload, and restart.
- Invalid/missing state restores exactly one flag at origin.
- Integrate with weekly event registry/lifecycle and manual start.
- Do not invent `/event top` or `/event info`; previous inspection said these commands do not exist.

### Dynamic locations — latest decisions
- No manually configured origin/target coordinates.
- At start, select flag location based on participant positions so their horizontal distances are as balanced as reasonably possible.
- Target is automatically selected in a random direction, 1,500 blocks away ideally; accepted horizontal distance 1,400–1,600.
- Both locations stay fixed during event and persist across restart.
- Locations need not be safe or convenient: mountains, forests, caves, water, lava, and dangerous terrain are allowed.
- Do not add artificial terrain-safety requirements; only technical validity and server-side delivery detection.
- If location selection fails, fail startup clearly instead of guessing/falling back.

### Winner reward — confirmed
Exactly once:
1. One Heart Item via `HeartItemUtil.createHeart`.
2. Two Diamond Ore.
3. One exclusive Netherite Flag Champion Sword with Curse of Vanishing.

### Champion Sword
- **IMPLEMENTATION REPORTED:** Netherite Sword base + Curse of Vanishing.
- Normal enchantability/anvil compatibility was specified in the earlier implementation request.
- **UNRESOLVED / NOT VERIFIED:** Special abilities are not confirmed implemented.
- A 10-ability idea list was discussed, but exact effects, chances, durations, cooldowns, and selection rules were not approved in the available specification. Treat as draft, not binding. If intended to have exactly two random unique abilities, confirm pool/rules before implementing.

### Tests
Location balance/distance/random direction/persistence; PvP transfer; environmental death; disconnect/reconnect; target validation and non-carrier rejection; one winner; exactly-once reward; inventory/container/hopper exploits; restart and missing-state recovery.

## 11. Enchanted Weapons — preliminary draft only

A weekend event was discussed where PvP sword hits may trigger:
- Poison I, Freeze, Fire, Weakness I, Slowness, Blindness, Wither I (some effects discussed as 1–3 seconds), or instant Knockback.

**Unresolved:** chance, cooldown, duration/level, technical definition of Freeze, random-per-hit vs per-weapon behavior, event lifecycle, rewards, death/disconnect/restart. Do not implement without approval.

## 12. Event implementation checklist

For every event verify registration/menu, start/stop, cleanup, join/respawn, death/disconnect/reconnect, persistence/restart, multiplayer/server authority, exploit resistance, and tests that match approved rules.

## 13. Open decisions

Kingmaker selection/objective/reward; Assassin lifecycle/rewards; Juggernaut selection/objective/reward; Supercharged mutation pool/lifecycle; Thunderstrike exact effect/lifecycle; Random Effects pool/duration/stacking; Lava Fishing loot table/rarities/weekly status; Flag Champion Sword abilities; Enchanted Weapons chance/cooldowns/durations/objective/reward.
