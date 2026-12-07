package com.jarda.lifesteal.event;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.jarda.lifesteal.LifeSteal;
import com.jarda.lifesteal.config.LifeStealConfig;
import com.jarda.lifesteal.item.FlagRushItems;
import com.jarda.lifesteal.item.HeartItemUtil;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.core.Holder;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Random;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.Set;

/**
 * Flag Rush Weekly Event.
 *
 * <p>No teams, one flag, one fixed delivery target, no time limit: the round ends only when a
 * player carries the flag into the target area. All rules are enforced server-side and the
 * flag's identity is the {@code CUSTOM_DATA} marker ({@link FlagRushItems}), never its name
 * or lore.
 *
 * <ul>
 *   <li>PvP kill of the carrier transfers the flag directly to the killer.</li>
 *   <li>Environmental death or disconnect of the carrier returns the flag to origin.</li>
 *   <li>Delivery inside the target area wins; exactly one payout is persisted.</li>
 *   <li>A per-tick reconcile keeps carrier/ground/origin consistent: duplicate flags are
 *       deleted, a missing flag is restored at origin.</li>
 * </ul>
 */
public class FlagRushEvent implements WeeklyEvent {

    private static final Logger LOGGER = LoggerFactory.getLogger("lifesteal-flagrush");
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

    public static final String EVENT_ID = "flag_rush";
    public static final String DISPLAY_NAME = "Flag Rush";
    public static final String DESCRIPTION = "Jeden vlajka a jeden cíl. Kdo ji donese do cíle, vyhrává. Bez časového limitu, bez týmů.";

    // 0 = no automatic timeout; the manager only expires events with a positive duration.
    private static final long DEFAULT_DURATION_TICKS = 0L;

    /** Flag state kept in memory and persisted through {@link #saveState()}. */
    public enum State {
        AT_ORIGIN,
        CARRIED,
        MISSING
    }

    private volatile LifeStealConfig config;

    /** The live run; null when the event is not running. */
    private UUID runId;

    // Persisted state
    private BlockPos origin;
    private BlockPos target;
    private double targetRadius = 3.0;
    private State state = State.AT_ORIGIN;
    private UUID carrier;
    private UUID winner;
    private boolean paidOut;

    public FlagRushEvent(LifeStealConfig config) {
        this.config = config;
    }

    public void setConfig(LifeStealConfig config) {
        if (config == null) {
            throw new IllegalArgumentException("Konfigurace nesmí být null");
        }
        this.config = config;
    }

    @Override
    public String getId() {
        return EVENT_ID;
    }

    @Override
    public String getDisplayName() {
        return DISPLAY_NAME;
    }

    @Override
    public String getDescription() {
        return DESCRIPTION;
    }

    @Override
    public long getDefaultDurationTicks() {
        return DEFAULT_DURATION_TICKS;
    }

    @Override
    public boolean canStart(MinecraftServer server, WeeklyEventContext context) {
        // The origin is derived from live participants, so at least one online
        // player must be present. Refusing here keeps startEvent from announcing
        // a round that onStart would have to abort anyway.
        return config != null && server != null && !server.getPlayerList().getPlayers().isEmpty();
    }

    @Override
    public void initialize(MinecraftServer server) {
        LOGGER.info("Flag Rush event initialized (origin={}, target={})", origin, target);
    }

    @Override
    public void onStart(MinecraftServer server, WeeklyEventContext context) {
        this.runId = context.getRunId();
        this.winner = null;
        this.paidOut = false;

        Locations locations = selectLocations(server);
        if (locations == null) {
            // Refuse to invent coordinates: the round must not start without both a
            // valid origin and a reachable target.
            broadcast(server, "§c[Flag Rush] Lokaci se nepodařilo vybrat – událost se nespustí.");
            LOGGER.warn("Flag Rush: location selection failed, refusing to start");
            return;
        }
        this.origin = locations.origin;
        this.target = locations.target;
        this.targetRadius = locations.radius;

        // A fresh round starts from exactly one flag at origin: remove every stray
        // ground flag, then spawn a single one.
        removeGroundFlags(server);
        state = State.AT_ORIGIN;
        carrier = null;
        spawnFlagAtOrigin(server);

        Component message = Component.literal("§6[Flag Rush] §aEvent spuštěn! §7Vlajka je na startu (" + describe(origin) + "), cíl je " + describe(target) + ". Bez časového limitu.")
                .withStyle(ChatFormatting.GOLD);
        server.getPlayerList().broadcastSystemMessage(message, false);
        LOGGER.info("Flag Rush started (runId={}, origin={}, target={})", runId, origin, target);
    }

