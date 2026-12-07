package com.jarda.lifesteal.event;

import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.Optional;
import java.util.UUID;

/**
 * Common interface for weekly events.
 * Each weekly event implementation must provide its own logic while adhering to this lifecycle.
 * Events are server-side only and must not require client modifications.
 */
public interface WeeklyEvent {
    Logger LOGGER = LoggerFactory.getLogger("lifesteal-weeklyevent");

    /**
     * Unique identifier for this event type.
     * Used for registration, persistence, and configuration.
     * Format: lowercase with underscores (e.g., "enchanted_weapons", "flag_rush")
     */
    String getId();

    /**
     * Human-readable display name for the event.
     * Used in player-facing messages and admin commands.
     */
    String getDisplayName();

    /**
     * Description of what this event does.
     * Used in help text and admin interfaces.
     */
    String getDescription();

    /**
     * Default duration in ticks (20 ticks = 1 second).
     * Individual events can override this based on their needs.
     * A value of 0 or negative means no automatic timeout (runs until manually stopped).
     */
    long getDefaultDurationTicks();

    /**
     * Called when the event is being initialized (server start or reload).
     * Use this to register event-specific listeners, load configuration, etc.
     * This is called before the event is ever started.
     */
    default void initialize(MinecraftServer server) {
        // Optional override
    }

    /**
     * Called when the event starts (scheduled or manual).
     * Implement event-specific startup logic here: spawn entities, modify world, announce to players, etc.
     *
     * @param server the server instance
     * @param context runtime context providing access to shared services
     */
    void onStart(MinecraftServer server, WeeklyEventContext context);

    /**
     * Called each server tick while the event is active.
     * Implement per-tick logic here: countdown timers, update boss bars, check win conditions, etc.
     *
     * @param server the server instance
     * @param context runtime context
     * @param currentTick the current server tick count
     */
    default void onTick(MinecraftServer server, WeeklyEventContext context, long currentTick) {
        // Optional override
    }

    /**
     * Called when an active event is restored from disk after a restart, instead of
     * {@link #onStart}. Restore does not create a new run, so events that applied
     * start-time effects to the world or to players (teams, scoreboards, per-player
     * state) must re-apply them here — they are gone with the old server process.
     *
     * @param server the server instance
     */
    default void onRestore(MinecraftServer server) {
        // Optional override
    }

    /**
     * Called when a player joins the server while this event is running.
     * Used by events that apply per-player state on join (e.g. Flag Rush delivery targets).
     * The default is a no-op; events override it when they need the hook.
     */
    default void onPlayerJoin(ServerPlayer player) {
        // Optional override
    }

    /**
     * Called when a player respawns (including cross-dimension respawns, which
     * replace the ServerPlayer instance) while this event is running.
     * The default is a no-op; events override it when they need the hook.
     */
    default void onPlayerRespawn(ServerPlayer player) {
        // Optional override
    }

    /**
     * Called when the event stops (completed, cancelled, or server shutdown).
     * Implement cleanup logic here: remove entities, clear boss bars, announce results, save state, etc.
     *
     * @param server the server instance
     * @param context runtime context
     * @param reason the reason this event stopped
     */
    void onStop(MinecraftServer server, WeeklyEventContext context, StopReason reason);

    /**
     * Checks if this event can start given current server conditions.
     * Return false to prevent the event from starting (e.g., not enough players online).
     *
     * @param server the server instance
     * @param context runtime context
     * @return true if the event can start, false otherwise
     */
    default boolean canStart(MinecraftServer server, WeeklyEventContext context) {
        return true;
    }

    /**
     * Saves event-specific persistent state.
     * Called during server shutdown or when the event stops.
     * Implement to save any data that must survive server restarts.
     *
     * @return JSON-serializable state object, or null if no state to save
     */
    default Object saveState() {
        return null;
    }

    /**
     * Loads event-specific persistent state.
     * Called during server start or when the event initializes.
     * Implement to restore any saved state.
     *
     * @param state the previously saved state object, or null if none
     */
    default void loadState(Object state) {
        // Optional override
    }

    /**
     * Reasons why a weekly event might stop.
     */
    enum StopReason {
        /** Event completed normally (duration expired or win condition met) */
        COMPLETED,
        /** Event was manually cancelled by admin */
        CANCELLED,
        /** Server is shutting down */
        SERVER_SHUTDOWN,
        /** Event failed due to an error */
        ERROR,
        /** Another event is starting (mutual exclusion) */
        SUPERSEDED
    }

    /**
     * Runtime context provided to events during their lifecycle.
     * Gives access to shared services without tight coupling.
     */
    interface WeeklyEventContext {
        /**
         * Gets the event manager for interacting with other events.
         */
        WeeklyEventManager getEventManager();

        /**
         * Gets the server instance.
         */
        MinecraftServer getServer();

        /**
         * Gets a unique run ID for this specific event instance.
         * Useful for tracking and debugging.
         */
        UUID getRunId();

        /**
         * Gets the configured duration for this run in ticks.
         */
        long getDurationTicks();

        /**
         * Gets the tick when this event started.
         */
        long getStartTick();

        /**
         * Checks if the event is currently running.
         */
        boolean isRunning();

        /**
         * Requests the event to stop with the given reason.
         * The event's onStop will be called asynchronously.
         */
        void requestStop(StopReason reason);
    }
}