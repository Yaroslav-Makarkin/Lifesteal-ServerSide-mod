package com.jarda.lifesteal.mixin;

import com.jarda.lifesteal.event.LuckOfTheLavaAnvil;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AnvilMenu;
import net.minecraft.world.inventory.DataSlot;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(net.minecraft.world.inventory.AnvilMenu.class)
public abstract class AnvilMenuMixin {
    @Shadow private int repairItemCountCost;
    @Shadow private DataSlot cost;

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

        // FireNegrit armor + enchanted book: Fire Protection and regular Protection together.
// Vanilla treats them as mutually exclusive, so this custom result is the way to apply both,
// and applying one must never silently discard the other.
        if (com.jarda.lifesteal.item.LavaFishingItems.isFireNegritArmor(left)) {
            Player anvilPlayer = ((ItemCombinerMenuAccessor) (Object) this).lifesteal$getPlayer();
            net.minecraft.core.RegistryAccess access = anvilPlayer.registryAccess();
            int bookLevel = com.jarda.lifesteal.item.FireNegritEnchanting.bookFireProtectionLevel(right, access);
            int bookProtection = com.jarda.lifesteal.item.FireNegritEnchanting.bookProtectionLevel(right, access);
            ItemStack fireNegrit = com.jarda.lifesteal.item.FireNegritEnchanting.anvilUpgrade(left, right, bookLevel, bookProtection);
            if (!fireNegrit.isEmpty()) {
                anvil.getSlot(2).set(fireNegrit);
                repairItemCountCost = 5;
                if (this.cost != null) {
                    this.cost.set(5);
                }
                anvil.broadcastChanges();
                return;
            }
        }

        // Luck of the Lava: kniha + prut, nebo dve knihy stejne urovne
        ItemStack custom = LuckOfTheLavaAnvil.anvilResult(left, right);
        if (!custom.isEmpty()) {
            anvil.getSlot(2).set(custom);
            int produced = LuckOfTheLavaAnvil.producedLevel(left, right);
            int anvilCost = LuckOfTheLavaAnvil.anvilCost(produced);
            repairItemCountCost = anvilCost;
            if (this.cost != null) {
                this.cost.set(anvilCost);
            }
            anvil.broadcastChanges();
        }
    }
}
