package com.jarda.lifesteal.mixin;

import com.jarda.lifesteal.item.FlagRushItems;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Prediction;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * The Flag Rush flag cannot be dropped by a player (Q key and the drop-all
 * key both funnel through {@code ServerPlayer.drop(ItemStack, boolean,
 * Prediction)}; death drops are handled by the event itself). Containers are
 * blocked through {@link com.jarda.lifesteal.item.HeartItemTransferRules}.
 */
@Mixin(ServerPlayer.class)
public abstract class FlagDropMixin {

    @Inject(method = "drop(Lnet/minecraft/world/item/ItemStack;ZLnet/minecraft/util/Prediction;)Lnet/minecraft/world/entity/item/ItemEntity;",
            at = @At("HEAD"), cancellable = true)
    private void lifesteal$blockFlagDrop(ItemStack stack, boolean dropAtFeet, Prediction prediction,
                                        CallbackInfoReturnable<ItemEntity> info) {
        if (FlagRushItems.isFlag(stack)) {
            info.setReturnValue(null);
        }
    }
}