package com.jarda.lifesteal.event;

import org.junit.jupiter.api.Test;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;

class DurationParserTest {

    @Test
    void testParseMinutes_Abbreviated() {
        Optional<Long> ticks = DurationParser.parse("60m");
        assertTrue(ticks.isPresent());
        assertEquals(60 * 60 * 20L, ticks.get()); // 60 minutes = 3600 seconds = 72000 ticks
    }

    @Test
    void testParseMinutes_Full() {
        Optional<Long> ticks = DurationParser.parse("60 minutes");
        assertTrue(ticks.isPresent());
        assertEquals(60 * 60 * 20L, ticks.get());
    }

    @Test
    void testParseMinute_Singular() {
        Optional<Long> ticks = DurationParser.parse("1 minute");
        assertTrue(ticks.isPresent());
        assertEquals(1 * 60 * 20L, ticks.get());
    }

    @Test
    void testParseMinutes_AbbreviatedMin() {
        Optional<Long> ticks = DurationParser.parse("30 min");
        assertTrue(ticks.isPresent());
        assertEquals(30 * 60 * 20L, ticks.get());
    }

    @Test
    void testParseHours_Abbreviated() {
        Optional<Long> ticks = DurationParser.parse("2h");
        assertTrue(ticks.isPresent());
        assertEquals(2 * 60 * 60 * 20L, ticks.get());
    }

    @Test
    void testParseHours_Full() {
        Optional<Long> ticks = DurationParser.parse("2 hours");
        assertTrue(ticks.isPresent());
        assertEquals(2 * 60 * 60 * 20L, ticks.get());
    }

    @Test
    void testParseHour_Singular() {
        Optional<Long> ticks = DurationParser.parse("1 hour");
        assertTrue(ticks.isPresent());
        assertEquals(1 * 60 * 60 * 20L, ticks.get());
    }

    @Test
    void testParseCaseInsensitive() {
        assertTrue(DurationParser.parse("60M").isPresent());
        assertTrue(DurationParser.parse("2H").isPresent());
        assertTrue(DurationParser.parse("30 Min").isPresent());
        assertTrue(DurationParser.parse("2 Hours").isPresent());
    }

    @Test
    void testParseWithWhitespace() {
        assertTrue(DurationParser.parse("  60m  ").isPresent());
        assertTrue(DurationParser.parse("  2 hours  ").isPresent());
    }

    @Test
    void testParseRejectsBareNumber() {
        assertFalse(DurationParser.parse("60").isPresent());
        assertFalse(DurationParser.parse("120").isPresent());
    }

    @Test
    void testParseRejectsZero() {
        assertFalse(DurationParser.parse("0m").isPresent());
        assertFalse(DurationParser.parse("0h").isPresent());
    }

    @Test
    void testParseRejectsNegative() {
        assertFalse(DurationParser.parse("-5m").isPresent());
        assertFalse(DurationParser.parse("-1h").isPresent());
    }

    @Test
    void testParseRejectsMalformed() {
        assertFalse(DurationParser.parse("60x").isPresent());
        assertFalse(DurationParser.parse("abc").isPresent());
        assertFalse(DurationParser.parse("").isPresent());
        assertFalse(DurationParser.parse(null).isPresent());
        assertFalse(DurationParser.parse("  ").isPresent());
    }

    @Test
    void testParseRejectsOverflow() {
        // More than 24 hours
        assertFalse(DurationParser.parse("25h").isPresent());
        assertFalse(DurationParser.parse("1441m").isPresent()); // > 24 hours
    }

    @Test
    void testFormatTicks() {
        // 72000 ticks = 1 hour = 3600 seconds
        String formatted = DurationParser.formatTicks(72000);
        assertTrue(formatted.contains("1h"));
        
        String formatted2 = DurationParser.formatTicks(3600 * 20); // 1 hour
        assertTrue(formatted2.contains("1h"));
        
        String formatted3 = DurationParser.formatTicks(60 * 20); // 1 minute
        assertTrue(formatted3.contains("1m"));
        
        String formatted4 = DurationParser.formatTicks(30 * 20); // 30 seconds
        assertTrue(formatted4.contains("30s"));
        
        // Test with hours and minutes
        String formatted5 = DurationParser.formatTicks(90 * 60 * 20); // 1.5 hours = 1h 30m
        assertTrue(formatted5.contains("1h"));
        assertTrue(formatted5.contains("30m"));
    }

    @Test
    void testFormatTicksZeroAndNegative() {
        assertEquals("nekonečno", DurationParser.formatTicks(0));
        assertEquals("nekonečno", DurationParser.formatTicks(-1));
    }
}