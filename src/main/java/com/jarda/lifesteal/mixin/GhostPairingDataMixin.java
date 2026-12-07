package com.jarda.lifesteal.mixin;

import com.jarda.lifesteal.event.GhostVisibilityHelper;
import net.minecraft.server.level.ServerEntity;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Clears equipment for a new observer when they start tracking a ghost mode player.
 * Injects at TAIL of {@link ServerEntity#addPairing(ServerPlayer)}.
 * The pairing bundle (including REAL equipment via sendPairingData) has already been
 * sent when this TAIL runs, so our empty equipment packet goes after it and wins.
 */
@Mixin(ServerEntity.class)
public abstract class GhostPairingDataMixin {

    @Shadow
    private Entity entity;

    @Inject(method = "addPairing", at = @At("TAIL"), remap = true)
    private void onAddPairing(ServerPlayer player, CallbackInfo ci) {
        // The tracked entity is available via the shadow field
        if (!(entity instanceof ServerPlayer ghost)) {
            return;
        }
        if (!GhostVisibilityHelper.isGhostModePlayer(ghost)) {
            return;
        }
        // Don't send to the ghost themselves
        if (player == ghost) {
            return;
        }
        GhostVisibilityHelper.sendEmptyEquipmentToObserver(ghost, player);
    }
}