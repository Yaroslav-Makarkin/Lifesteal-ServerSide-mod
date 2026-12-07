package com.jarda.lifesteal.event;

import net.minecraft.network.chat.Component;
import net.minecraft.ChatFormatting;

import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Parses duration strings with explicit units into ticks (20 ticks = 1 second).
 * Supported formats: "60m", "60 minutes", "2h", "2 hours".
 * Bare numbers without units are NOT accepted.
 */
public final class DurationParser {

    // 20 ticks per second
    private static final long TICKS_PER_SECOND = 20L;
    private static final long TICKS_PER_MINUTE = TICKS_PER_SECOND * 60L;
    private static final long TICKS_PER_HOUR = TICKS_PER_MINUTE * 60L;

    // Max reasonable duration: 24 hours in ticks
    private static final long MAX_TICKS = TICKS_PER_HOUR * 24L;

    // Regex pattern for duration parsing:
    // - Optional whitespace
    // - Number (positive integer)
    // - Optional whitespace
    // - Unit (m, min, minute, minutes, h, hour, hours)
    // - Optional whitespace
    private static final Pattern DURATION_PATTERN = Pattern.compile(
            "^\\s*(\\d+)\\s*(m|min|minute|minutes|h|hour|hours)\\s*$",
            Pattern.CASE_INSENSITIVE
    );

    private DurationParser() {}

    /**
     * Parses a duration string into ticks.
     *
     * @param input the duration string (e.g., "60m", "2h", "30 minutes", "1 hour")
     * @return Optional containing ticks if valid, empty if invalid
     */
    public static Optional<Long> parse(String input) {
        if (input == null || input.isBlank()) {
            return Optional.empty();
        }

        Matcher matcher = DURATION_PATTERN.matcher(input.trim());
        if (!matcher.matches()) {
            return Optional.empty();
        }

        String numberStr = matcher.group(1);
        String unit = matcher.group(2).toLowerCase();

        long value;
        try {
            value = Long.parseLong(numberStr);
        } catch (NumberFormatException e) {
            return Optional.empty();
        }

        if (value <= 0) {
            return Optional.empty();
        }

        long ticks;
        switch (unit) {
            case "m":
            case "min":
            case "minute":
            case "minutes":
                // Check for overflow
                if (value > Long.MAX_VALUE / TICKS_PER_MINUTE) {
                    return Optional.empty();
                }
                ticks = value * TICKS_PER_MINUTE;
                break;
            case "h":
            case "hour":
            case "hours":
                if (value > Long.MAX_VALUE / TICKS_PER_HOUR) {
                    return Optional.empty();
                }
                ticks = value * TICKS_PER_HOUR;
                break;
            default:
                return Optional.empty();
        }

        if (ticks > MAX_TICKS || ticks <= 0) {
            return Optional.empty();
        }

        return Optional.of(ticks);
    }

    /**
     * Parses a duration string or throws an exception with a user-friendly message.
     *
     * @param input the duration string
     * @param source the command source for sending failure messages
     * @return ticks if valid
     * @throws IllegalArgumentException if invalid (message already sent to source)
     */
    public static long parseOrFail(String input, net.minecraft.commands.CommandSourceStack source) {
        Optional<Long> ticks = parse(input);
        if (ticks.isEmpty()) {
            source.sendFailure(Component.literal("§cNeplatná délka: '" + input + "'. Použijte formát jako '60m', '60 minutes', '2h' nebo '2 hours'. Číslo bez jednotky není povoleno.").withStyle(ChatFormatting.RED));
            throw new IllegalArgumentException("Invalid duration: " + input);
        }
        return ticks.get();
    }

    /**
     * Formats ticks into a human-readable string (for display).
     */
    public static String formatTicks(long ticks) {
        if (ticks <= 0) {
            return "nekonečno";
        }
        long hours = ticks / TICKS_PER_HOUR;
        long remaining = ticks % TICKS_PER_HOUR;
        long minutes = remaining / TICKS_PER_MINUTE;
        long seconds = (remaining % TICKS_PER_MINUTE) / TICKS_PER_SECOND;

        StringBuilder sb = new StringBuilder();
        if (hours > 0) {
            sb.append(hours).append("h ");
        }
        if (minutes > 0 || hours > 0) {
            sb.append(minutes).append("m ");
        }
        if (seconds > 0 || (hours == 0 && minutes == 0)) {
            sb.append(seconds).append("s");
        }
        return sb.toString().trim();
    }
}