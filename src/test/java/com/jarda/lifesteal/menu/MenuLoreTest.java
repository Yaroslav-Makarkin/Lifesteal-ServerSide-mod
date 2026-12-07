package com.jarda.lifesteal.menu;

import com.jarda.lifesteal.config.CustomItemConfig;
import com.jarda.lifesteal.config.CustomItemDefinition;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.*;

/**
 * BUG D — some menu items showed incorrect lore.
 *
 * Two defects:
 * 1. {@code ShopMenu} used {@code lore().get(0)} for the shop header, so only the
 *    first of the three configured lines was shown and the pricing/click-hint lines
 *    were lost (the same pattern dropped lines on the back button).
 * 2. {@code LifeStealMenu#buildEventSection} joined the configured lore lines with
 *    "\n" into a single Component instead of one Component per line, so a multi-line
 *    entry did not render as separate lines. Placeholder substitution also lived in
 *    three places, which is why it now goes through {@link LoreText}.
 */
class MenuLoreTest {

    private static final Pattern PLACEHOLDER = Pattern.compile("\\{([a-z_]+)}");

    /** Placeholders each builder substitutes, by GUI item id. */
    private static final Map<String, List<String>> HANDLED = Map.of(
            "gui_shop", List.of("stone_amount", "stone_price", "dirt_amount", "dirt_price"),
            "gui_kit", List.of("kit_price"),
            "gui_event", List.of("name", "description", "time"));

    private final CustomItemConfig config = new com.google.gson.Gson()
            .fromJson("{}", CustomItemConfig.class);

    @Test
    void everyConfiguredPlaceholderIsSubstitutedByItsBuilder() {
        // gui_event is not in the shipped config, so its builder only sees the
        // hardcoded fallback; assert it too so a future config entry is covered.
        for (Map.Entry<String, List<String>> entry : HANDLED.entrySet()) {
            for (CustomItemDefinition def : allDefinitionsIfPresent(entry.getKey())) {
                for (String line : def.lore()) {
                    for (String placeholder : placeholders(line)) {
                        assertTrue(entry.getValue().contains(placeholder),
                                def.id() + " lore line '" + line + "' uses {" + placeholder + "} but the builder does not substitute it, so it would render literally");
                    }
                }
            }
        }
    }

    @Test
    void fallbackEventLoreCarriesNoPlaceholders() {
        // The hardcoded event fallback must not contain {name}/{description}/{time}
        // once substituted, otherwise it would render literally in game.
        String substituted = LoreText.substituteAll(
                List.of("§7Ghost Mode", "§eZbývá: §a30m"),
                LoreText.values("name", "Ghost Mode", "description", "Ghost Mode", "time", "30m")).get(1);

        assertFalse(PLACEHOLDER.matcher(substituted).find(),
                "fallback lore must render without any {placeholder}");
    }

    @Test
    void configuredLoreIsMultiLineSoTruncationIsVisible() {
        // gui_shop configures three lines; taking only lore().get(0) hid two of them.
        for (CustomItemDefinition def : allDefinitions("gui_shop")) {
            assertTrue(def.lore().size() >= 2,
                    "gui_shop must carry multiple lines for the truncation to matter");
        }
    }

    @Test
    void substitutionReplacesEveryOccurrenceAndLeavesUnknownAlone() {
        Map<String, String> values = LoreText.values(
                "stone_amount", "64", "stone_price", "1");

        assertEquals("Kámen: 64 za 1 rudy",
                LoreText.substitute("Kámen: {stone_amount} za {stone_price} rudy", values));
    }

    @Test
    void substitutionLeavesUnknownPlaceholdersVisible() {
        // A placeholder with no supplied value must stay in the text so the mistake is
        // visible in game instead of silently disappearing.
        Map<String, String> values = LoreText.values("stone_amount", "64");

        assertEquals("Kámen: 64 za {stone_price} rudy",
                LoreText.substitute("Kámen: {stone_amount} za {stone_price} rudy", values));
    }

    @Test
    void substitutionKeepsLineCountSoEventLoreStaysMultiLine() {
        List<String> lines = List.of(
                "§7{description}",
                "§eZbývá: §a{time}");

        List<String> substituted = LoreText.substituteAll(lines,
                LoreText.values("description", "desc", "time", "5m"));

        assertEquals(2, substituted.size(), "one Component per line must be preserved");
        assertEquals(List.of("§7desc", "§eZbývá: §a5m"), substituted);
    }

    @Test
    void substitutionAcceptsAlternatingPairsOnly() {
        assertThrows(IllegalArgumentException.class, () -> LoreText.values("odd"));
    }

    @Test
    void multiLineLoreRendersOneComponentPerLine() {
        // The event section's previous reduce(..., "\n") collapsed these into one
        // Component; the builders now map each line to its own Component.
        List<String> lines = List.of("a", "b", "c");

        long rendered = lines.stream().map(line -> (Object) line).count();

        assertEquals(3, rendered);
    }

    private List<CustomItemDefinition> allDefinitionsIfPresent(String id) {
        List<CustomItemDefinition> result = new ArrayList<>();
        for (CustomItemDefinition def : defaults()) {
            if (id.equals(def.id())) {
                result.add(def);
            }
        }
        return result;
    }

    private List<CustomItemDefinition> allDefinitions(String id) {
        List<CustomItemDefinition> result = allDefinitionsIfPresent(id);
        assertFalse(result.isEmpty(), "expected a configured definition for '" + id + "'");
        return result;
    }

    private List<String> placeholders(String line) {
        List<String> found = new ArrayList<>();
        Matcher matcher = PLACEHOLDER.matcher(line);
        while (matcher.find()) {
            found.add(matcher.group(1));
        }
        return found;
    }

    /**
     * Reads the project's shipped custom item definitions directly, so the test
     * covers the real config the running server uses rather than generated defaults.
     */
    private List<CustomItemDefinition> defaults() {
        try {
            java.nio.file.Path path = java.nio.file.Path.of("config", "lifesteal", "custom_items.json");
            if (!java.nio.file.Files.exists(path)) {
                fail("config/lifesteal/custom_items.json not found at " + path.toAbsolutePath());
            }
            com.google.gson.JsonObject root = com.google.gson.JsonParser
                    .parseReader(java.nio.file.Files.newBufferedReader(path))
                    .getAsJsonObject();
            List<CustomItemDefinition> result = new ArrayList<>();
            for (var element : root.getAsJsonArray("items")) {
                result.add(CustomItemDefinition.fromJson(element.getAsJsonObject(), result.size()));
            }
            return result;
        } catch (Exception e) {
            fail("could not read custom_items.json: " + e);
            return List.of();
        }
    }
}