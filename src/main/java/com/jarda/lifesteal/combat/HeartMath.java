package com.jarda.lifesteal.combat;

public final class HeartMath {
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
}
