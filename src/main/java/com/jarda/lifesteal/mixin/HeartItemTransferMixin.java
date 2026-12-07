package com.jarda.lifesteal.mixin;

import com.jarda.lifesteal.item.HeartItemTransferRules;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.HopperBlockEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.Container;
import net.minecraft.core.Direction;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(Slot.class)
abstract class HeartItemTransferMixin {
    @Inject(method = "mayPlace", at = @At("HEAD"), cancellable = true)
    private void lifesteal$preventHeartStorage(ItemStack stack, CallbackInfoReturnable<Boolean> cir) {
        Slot slot = (Slot) (Object) this;
        if (!HeartItemTransferRules.mayEnterSlot(stack, slot.container instanceof Inventory)) cir.setReturnValue(false);
    }
}

@Mixin(HopperBlockEntity.class)
abstract class HeartItemHopperMixin {
    @Inject(method = "addItem(Lnet/minecraft/world/Container;Lnet/minecraft/world/entity/item/ItemEntity;)Z", at = @At("HEAD"), cancellable = true)
    private static void lifesteal$preventHeartPickup(Container container, ItemEntity entity, CallbackInfoReturnable<Boolean> cir) {
        if (!HeartItemTransferRules.mayEnterHopper(entity.getItem())) cir.setReturnValue(false);
    }

    @Inject(method = "addItem(Lnet/minecraft/world/Container;Lnet/minecraft/world/Container;Lnet/minecraft/world/item/ItemStack;Lnet/minecraft/core/Direction;)Lnet/minecraft/world/item/ItemStack;", at = @At("HEAD"), cancellable = true)
    private static void lifesteal$preventHeartTransfer(Container from, Container to, ItemStack stack, Direction direction, CallbackInfoReturnable<ItemStack> cir) {
        if (!HeartItemTransferRules.mayEnterHopper(stack)) cir.setReturnValue(stack);
    }
}