    @Override
    public void onTick(MinecraftServer server, WeeklyEventContext context, long currentTick) {
        if (runId == null) {
            return;
        }
        reconcile(server);
        ServerPlayer holder = carrierPlayer(server, carrier);
        if (holder != null && isInsideTarget(holder)) {
            deliver(server, holder, context);
        }
    }

    @Override
    public void onRestore(MinecraftServer server) {
        // The carried flag is a world entity, so a restart keeps it; reconcile
        // re-derives carrier/ground/origin and restores the flag if it was lost.
        if (runId != null) {
            reconcile(server);
        }
    }

    /** Applies Flag Rush state to a player who joins while the event runs. */
    @Override
    public void onPlayerJoin(ServerPlayer player) {
        // Joining does not move the flag; the per-tick reconcile keeps the state
        // consistent (the joining carrier keeps the flag in their inventory).
    }

    /** Re-derives the carried state after respawns and dimension changes. */
    @Override
    public void onPlayerRespawn(ServerPlayer player) {
        // Respawn keeps the inventory, so the carrier still holds the flag; the
        // reconcile verifies it each tick.
    }

    @Override
    public void onStop(MinecraftServer server, WeeklyEventContext context, StopReason reason) {
        // A round that produced a winner keeps its winner+payout record; any other
        // ending clears them so nobody can collect a reward for it.
        if (reason != StopReason.COMPLETED) {
            winner = null;
            paidOut = false;
            state = State.AT_ORIGIN;
            carrier = null;
        }
        removeGroundFlags(server);
        this.runId = null;

        String reasonText = switch (reason) {
            case COMPLETED -> "dokončena";
            case CANCELLED -> "zrušena adminem";
            case SERVER_SHUTDOWN -> "server se vypíná";
            case ERROR -> "chyba";
            case SUPERSEDED -> "nahrazena jinou událostí";
        };
        server.getPlayerList().broadcastSystemMessage(
                Component.literal("§6[Flag Rush] §7Ukončena: " + reasonText + ".").withStyle(ChatFormatting.GOLD), false);
    }

    @Override
    public Object saveState() {
        JsonObject json = new JsonObject();
        json.addProperty("origin_x", origin == null ? 0 : origin.getX());
        json.addProperty("origin_y", origin == null ? 0 : origin.getY());
        json.addProperty("origin_z", origin == null ? 0 : origin.getZ());
        json.addProperty("target_x", target == null ? 0 : target.getX());
        json.addProperty("target_y", target == null ? 0 : target.getY());
        json.addProperty("target_z", target == null ? 0 : target.getZ());
        json.addProperty("target_radius", targetRadius);
        json.addProperty("state", state.name());
        json.addProperty("carrier", carrier == null ? "" : carrier.toString());
        json.addProperty("winner", winner == null ? "" : winner.toString());
        json.addProperty("paid_out", paidOut);
        return json;
    }

    @Override
    public void loadState(Object state) {
        JsonObject json = toJsonObject(state);
        this.targetRadius = json.has("target_radius") && !json.get("target_radius").isJsonNull()
                ? json.get("target_radius").getAsDouble() : this.targetRadius;
        if (this.targetRadius <= 0) {
            this.targetRadius = 3.0;
        }
        this.origin = new BlockPos(
                intOr(json, "origin_x", this.origin == null ? 0 : this.origin.getX()),
                intOr(json, "origin_y", this.origin == null ? 0 : this.origin.getY()),
                intOr(json, "origin_z", this.origin == null ? 0 : this.origin.getZ()));
        this.target = new BlockPos(
                intOr(json, "target_x", this.target == null ? 0 : this.target.getX()),
                intOr(json, "target_y", this.target == null ? 0 : this.target.getY()),
                intOr(json, "target_z", this.target == null ? 0 : this.target.getZ()));
        this.state = parseState(stringOr(json, "state", this.state.name()));
        this.carrier = parseUuid(stringOr(json, "carrier", ""));
        this.winner = parseUuid(stringOr(json, "winner", ""));
        this.paidOut = json.has("paid_out") && !json.get("paid_out").isJsonNull()
                && json.get("paid_out").getAsBoolean();
        if (isUnset(this.origin) && runId != null) {
            // Only a live round without coordinates is a problem: locations are
            // dynamic per round, so a restored run starts without them and the
            // reconcile restores the flag. With no run active there is nothing to warn.
            LOGGER.warn("Flag Rush: restored state without origin, reconcile will restore the flag");
        }
    }

