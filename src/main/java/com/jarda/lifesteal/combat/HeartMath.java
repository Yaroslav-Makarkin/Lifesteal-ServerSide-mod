package com.jarda.lifesteal.combat;

public final class HeartMath {
    public static final int MAX_SUPPORTED_HEARTS = 512;

    private HeartMath() {}

    public static int clamp(long hearts, int minHearts, int maxHearts) {
        return (int) Math.max(minHearts, Math.min((long) maxHearts, hearts));
    }

    public static int add(int hearts, int amount, int minHearts, int maxHearts) {
        return clamp((long) hearts + amount, minHearts, maxHearts);
    }

    public static int remove(int hearts, int amount, int minHearts, int maxHearts) {
        return clamp((long) hearts - amount, minHearts, maxHearts);
    }

    public static int rewardForPlayerKill(int victimHearts, int minHearts, int rewardValue) {
        return victimHearts <= minHearts ? 0 : Math.max(0, rewardValue);
    }
}
