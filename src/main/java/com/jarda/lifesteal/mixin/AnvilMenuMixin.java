package com.jarda.lifesteal.mixin;

import net.minecraft.world.inventory.AnvilMenu;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(net.minecraft.world.inventory.AnvilMenu.class)
public abstract class AnvilMenuMixin {
    @Inject(method = "createResult", at = @At("TAIL"), cancellable = true)
    private void lifesteal$blockKitModification(CallbackInfo ci) {
        net.minecraft.world.inventory.AnvilMenu anvil = (net.minecraft.world.inventory.AnvilMenu) (Object) this;
        
        // Zkontrolujeme levý vstupní slot
        net.minecraft.world.item.ItemStack left = anvil.getSlot(0).getItem();
        if (com.jarda.lifesteal.menu.KitFactory.isKitItem(left)) {
            anvil.getSlot(2).set(net.minecraft.world.item.ItemStack.EMPTY); // vyprázdní výsledný slot, ne vstupní
            anvil.broadcastChanges();
            return;
        }
        
        // Zkontrolujeme pravý vstupní slot
        net.minecraft.world.item.ItemStack right = anvil.getSlot(1).getItem();
        if (com.jarda.lifesteal.menu.KitFactory.isKitItem(right)) {
            anvil.getSlot(2).set(net.minecraft.world.item.ItemStack.EMPTY); // vyprázdní výsledný slot, ne vstupní
            anvil.broadcastChanges();
            return;
        }
    }
}