    // ---------------------------------------------------------------- public hooks

    /**
     * Carrier died. A PvP kill transfers the flag to the killer; every other cause
     * (environment, void, /kill by the carrier themselves) returns it to origin.
     */
    public static void onPlayerDeath(ServerPlayer victim, ServerPlayer killer) {
        FlagRushEvent event = activeEvent();
        if (event != null && victim != null && victim.level() instanceof ServerLevel level) {
            event.handleCarrierDeath(victim, killer, level.getServer());
        }
    }

    /** Carrier left: the flag goes back to origin. */
    public static void onPlayerDisconnect(ServerPlayer player) {
        FlagRushEvent event = activeEvent();
        if (event != null && player != null && player.level() instanceof ServerLevel level) {
            event.handleCarrierDisconnect(player, level.getServer());
        }
    }

    public void handleCarrierDeath(ServerPlayer victim, ServerPlayer killer, MinecraftServer server) {
        if (carrier == null || !victim.getUUID().equals(carrier)) {
            return;
        }
        if (killer != null && !killer.getUUID().equals(victim.getUUID()) && !killer.hasDisconnected()) {
            transferTo(killer);
        } else {
            returnToOrigin(server);
        }
    }

    public void handleCarrierDisconnect(ServerPlayer player, MinecraftServer server) {
        if (carrier == null || !player.getUUID().equals(carrier)) {
            return;
        }
        // The flag would otherwise stay inside the offline player's inventory and
        // be adopted again as the carrier when they reconnect.
        removeFlagsFromPlayer(player);
        returnToOrigin(server);
    }

    /** The active Flag Rush event, or null when it is not the running event. */
    public static FlagRushEvent activeEvent() {
        if (LifeSteal.getWeeklyEventManager() == null) {
            return null;
        }
        Optional<WeeklyEvent> current = LifeSteal.getWeeklyEventManager().getActiveEvent()
                .map(WeeklyEventManager.ActiveEvent::getEvent);
        if (current.isPresent() && current.get() instanceof FlagRushEvent flagRush) {
            return flagRush;
        }
        return null;
    }

    // ---------------------------------------------------------------- state (test-visible)

    public State currentState() {
        return state;
    }

    public UUID currentCarrier() {
        return carrier;
    }

    public BlockPos originPos() {
        return origin;
    }

    public BlockPos targetPos() {
        return target;
    }

    public double targetRadiusValue() {
        return targetRadius;
    }

    public UUID winnerId() {
        return winner;
    }

    public boolean hasPaidOut() {
        return paidOut;
    }

    // ---------------------------------------------------------------- rules

    /**
     * Reconciles world state against the in-memory state.
     *
     * <p>Duplicate flags (in another player's inventory, or on the ground while a
     * carrier exists) are deleted; a missing flag is restored at origin so exactly
     * one valid flag always exists.
     */
    public void reconcile(MinecraftServer server) {
        if (runId == null) {
            return;
        }
        // 1. Any flag in the inventory of a non-carrier player is a duplicate.
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            if (player.getUUID().equals(carrier)) {
                continue;
            }
            if (hasFlagInInventory(player)) {
                removeFlagsFromPlayer(player);
                broadcast(server, "§c[Flag Rush] Vlajka byla nalezena u dalšího hráče a byla zlikvidována.");
                LOGGER.warn("Flag Rush: duplicate flag removed from {}", player.getName().getString());
            }
        }

        ServerPlayer holder = carrierPlayer(server, carrier);
        List<ItemEntity> groundFlags = findGroundFlags(server);
        if (holder != null) {
            // A flag on the ground while someone carries one is a duplicate.
            for (ItemEntity ground : groundFlags) {
                ground.discard();
            }
            groundFlags = List.of();
        }

