package com.jarda.lifesteal.event;

import net.minecraft.server.MinecraftServer;

import java.util.Collection;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Registry of available weekly event implementations.
 * This is a simple container for event implementations that can be registered with the EventManager.
 * Individual event implementations should register themselves here during mod initialization.
 */
public final class WeeklyEventRegistry {

    private final Map<String, WeeklyEvent> events = new ConcurrentHashMap<>();

    private WeeklyEventRegistry() {}

    /**
     * Gets the singleton instance.
     */
    public static WeeklyEventRegistry getInstance() {
        return Holder.INSTANCE;
    }

    /**
     * Registers an event implementation.
     * Should be called during mod initialization (e.g., in LifeSteal.onInitialize()).
     *
     * @param event the event to register
     * @throws IllegalStateException if an event with the same ID is already registered
     */
    public void register(WeeklyEvent event) {
        String id = event.getId();
        if (id == null || id.isBlank()) {
            throw new IllegalArgumentException("Event ID cannot be null or blank");
        }
        WeeklyEvent existing = events.putIfAbsent(id, event);
        if (existing != null) {
            throw new IllegalStateException("Event with ID '" + id + "' is already registered: " + existing.getClass().getName());
        }
    }

    /**
     * Unregisters an event by ID.
     *
     * @param eventId the event ID
     * @return the unregistered event, or null if not found
     */
    public WeeklyEvent unregister(String eventId) {
        return events.remove(eventId);
    }

    /**
     * Gets an event by ID.
     */
    public Optional<WeeklyEvent> get(String eventId) {
        return Optional.ofNullable(events.get(eventId));
    }

    /**
     * Gets all registered events.
     */
    public Collection<WeeklyEvent> getAll() {
        return events.values();
    }

    /**
     * Gets the number of registered events.
     */
    public int size() {
        return events.size();
    }

    /**
     * Checks if an event with the given ID is registered.
     */
    public boolean contains(String eventId) {
        return events.containsKey(eventId);
    }

    /**
     * Initializes all registered events.
     * Called during server startup.
     */
    public void initializeAll(MinecraftServer server) {
        for (WeeklyEvent event : events.values()) {
            try {
                event.initialize(server);
            } catch (Exception e) {
                WeeklyEvent.LOGGER.error("Failed to initialize weekly event '{}': {}", event.getId(), e.getMessage(), e);
            }
        }
    }

    /**
     * Clears all registered events.
     * Primarily for testing.
     */
    void clear() {
        events.clear();
    }

    private static class Holder {
        private static final WeeklyEventRegistry INSTANCE = new WeeklyEventRegistry();
    }
}