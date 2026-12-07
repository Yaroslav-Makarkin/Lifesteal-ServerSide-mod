package com.jarda.lifesteal.combat;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class HeartMathTest {
    @Test
    void addClampsLargeValuesWithoutOverflow() {
        assertEquals(20, HeartMath.add(10, Integer.MAX_VALUE, 1, 20));
    }

    @Test
    void removeClampsLargeValuesWithoutOverflow() {
        assertEquals(1, HeartMath.remove(10, Integer.MAX_VALUE, 1, 20));
    }

    @Test
    void clampUsesBothConfiguredBounds() {
        assertEquals(30, HeartMath.clamp(10, 30, 40));
        assertEquals(40, HeartMath.clamp(50, 30, 40));
        assertEquals(512, HeartMath.MAX_SUPPORTED_HEARTS);
    }

    @Test
    void configuredKillRewardIsIndependentOfActualHeartLossExceptAtMinimum() {
        assertEquals(1, HeartMath.rewardForPlayerKill(10, 1, 1));
        assertEquals(0, HeartMath.rewardForPlayerKill(1, 1, 1));
        assertEquals(0, HeartMath.rewardForPlayerKill(10, 1, 0));
    }
}
