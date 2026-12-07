package com.jarda.lifesteal.mixin;

import com.jarda.lifesteal.event.GhostVisibilityHelper;
import com.mojang.datafixers.util.Pair;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.List;

/**
 * Clears equipment slots for observers when a ghost mode player changes equipment.
 * Injects at TAIL of {@link LivingEntity#updatePlayersWithNewEquipment} so vanilla
 * logic runs first (computes the diff, sends real equipment to observers), then we
 * override with empty stacks for the same changed slots.
 */
@Mixin(LivingEntity.class)
public abstract class GhostEquipmentSyncMixin {

    @Inject(method = "updatePlayersWithNewEquipment", at = @At("TAIL"), remap = true)
    private void onEquipmentChanged(net.minecraft.server.level.ServerLevel level,
                                    List<Pair<EquipmentSlot, ItemStack>> itemsToSend,
                                    CallbackInfo ci) {
        // The 'this' instance is the LivingEntity whose equipment changed
        LivingEntity entity = (LivingEntity) (Object) this;

        // Only apply to ServerPlayer participants in ghost mode
        if (!(entity instanceof ServerPlayer ghost)) {
            return;
        }
        if (!GhostVisibilityHelper.isGhostModePlayer(ghost)) {
            return;
        }

        // Build empty slots for the same changed slots (preserve slot, replace stack with EMPTY)
        List<Pair<EquipmentSlot, ItemStack>> emptySlots =
                GhostVisibilityHelper.emptyChangedSlots(itemsToSend);

        if (!emptySlots.isEmpty()) {
            GhostVisibilityHelper.sendEquipmentToObservers(ghost, emptySlots);
        }
    }
}