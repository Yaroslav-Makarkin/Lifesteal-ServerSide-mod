package com.jarda.lifesteal.menu;

import com.jarda.lifesteal.LifeSteal;
import com.jarda.lifesteal.config.LifeStealConfig;
import com.jarda.lifesteal.data.PlayerDataManager;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.MenuProvider;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;

public final class MenuNavigation {
    private MenuNavigation() {}

    public static void openMain(ServerPlayer player) {
        PlayerDataManager data = LifeSteal.getPlayerDataManager();
        if (data == null) return;
        LifeStealConfig config = data.getConfig();
        player.openMenu(provider("LifeSteal Menu", (id, inventory, menuPlayer) -> new LifeStealMenu(id, player, data, config)));
    }

    public static void openShop(ServerPlayer player) {
        PlayerDataManager data = LifeSteal.getPlayerDataManager();
        if (data == null) return;
        LifeStealConfig config = data.getConfig();
        player.openMenu(provider("LifeSteal Shop", (id, inventory, menuPlayer) -> new ShopMenu(id, player, data, config)));
    }

    private static MenuProvider provider(String title, MenuFactory factory) {
        return new MenuProvider() {
            @Override
            public AbstractContainerMenu createMenu(int containerId, Inventory inventory, Player player) {
                return factory.create(containerId, inventory, player);
            }

            @Override
            public Component getDisplayName() {
                return Component.literal(title);
            }
        };
    }

    @FunctionalInterface
    private interface MenuFactory {
        AbstractContainerMenu create(int containerId, Inventory inventory, Player player);
    }
}