        switch (state) {
            case CARRIED -> {
                if (holder != null) {
                    return;
                }
                if (!groundFlags.isEmpty()) {
                    // Transfer in progress: a PvP kill drops the flag before the
                    // killer picks it up, so the ground flag must survive the tick.
                    return;
                }
                // Carrier left or lost the flag: return to origin.
                returnToOrigin(server);
            }
            case AT_ORIGIN -> {
                if (holder != null) {
                    transferTo(holder);
                } else if (groundFlags.isEmpty()) {
                    spawnFlagAtOrigin(server);
                } else if (groundFlags.size() > 1) {
                    // More than one flag in the world is never valid.
                    for (ItemEntity ground : groundFlags.subList(1, groundFlags.size())) {
                        ground.discard();
                    }
                }
            }
            case MISSING -> {
                state = State.AT_ORIGIN;
                removeGroundFlags(server);
                spawnFlagAtOrigin(server);
            }
            default -> {
            }
        }
    }

    private boolean isInsideTarget(ServerPlayer player) {
        if (target == null) {
            return false;
        }
        return player.position().distanceToSqr(
                target.getX() + 0.5D, target.getY() + 0.5D, target.getZ() + 0.5D) <= targetRadius * targetRadius;
    }

    private void deliver(MinecraftServer server, ServerPlayer player, WeeklyEventContext context) {
        state = State.AT_ORIGIN;
        carrier = null;
        winner = player.getUUID();
        // The flag is consumed by the delivery: leaving it in the winner's
        // inventory would let reconcile hand it straight back to them.
        removeFlagsFromPlayer(player);
        removeGroundFlags(server);
        if (!paidOut) {
            payOut(player);
        }
        server.getPlayerList().broadcastSystemMessage(
                Component.literal("§6[Flag Rush] §aVítěz: §f" + player.getName().getString() + "§a! Odměna byla předána.")
                        .withStyle(ChatFormatting.GOLD), false);
        LOGGER.info("Flag Rush: {} delivered the flag (winner={})", player.getName().getString(), winner);
        // End the round; the manager stops the event with COMPLETED on the next tick.
        WeeklyEventManager manager = LifeSteal.getWeeklyEventManager();
        if (manager != null) {
            manager.stopCurrentEvent(server, StopReason.COMPLETED);
        }
        context.requestStop(StopReason.COMPLETED);
    }

    /**
     * Pays the winner exactly once: heart via the canonical creator, 2 diamond ore
     * and the exclusive champion sword. Anything that does not fit drops at the feet.
     */
    private void payOut(ServerPlayer player) {
        ItemStack heart = HeartItemUtil.createHeart(config, 1);
        ItemStack ore = new ItemStack(Items.DIAMOND_ORE, 2);
        ItemStack sword = FlagRushItems.createChampionSword();
        applyVanishingCurse(player, sword);

        boolean delivered = player.getInventory().add(heart.copy());
        delivered &= player.getInventory().add(ore.copy());
        delivered &= player.getInventory().add(sword.copy());
        if (!delivered) {
            player.drop(heart.copy(), false, net.minecraft.util.Prediction.SERVER_ONLY);
            player.drop(ore.copy(), false, net.minecraft.util.Prediction.SERVER_ONLY);
            player.drop(sword.copy(), false, net.minecraft.util.Prediction.SERVER_ONLY);
        }
        paidOut = true;
    }

    private static void applyVanishingCurse(ServerPlayer player, ItemStack stack) {
        var registry = player.registryAccess().lookupOrThrow(Registries.ENCHANTMENT);
        Optional<Holder.Reference<net.minecraft.world.item.enchantment.Enchantment>> holder =
                registry.get(Enchantments.VANISHING_CURSE);
        holder.ifPresent(reference -> EnchantmentHelper.updateEnchantments(stack, mutable -> mutable.upgrade(reference, 1)));
    }

    // ---------------------------------------------------------------- flag movement

    private void transferTo(ServerPlayer player) {
        state = State.CARRIED;
        carrier = player.getUUID();
        LOGGER.info("Flag Rush: flag transferred to {}", player.getName().getString());
    }

    private void returnToOrigin(MinecraftServer server) {
        state = State.AT_ORIGIN;
        carrier = null;
        // Whatever was on the ground (the death drop, in any dimension) is not the
        // flag anymore: exactly one flag must exist, back at the origin.
        removeGroundFlags(server);
        spawnFlagAtOrigin(server);
        LOGGER.info("Flag Rush: flag returned to origin");
    }

    // ---------------------------------------------------------------- world helpers

    private static boolean hasFlagInInventory(ServerPlayer player) {
        for (int slot = 0; slot < player.getInventory().getContainerSize(); slot++) {
            if (FlagRushItems.isFlag(player.getInventory().getItem(slot))) {
                return true;
            }
        }
        return false;
    }

    private static void removeFlagsFromPlayer(ServerPlayer player) {
        for (int slot = 0; slot < player.getInventory().getContainerSize(); slot++) {
            if (FlagRushItems.isFlag(player.getInventory().getItem(slot))) {
                player.getInventory().setItem(slot, ItemStack.EMPTY);
            }
        }
        player.getInventory().setChanged();
        player.containerMenu.broadcastChanges();
    }

    private ServerPlayer carrierPlayer(MinecraftServer server, UUID uuid) {
        if (uuid == null) {
            return null;
        }
        ServerPlayer player = server.getPlayerList().getPlayer(uuid);
        if (player == null || !hasFlagInInventory(player)) {
            return null;
        }
        return player;
    }

    /** Every flag entity in the world, in every dimension. */
    private static List<ItemEntity> findGroundFlags(MinecraftServer server) {
        List<ItemEntity> flags = new ArrayList<>();
        for (ServerLevel level : server.getAllLevels()) {
            for (Entity entity : level.getAllEntities()) {
                if (entity instanceof ItemEntity item && FlagRushItems.isFlag(item.getItem())) {
                    flags.add(item);
                }
            }
        }
        return flags;
    }

    private static void removeGroundFlags(MinecraftServer server) {
        for (ItemEntity flag : findGroundFlags(server)) {
            flag.discard();
        }
    }

    private void spawnFlagAtOrigin(MinecraftServer server) {
        if (origin == null) {
            LOGGER.warn("Flag Rush: origin is not configured, flag cannot be spawned");
            return;
        }
        ServerLevel level = server.overworld();
        ItemStack flag = FlagRushItems.createFlag(config);
        ItemEntity entity = new ItemEntity(level, origin.getX() + 0.5D, origin.getY() + 0.5D, origin.getZ() + 0.5D, flag);
        entity.setDefaultPickUpDelay();
        level.addFreshEntity(entity);
        state = State.AT_ORIGIN;
    }

    // ---------------------------------------------------------------- location selection

    /** Selected flag origin + delivery target for a round. */
    public static final class Locations {
        public final BlockPos origin;
        public final BlockPos target;
        public final double radius;

        public Locations(BlockPos origin, BlockPos target, double radius) {
            this.origin = origin;
            this.target = target;
            this.radius = radius;
        }
    }

    /** Flag and target horizontal distance must stay inside ~1400..1600 blocks. */
    private static final int TARGET_DISTANCE_MIN = 1400;
    private static final int TARGET_DISTANCE_MAX = 1600;
    /** Vanilla world bounds; positions outside are technically invalid. */
    private static final int WORLD_LIMIT = 29999984;

    private static final Random RANDOM = new Random();

    /**
     * Dynamically selects this round's locations:
     *
     * <ul>
     *   <li>Origin: the horizontal point that minimizes the worst-case travel to every
     *       online participant (not an arbitrary player's position).</li>
     *   <li>Target: a random direction ~1500 blocks away, clamped into world bounds.</li>
     * </ul>
     *
     * <p>Returns null when no valid pair can be built (no participants, or every
     * direction is out of the 1400..1600 window after clamping), so startup fails
     * loudly instead of inventing coordinates.
     */
    public Locations selectLocations(MinecraftServer server) {
        if (server == null) {
            return null;
        }
        ServerLevel level = server.overworld();
        List<ServerPlayer> players = server.getPlayerList().getPlayers();
        List<int[]> positions = new ArrayList<>();
        for (ServerPlayer player : players) {
            if (player == null || !player.isAlive()) {
                continue;
            }
            BlockPos pos = player.blockPosition();
            positions.add(new int[]{pos.getX(), pos.getZ()});
        }
        if (positions.isEmpty()) {
            return null;
        }

        int[] origin = balancedOrigin(positions);
        int[] horizontal = horizontalTarget(origin[0], origin[1]);
        if (horizontal == null) {
            return null;
        }

        BlockPos originPos = surface(level, origin[0], origin[1]);
        BlockPos targetPos = surface(level, horizontal[0], horizontal[1]);
        if (originPos == null || targetPos == null) {
            return null;
        }
        return new Locations(originPos, targetPos, configRadius());
    }

    /**
     * Horizontal point minimizing the maximum distance to every participant.
     *
     * <p>Exact 2D smallest-enclosing-circle center (emulating the circle double-clause
     * of Welzl's algorithm): it is the unique point whose worst-case horizontal distance
     * cannot be improved. With one player it degrades to that player's block position.
     */
    /** A horizontal circle used to reason about balanced positions. */
    static final class Circle {
        final double x;
        final double y;
        final double r;

        Circle(double x, double y, double r) {
            this.x = x;
            this.y = y;
            this.r = r;
        }

        boolean contains(double px, double pz) {
            return Math.hypot(px - x, pz - y) <= r + 1.0e-9;
        }
    }

    /**
     * Smallest circle enclosing every point, found by testing all candidate circles.
     *
     * <p>The optimum in 2D is always defined by two points (a diameter) or three
     * points (their circumcircle), so testing every candidate and keeping the
     * smallest valid one is exact. The player count per round is small, so the
     * cubic scan stays cheap.
     */
    static Circle smallestCircle(List<int[]> positions) {
        if (positions.isEmpty()) {
            throw new IllegalArgumentException("positions must not be empty");
        }
        int n = positions.size();
        if (n == 1) {
            return new Circle(positions.get(0)[0], positions.get(0)[1], 0);
        }

        List<Circle> candidates = new ArrayList<>();
        for (int i = 0; i < n; i++) {
            for (int j = i + 1; j < n; j++) {
                candidates.add(circleFromDiameter(positions.get(i), positions.get(j)));
            }
            for (int j = i + 1; j < n; j++) {
                for (int k = j + 1; k < n; k++) {
                    Circle circumscribed = circleFromCircumcircle(positions.get(i), positions.get(j), positions.get(k));
                    if (circumscribed != null) {
                        candidates.add(circumscribed);
                    }
                }
            }
        }

        Circle best = null;
        for (Circle candidate : candidates) {
            if (!enclosesAll(candidate, positions)) {
                continue;
            }
            if (best == null || candidate.r < best.r) {
                best = candidate;
            }
        }
        if (best == null) {
            // Defensive fallback: the mean is a valid enclosing point.
            double sumX = 0;
            double sumZ = 0;
            for (int[] p : positions) {
                sumX += p[0];
                sumZ += p[1];
            }
            double cx = sumX / n;
            double cz = sumZ / n;
            double r = 0;
            for (int[] p : positions) {
                r = Math.max(r, Math.hypot(p[0] - cx, p[1] - cz));
            }
            best = new Circle(cx, cz, r);
        }
        return best;
    }

    static Circle circleFromDiameter(int[] a, int[] b) {
        double cx = (a[0] + b[0]) / 2.0;
        double cz = (a[1] + b[1]) / 2.0;
        return new Circle(cx, cz, Math.hypot(a[0] - b[0], a[1] - b[1]) / 2.0);
    }

    /** Circumscribed circle of three points, or null when they are collinear. */
    static Circle circleFromCircumcircle(int[] a, int[] b, int[] c) {
        double ax = a[0];
        double az = a[1];
        double bx = b[0];
        double bz = b[1];
        double cx = c[0];
        double cz = c[1];
        double d = 2 * (ax * (bz - cz) + bx * (cz - az) + cx * (az - bz));
        if (Math.abs(d) < 1.0e-9) {
            return null;
        }
        double ux = ((ax * ax + az * az) * (bz - cz) + (bx * bx + bz * bz) * (cz - az) + (cx * cx + cz * cz) * (az - bz)) / d;
        double uz = ((ax * ax + az * az) * (cx - bx) + (bx * bx + bz * bz) * (ax - cx) + (cx * cx + cz * cz) * (bx - ax)) / d;
        return new Circle(ux, uz, Math.hypot(ax - ux, az - uz));
    }

    private static boolean enclosesAll(Circle circle, List<int[]> positions) {
        for (int[] p : positions) {
            if (!circle.contains(p[0], p[1])) {
                return false;
            }
        }
        return true;
    }

    static int[] balancedOrigin(List<int[]> positions) {
        if (positions.isEmpty()) {
            throw new IllegalArgumentException("positions must not be empty");
        }
        Circle circle = smallestCircle(positions);
        double x = circle.x;
        double z = circle.y;
        if (x == Math.rint(x) && z == Math.rint(z)) {
            return new int[]{(int) Math.rint(x), (int) Math.rint(z)};
        }
        // Keep the balance exact enough while staying on a whole block.
        return new int[]{(int) Math.floor(x), (int) Math.floor(z)};
    }

    /**
     * Random-direction target at a distance accepted as ~1500 blocks. {@code null}
     * means no direction yields a position inside world bounds.
     */
    static int[] horizontalTarget(int originX, int originZ) {
        int[] best = null;
        for (int angle = 0; angle < 360; angle += 15) {
            int distance = TARGET_DISTANCE_MIN + 1
                    + RANDOM.nextInt(TARGET_DISTANCE_MAX - TARGET_DISTANCE_MIN - 1);
            double radians = Math.toRadians(angle);
            int x = (int) Math.round(originX + Math.cos(radians) * distance);
            int z = (int) Math.round(originZ + Math.sin(radians) * distance);
            if (Math.abs(x) > WORLD_LIMIT || Math.abs(z) > WORLD_LIMIT) {
                continue;
            }
            double horizontal = Math.hypot(x - originX, z - originZ);
            if (horizontal < TARGET_DISTANCE_MIN || horizontal > TARGET_DISTANCE_MAX) {
                continue;
            }
            if (best == null || RANDOM.nextInt(4) == 0) {
                best = new int[]{x, z};
            }
        }
        return best;
    }

    /** Whole-block surface position, or null when technically outside the level. */
    private static BlockPos surface(ServerLevel level, int x, int z) {
        if (Math.abs(x) > WORLD_LIMIT || Math.abs(z) > WORLD_LIMIT) {
            return null;
        }
        int y = level.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING, x, z);
        return new BlockPos(x, y, z);
    }

    private double configRadius() {
        // The target is a fixed, single blocking coordinate: a small fixed radius
        // is enough to validate delivery without turning it into an area objective.
        return 3.0;
    }

    private static String describe(BlockPos pos) {
        return pos == null ? "není nastaveno" : pos.getX() + ", " + pos.getY() + ", " + pos.getZ();
    }

    // ---------------------------------------------------------------- json helpers

    private static JsonObject toJsonObject(Object state) {
        if (state instanceof JsonObject json) {
            return json;
        }
        if (state instanceof String text && !text.isBlank()) {
            try {
                JsonElement parsed = JsonParser.parseString(text);
                return parsed.isJsonObject() ? parsed.getAsJsonObject() : new JsonObject();
            } catch (RuntimeException ex) {
                return new JsonObject();
            }
        }
        return new JsonObject();
    }

    private static State parseState(String value) {
        try {
            return State.valueOf(value.trim().toUpperCase(Locale.ROOT));
        } catch (RuntimeException ex) {
            return State.AT_ORIGIN;
        }
    }

    private static UUID parseUuid(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        try {
            return UUID.fromString(value.trim());
        } catch (IllegalArgumentException ex) {
            return null;
        }
    }

    private static boolean isUnset(BlockPos pos) {
        return pos == null || (pos.getX() == 0 && pos.getY() == 0 && pos.getZ() == 0);
    }

    private static String stringOr(JsonObject json, String key, String fallback) {
        return json.has(key) && !json.get(key).isJsonNull() ? json.get(key).getAsString() : fallback;
    }

    private static int intOr(JsonObject json, String key, int fallback) {
        return json.has(key) && !json.get(key).isJsonNull() ? json.get(key).getAsInt() : fallback;
    }

    private static void broadcast(MinecraftServer server, String message) {
        server.getPlayerList().broadcastSystemMessage(
                Component.literal(message).withStyle(ChatFormatting.RED), false);
    }
}