package com.jarda.lifesteal.command;

import com.jarda.lifesteal.LifeSteal;
import com.jarda.lifesteal.config.LifeStealConfig;
import com.jarda.lifesteal.data.PlayerDataManager;
import com.jarda.lifesteal.menu.LifeStealMenu;
import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.MenuProvider;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.item.ItemStack;

import java.util.Collection;

public class LifeStealCommands {
    private static void registerCommands(CommandDispatcher<CommandSourceStack> dispatcher, net.minecraft.commands.CommandBuildContext context) {
        dispatcher.register(Commands.literal("lifesteal")
            .requires(Commands.hasPermission(Commands.LEVEL_GAMEMASTERS)) // Operators only
            .then(Commands.literal("sethearts")
                .then(Commands.argument("target", EntityArgument.player())
                    .then(Commands.argument("hearts", IntegerArgumentType.integer())
                        .executes(LifeStealCommands::executeSetHearts)
                    )
                )
            )
        );

        // /menu příkaz pro všechny hráče
        dispatcher.register(Commands.literal("menu")
            .executes(LifeStealCommands::executeMenu)
        );
    }

    public static void register(CommandDispatcher<CommandSourceStack> dispatcher, net.minecraft.commands.CommandBuildContext context, Object selection) {
        registerCommands(dispatcher, context);
    }

    private static int executeSetHearts(CommandContext<CommandSourceStack> context) {
        CommandSourceStack source = context.getSource();
        Collection<ServerPlayer> targets;
        try {
            targets = EntityArgument.getPlayers(context, "target");
        } catch (CommandSyntaxException e) {
            source.sendFailure(Component.literal("§cHráč nenalezen"));
            return 0;
        }
        int hearts = IntegerArgumentType.getInteger(context, "hearts");

        PlayerDataManager dataManager = LifeSteal.getPlayerDataManager();
        if (dataManager == null) {
            source.sendFailure(Component.literal("§cSystém dat není inicializován"));
            return 0;
        }

        int minHearts = dataManager.getConfig().getMinHearts();
        int maxHearts = dataManager.getConfig().getMaxHearts();

        if (hearts < minHearts) {
            hearts = minHearts;
            source.sendSuccess(() -> Component.literal("§eHodnota oříznuta na minimum: " + minHearts), false);
        } else if (hearts > maxHearts) {
            hearts = maxHearts;
            source.sendSuccess(() -> Component.literal("§eHodnota oříznuta na maximum: " + maxHearts), false);
        }

        int finalHearts = hearts;
        for (ServerPlayer target : targets) {
            java.util.UUID uuid = target.getUUID();
            dataManager.setHearts(uuid, finalHearts);
            dataManager.applyMaxHealth(target);
            source.sendSuccess(() -> Component.literal("§aNastaveno " + finalHearts + " srdcí pro " + target.getName().getString()), false);
            target.sendSystemMessage(Component.literal("§aTvé srdce byla nastavena na " + finalHearts + " administrátolem"));
        }

        return targets.size();
    }

    private static int executeMenu(CommandContext<CommandSourceStack> context) {
        CommandSourceStack source = context.getSource();
        
        if (!(source.getEntity() instanceof ServerPlayer player)) {
            source.sendFailure(Component.literal("§cTento příkaz lze použít pouze ve hře."));
            return 0;
        }

        PlayerDataManager dataManager = LifeSteal.getPlayerDataManager();
        if (dataManager == null) {
            source.sendFailure(Component.literal("§cSystém dat není inicializován"));
            return 0;
        }

        LifeStealConfig config = dataManager.getConfig();
        if (config == null) {
            source.sendFailure(Component.literal("§cKonfigurace není načtena"));
            return 0;
        }

        // Otevřeme menu pomocí MenuProvider
        MenuProvider menuProvider = new MenuProvider() {
            @Override
            public AbstractContainerMenu createMenu(int containerId, net.minecraft.world.entity.player.Inventory playerInventory, net.minecraft.world.entity.player.Player playerEntity) {
                return new LifeStealMenu(containerId, player, dataManager, config);
            }

            @Override
            public Component getDisplayName() {
                return Component.literal("LifeSteal Menu");
            }
        };
        
        player.openMenu(menuProvider);
        player.sendSystemMessage(Component.literal("§aMenu otevřeno!"));
        
        return 1;
    }
}