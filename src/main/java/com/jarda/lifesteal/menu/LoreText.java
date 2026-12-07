package com.jarda.lifesteal.menu;

import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Placeholder substitution for configured menu lore.
 *
 * {@code custom_items.json} stores lines such as {@code "Kámen: {stone_amount} za
 * {stone_price} rudy"}; every builder substitutes the same set of names, so the
 * mapping lives here once instead of being duplicated per builder.
 */
final class LoreText {

    private LoreText() {}

    /**
     * Replaces every {@code {name}} placeholder with its value. Placeholders with
     * no supplied value are left untouched, which is visible in game and easy to
     * report, rather than silently dropped.
     */
    static String substitute(String line, Map<String, String> values) {
        String result = line;
        for (Map.Entry<String, String> entry : values.entrySet()) {
            result = result.replace("{" + entry.getKey() + "}", entry.getValue());
        }
        return result;
    }

    static List<String> substituteAll(List<String> lines, Map<String, String> values) {
        return lines.stream().map(line -> substitute(line, values)).toList();
    }

    /**
     * Builds an insertion-ordered value map from alternating name/value pairs.
     */
    static Map<String, String> values(String... namesAndValues) {
        if (namesAndValues.length % 2 != 0) {
            throw new IllegalArgumentException("Expected alternating name/value pairs");
        }
        Map<String, String> values = new LinkedHashMap<>();
        for (int i = 0; i < namesAndValues.length; i += 2) {
            values.put(namesAndValues[i], namesAndValues[i + 1]);
        }
        return values;
    }
}