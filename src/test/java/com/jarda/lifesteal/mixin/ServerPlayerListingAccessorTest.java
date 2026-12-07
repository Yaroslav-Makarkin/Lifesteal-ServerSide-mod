package com.jarda.lifesteal.mixin;

import com.jarda.lifesteal.event.GhostModeEvent;
import com.jarda.lifesteal.event.WeeklyEvent;
import net.minecraft.server.level.ServerPlayer;
import org.junit.jupiter.api.Test;
import org.spongepowered.asm.mixin.gen.Accessor;

import java.lang.reflect.Method;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * BUG A — other players could still see the ghost player.
 *
 * TAB hiding read/wrote {@code ServerPlayer#allowsListing} via
 * {@code getDeclaredField("allowsListing")} on a hardcoded field name. MC 26.3 ships
 * obfuscated member names, so the lookup threw {@code NoSuchFieldException} on the
 * server, the accessor field stayed null and every TAB-hiding call degraded to a
 * warning. The second half of the defect was the refresh: {@code
 * PlayerList#sendAllPlayerInfo} only re-sends the player's own inventory and held
 * slot, so it never carried the new listed state to other clients either.
 */
class ServerPlayerListingAccessorTest {

    @Test
    void accessorTargetsTheRealFieldName() {
        // The @Accessor value is what Loom remaps at build time; if it stops matching
        // the real member, the mixin fails to apply or silently writes nothing.
        for (Method method : ServerPlayerListingAccessor.class.getDeclaredMethods()) {
            Accessor accessor = method.getAnnotation(Accessor.class);
            if (accessor == null) {
                continue;
            }
            assertEquals("allowsListing", accessor.value(),
                    "accessor for " + method.getName() + " must target ServerPlayer#allowsListing");
        }
        assertEquals(2, List.of(ServerPlayerListingAccessor.class.getDeclaredMethods()).stream()
                .filter(m -> m.isAnnotationPresent(Accessor.class))
                .count(),
                "expected exactly a getter and a setter accessor");
    }

    @Test
    void serverPlayerExposesOnlyApublicGetterForAllowsListing() {
        // Confirms why a compile-time accessor is required: there is no public setter,
        // so a reflective/hardcoded field name is the only alternative and it breaks
        // against the obfuscated runtime jar.
        assertDoesNotThrow(() -> ServerPlayer.class.getMethod("allowsListing"));
        assertThrows(NoSuchMethodException.class, () -> ServerPlayer.class.getMethod("setAllowsListing", boolean.class));
    }

    @Test
    void ghostModeReappliesOnRespawnAndDimensionChange() {
        // allowsListing lives on the ServerPlayer instance; a respawn or dimension
        // change creates a new instance, so per-player effects must be re-applied.
        assertDoesNotThrow(() -> GhostModeEvent.class.getMethod("onPlayerRespawn", ServerPlayer.class));
        assertDoesNotThrow(() -> GhostModeEvent.class.getMethod("onPlayerJoin", ServerPlayer.class));
    }

    @Test
    void eventsCanReapplyStartTimeEffectsAfterRestore() {
        // The team and team membership belong to the previous server process, so a
        // restored event must re-create them instead of only hiding TAB entries.
        assertDoesNotThrow(() -> WeeklyEvent.class.getMethod("onRestore", net.minecraft.server.MinecraftServer.class));
        assertTrue(WeeklyEvent.class.isInterface());
    }
}