package com.jarda.lifesteal.event;

import net.minecraft.server.MinecraftServer;

import java.util.Collection;
import java.util.Optional;
import java.util.UUID;

/**
 * Manages the lifecycle of weekly events.
 * Responsible for registering events, starting/stopping them, and tracking active events.
 * Only one weekly event can be active at a time.
 */
public interface WeeklyEventManager {

    /**
     * Applies a reloaded LifeSteal configuration without restarting the server.
     * Must be called after {@code /lifesteal reload} so the manager and every
     * registered event observe the new values.
     *
     * @param config the newly loaded configuration
     */
    void setConfig(com.jarda.lifesteal.config.LifeStealConfig config);

    /**
     * Registers a weekly event implementation.
     * Must be called during mod initialization before the event can be scheduled or started.
     *
     * @param event the event implementation to register
     * @throws IllegalStateException if an event with the same ID is already registered
     */
    void registerEvent(WeeklyEvent event);

    /**
     * Unregisters a weekly event.
     * Cannot unregister an event that is currently running.
     *
     * @param eventId the ID of the event to unregister
     * @return true if the event was unregistered, false if not found
     */
    boolean unregisterEvent(String eventId);

    /**
     * Gets a registered event by its ID.
     *
     * @param eventId the event ID
     * @return the event if registered, empty otherwise
     */
    Optional<WeeklyEvent> getEvent(String eventId);

    /**
     * Gets all registered events.
     */
    Collection<WeeklyEvent> getAllEvents();

    /**
     * Starts a weekly event by ID.
     * If another event is currently running, it will be stopped first (SUPERSEDED).
     *
     * @param server the server instance
     * @param eventId the ID of the event to start
     * @param durationTicks optional custom duration in ticks (null uses event default)
     * @return the run ID if started, empty if event not found or cannot start
     */
    Optional<UUID> startEvent(MinecraftServer server, String eventId, Long durationTicks);

    /**
     * Stops the currently running event, if any.
     *
     * @param server the server instance
     * @param reason the reason for stopping
     * @return true if an event was stopped, false if none was running
     */
    boolean stopCurrentEvent(MinecraftServer server, WeeklyEvent.StopReason reason);

    /**
     * Gets the currently running event, if any.
     */
    Optional<ActiveEvent> getActiveEvent();

    /**
     * Checks if any event is currently running.
     */
    boolean hasActiveEvent();

    /**
     * Called each server tick to update the active event.
     * This should be called from a ServerTickEvents callback.
     */
    void tick(MinecraftServer server);

    /**
     * Called when the server is starting up.
     * Initializes all registered events and loads persisted state.
     */
    void onServerStart(MinecraftServer server);

    /**
     * Called when the server is shutting down.
     * Stops the active event and saves state.
     */
    void onServerStop(MinecraftServer server);

    /**
     * Called when a player joins the server.
     * Adds the player to the active event's BossBar if an event is running.
     *
     * @param player the player who joined
     */
    void onPlayerJoin(net.minecraft.server.level.ServerPlayer player);

    /**
     * Called when a player respawns or changes dimension.
     * Re-adds the player to the active event's BossBar if an event is running.
     *
     * @param player the player who respawned
     */
    void onPlayerRespawn(net.minecraft.server.level.ServerPlayer player);

    /**
     * Represents an actively running weekly event instance.
     */
    interface ActiveEvent {
        /**
         * Gets the event implementation.
         */
        WeeklyEvent getEvent();

        /**
         * Gets the unique run ID for this event instance.
         */
        UUID getRunId();

        /**
         * Gets the tick when this event started.
         */
        long getStartTick();

        /**
         * Gets the configured duration in ticks (0 or negative = no timeout).
         */
        long getDurationTicks();

        /**
         * Gets the tick when this event will auto-expire, or 0 if no timeout.
         */
        long getExpiryTick();

        /**
         * Checks if this event has expired based on duration.
         */
        boolean isExpired(long currentTick);

        /**
         * Gets the remaining ticks until expiry, or 0 if expired or no timeout.
         */
        long getRemainingTicks(long currentTick);
    }
}