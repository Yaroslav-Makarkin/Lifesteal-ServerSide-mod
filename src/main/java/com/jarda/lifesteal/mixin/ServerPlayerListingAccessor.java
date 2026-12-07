package com.jarda.lifesteal.mixin;

import net.minecraft.server.level.ServerPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/**
 * Accessor for {@code ServerPlayer#allowsListing}, the field that controls whether
 * a player is listed in the client TAB/player list. MC 26.3 exposes only a public
 * getter, so Ghost Mode needs this accessor to write it.
 *
 * A compile-time {@code @Accessor} is used instead of a runtime
 * {@code getDeclaredField("allowsListing")} because the field is obfuscated in
 * production and a hardcoded field name only resolves in a development
 * environment — Ghost Mode's TAB hiding silently never applied on the server.
 */
@Mixin(ServerPlayer.class)
public interface ServerPlayerListingAccessor {

    @Accessor("allowsListing")
    void lifesteal$setAllowsListing(boolean allowsListing);

    @Accessor("allowsListing")
    boolean lifesteal$getAllowsListing();
}