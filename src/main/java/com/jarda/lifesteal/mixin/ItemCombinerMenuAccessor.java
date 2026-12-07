package com.jarda.lifesteal.mixin;

import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ItemCombinerMenu;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/**
 * {@code player} lives on {@link ItemCombinerMenu}, not on a specific menu
 * such as the anvil, and {@code @Shadow} cannot reach inherited fields.
 */
@Mixin(ItemCombinerMenu.class)
public interface ItemCombinerMenuAccessor {

    @Accessor("player")
    Player lifesteal$getPlayer();
}