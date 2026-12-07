package com.jarda.lifesteal.mixin;

import com.jarda.lifesteal.item.SmithingUpgrades;
import net.minecraft.world.inventory.SmithingMenu;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Server-side Smithing Table upgrades that vanilla datapack recipes cannot express:
 * the addition/template ingredients are our custom-data items, which ingredient JSON
 * cannot match. Mirrors the existing AnvilMenuMixin pattern.
 */
@Mixin(SmithingMenu.class)
public abstract class SmithingMenuMixin {

    @Inject(method = "createResult", at = @At("TAIL"))
    private void lifesteal$applyCustomUpgrades(CallbackInfo ci) {
        SmithingMenu menu = (SmithingMenu) (Object) this;

        ItemStack template = menu.getSlot(SmithingMenu.TEMPLATE_SLOT).getItem();
        ItemStack base = menu.getSlot(SmithingMenu.BASE_SLOT).getItem();
        ItemStack addition = menu.getSlot(SmithingMenu.ADDITIONAL_SLOT).getItem();

        // A vanilla recipe (netherite smithing on diamond armor with the netherite
        // template) fills the result slot first; our upgrades own the slot and
        // replace that vanilla result, matching the FireNegrit table recipe.
        ItemStack result = SmithingUpgrades.smithingResult(template, base, addition);
        if (result.isEmpty()) {
            return;
        }

        menu.getSlot(SmithingMenu.RESULT_SLOT).set(result);
        menu.broadcastChanges();
    }
}