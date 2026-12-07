package com.jarda.lifesteal.command;

import com.jarda.lifesteal.LifeSteal;
import com.jarda.lifesteal.config.CustomItemConfig;
import com.jarda.lifesteal.config.CustomItemDefinition;
import com.jarda.lifesteal.config.IPLimitConfig;
import com.jarda.lifesteal.config.LifeStealConfig;
import com.jarda.lifesteal.data.PlayerDataManager;
import com.jarda.lifesteal.event.DurationParser;
import com.jarda.lifesteal.event.WeeklyEventManager;
import com.jarda.lifesteal.event.WeeklyEventRegistry;
import com.jarda.lifesteal.event.WeeklyEventScheduler;
import com.jarda.lifesteal.data.PlayerDataManager;
import com.jarda.lifesteal.item.HeartItemUtil;
import com.jarda.lifesteal.item.CustomItemStyling;
import com.jarda.lifesteal.item.LavaFishingItems;
import com.jarda.lifesteal.menu.MenuNavigation;
import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.brigadier.suggestion.SuggestionProvider;
import com.mojang.brigadier.suggestion.Suggestions;
import com.mojang.brigadier.suggestion.SuggestionsBuilder;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.ItemLore;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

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
            .then(Commands.literal("iplimit")
                .then(Commands.literal("set")
                    .then(Commands.argument("ip", StringArgumentType.string())
                        .then(Commands.argument("limit", IntegerArgumentType.integer(1, 100))
                            .executes(LifeStealCommands::executeIPLimitSet)
                        )
                    )
                )
                .then(Commands.literal("remove")
                    .then(Commands.argument("ip", StringArgumentType.string())
                        .executes(LifeStealCommands::executeIPLimitRemove)
                    )
                )
                .then(Commands.literal("list")
                    .executes(LifeStealCommands::executeIPLimitList)
                )
                .then(Commands.literal("default")
                    .then(Commands.argument("limit", IntegerArgumentType.integer(1, 100))
                        .executes(LifeStealCommands::executeIPLimitDefault)
                    )
                )
            )
            .then(Commands.literal("event")
                .then(Commands.literal("list")
                    .executes(LifeStealCommands::executeEventList)
                )
                .then(Commands.literal("status")
                    .executes(LifeStealCommands::executeEventStatus)
                )
                .then(Commands.literal("start")
                    .then(Commands.argument("event", StringArgumentType.string())
                        .suggests(LifeStealCommands::suggestEventIds)
                        .then(Commands.argument("duration", StringArgumentType.string())
                            .executes(LifeStealCommands::executeEventStart)
                        )
                    )
                )
                .then(Commands.literal("stop")
                    .executes(LifeStealCommands::executeEventStop)
                )
                .then(Commands.literal("schedule")
                    .then(Commands.literal("list")
                        .executes(LifeStealCommands::executeScheduleList)
                    )
                    .then(Commands.literal("set")
                        .then(Commands.argument("event", StringArgumentType.string())
                            .then(Commands.argument("day", IntegerArgumentType.integer(1, 7))
                                .then(Commands.argument("time", StringArgumentType.string())
                                    .then(Commands.argument("duration", StringArgumentType.string())
                                        .executes(LifeStealCommands::executeScheduleSet)
                                    )
                                )
                            )
                        )
                    )
                    .then(Commands.literal("enable")
                        .then(Commands.argument("event", StringArgumentType.string())
                            .executes(LifeStealCommands::executeScheduleEnable)
                        )
                    )
                    .then(Commands.literal("disable")
                        .then(Commands.argument("event", StringArgumentType.string())
                            .executes(LifeStealCommands::executeScheduleDisable)
                        )
                    )
                )
            )
            .then(Commands.literal("reload")
                .executes(LifeStealCommands::executeReload)
            )
            .then(Commands.literal("give")
                .then(Commands.argument("item", StringArgumentType.string())
                    .suggests(LifeStealCommands::suggestCustomItems)
                    .then(Commands.argument("target", EntityArgument.player())
                        .then(Commands.argument("amount", IntegerArgumentType.integer(1, 64))
                            .executes(LifeStealCommands::executeGive)
                        )
                        .executes(LifeStealCommands::executeGive)
                    )
                    .executes(LifeStealCommands::executeGive)
                )
            )
        );

        // /menu příkaz pro všechny hráče
        dispatcher.register(Commands.literal("menu")
            .executes(LifeStealCommands::executeMenu)
        );
        dispatcher.register(Commands.literal("shop")
            .executes(LifeStealCommands::executeShop)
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
            source.sendFailure(Component.literal("Hráč nenalezen").withStyle(ChatFormatting.RED));
            return 0;
        }
        int hearts = IntegerArgumentType.getInteger(context, "hearts");

        PlayerDataManager dataManager = LifeSteal.getPlayerDataManager();
        if (dataManager == null) {
            source.sendFailure(Component.literal("Systém dat není inicializován").withStyle(ChatFormatting.RED));
            return 0;
        }

        int minHearts = dataManager.getConfig().getMinHearts();
        int maxHearts = dataManager.getConfig().getMaxHearts();

        if (hearts < minHearts) {
            hearts = minHearts;
            source.sendSuccess(() -> Component.literal("Hodnota oříznuta na minimum: " + minHearts).withStyle(ChatFormatting.YELLOW), false);
        } else if (hearts > maxHearts) {
            hearts = maxHearts;
            source.sendSuccess(() -> Component.literal("Hodnota oříznuta na maximum: " + maxHearts).withStyle(ChatFormatting.YELLOW), false);
        }

        int finalHearts = hearts;
        for (ServerPlayer target : targets) {
            java.util.UUID uuid = target.getUUID();
            dataManager.setHearts(uuid, finalHearts);
            dataManager.applyMaxHealth(target);
            source.sendSuccess(() -> Component.literal("Nastaveno " + finalHearts + " srdcí pro " + target.getName().getString()).withStyle(ChatFormatting.GREEN), false);
            target.sendSystemMessage(Component.literal("Tvé srdce byla nastavena na " + finalHearts + " administrátolem").withStyle(ChatFormatting.GREEN));
        }

        return targets.size();
    }

    private static int executeMenu(CommandContext<CommandSourceStack> context) {
        CommandSourceStack source = context.getSource();
        
        if (!(source.getEntity() instanceof ServerPlayer player)) {
            source.sendFailure(Component.literal("Tento příkaz lze použít pouze ve hře.").withStyle(ChatFormatting.RED));
            return 0;
        }

        PlayerDataManager dataManager = LifeSteal.getPlayerDataManager();
        if (dataManager == null) {
            source.sendFailure(Component.literal("Systém hráčských dat není inicializován.").withStyle(ChatFormatting.RED));
            return 0;
        }
        
        LifeStealConfig config = dataManager.getConfig();
        if (config == null) {
            source.sendFailure(Component.literal("Konfigurace není načtena.").withStyle(ChatFormatting.RED));
            return 0;
        }

        MenuNavigation.openMain(player);
        player.sendSystemMessage(Component.literal("Hlavní menu otevřeno.").withStyle(ChatFormatting.GREEN));
        return 1;
    }

    private static int executeShop(CommandContext<CommandSourceStack> context) {
        CommandSourceStack source = context.getSource();
        
        if (!(source.getEntity() instanceof ServerPlayer player)) {
            source.sendFailure(Component.literal("Tento příkaz lze použít pouze ve hře.").withStyle(ChatFormatting.RED));
            return 0;
        }

        PlayerDataManager dataManager = LifeSteal.getPlayerDataManager();
        if (dataManager == null) {
            source.sendFailure(Component.literal("Systém hráčských dat není inicializován.").withStyle(ChatFormatting.RED));
            return 0;
        }
        
        LifeStealConfig config = dataManager.getConfig();
        if (config == null) {
            source.sendFailure(Component.literal("Konfigurace není načtena.").withStyle(ChatFormatting.RED));
            return 0;
        }

        MenuNavigation.openShop(player);
        player.sendSystemMessage(Component.literal("Obchod otevřen.").withStyle(ChatFormatting.GREEN));
        return 1;
    }

    private static int executeIPLimitSet(CommandContext<CommandSourceStack> context) {
        CommandSourceStack source = context.getSource();
        String ip = StringArgumentType.getString(context, "ip");
        int limit = IntegerArgumentType.getInteger(context, "limit");

        IPLimitConfig ipLimitConfig = LifeSteal.getIPLimitConfig();
        if (ipLimitConfig == null) {
            source.sendFailure(Component.literal("IP limit systém není inicializován").withStyle(ChatFormatting.RED));
            return 0;
        }

        if (!IPLimitConfig.isValidIP(ip)) {
            source.sendFailure(Component.literal("Neplatná IP adresa: " + ip).withStyle(ChatFormatting.RED));
            return 0;
        }

        String normalizedIP = IPLimitConfig.normalizeIP(ip);
        ipLimitConfig.setLimitForIP(normalizedIP, limit);
        source.sendSuccess(() -> Component.literal("Limit pro IP " + normalizedIP + " nastaven na " + limit).withStyle(ChatFormatting.GREEN), false);
        return 1;
    }

    private static int executeIPLimitRemove(CommandContext<CommandSourceStack> context) {
        CommandSourceStack source = context.getSource();
        String ip = StringArgumentType.getString(context, "ip");

        IPLimitConfig ipLimitConfig = LifeSteal.getIPLimitConfig();
        if (ipLimitConfig == null) {
            source.sendFailure(Component.literal("IP limit systém není inicializován").withStyle(ChatFormatting.RED));
            return 0;
        }

        if (!IPLimitConfig.isValidIP(ip)) {
            source.sendFailure(Component.literal("Neplatná IP adresa: " + ip).withStyle(ChatFormatting.RED));
            return 0;
        }

        String normalizedIP = IPLimitConfig.normalizeIP(ip);
        if (!ipLimitConfig.getSpecificLimitForIP(normalizedIP).isPresent()) {
            source.sendFailure(Component.literal("Pro IP " + normalizedIP + " není nastaven žádný specifický limit").withStyle(ChatFormatting.YELLOW));
            return 0;
        }

        ipLimitConfig.removeLimitForIP(normalizedIP);
        source.sendSuccess(() -> Component.literal("Specifický limit pro IP " + normalizedIP + " odebrán, použije se výchozí limit").withStyle(ChatFormatting.GREEN), false);
        return 1;
    }

    private static int executeIPLimitList(CommandContext<CommandSourceStack> context) {
        CommandSourceStack source = context.getSource();

        IPLimitConfig ipLimitConfig = LifeSteal.getIPLimitConfig();
        if (ipLimitConfig == null) {
            source.sendFailure(Component.literal("IP limit systém není inicializován").withStyle(ChatFormatting.RED));
            return 0;
        }

        source.sendSuccess(() -> Component.literal("§6Výchozí limit: " + ipLimitConfig.getDefaultLimit()).withStyle(ChatFormatting.GOLD), false);

        var limits = ipLimitConfig.getAllLimits();
        if (limits.isEmpty()) {
            source.sendSuccess(() -> Component.literal("§7Žádné specifické IP limity nenastaveny").withStyle(ChatFormatting.GRAY), false);
        } else {
            source.sendSuccess(() -> Component.literal("§6Specifické IP limity (" + limits.size() + "):").withStyle(ChatFormatting.GOLD), false);
            for (var entry : limits.entrySet()) {
                source.sendSuccess(() -> Component.literal("§7  " + entry.getKey() + " §f-> §a" + entry.getValue()).withStyle(ChatFormatting.GRAY), false);
            }
        }
        return 1;
    }

    private static int executeIPLimitDefault(CommandContext<CommandSourceStack> context) {
        CommandSourceStack source = context.getSource();
        int limit = IntegerArgumentType.getInteger(context, "limit");

        IPLimitConfig ipLimitConfig = LifeSteal.getIPLimitConfig();
        if (ipLimitConfig == null) {
            source.sendFailure(Component.literal("IP limit systém není inicializován").withStyle(ChatFormatting.RED));
            return 0;
        }

        ipLimitConfig.defaultLimit = limit;
        ipLimitConfig.save();
        source.sendSuccess(() -> Component.literal("Výchozí IP limit nastaven na " + limit).withStyle(ChatFormatting.GREEN), false);
        return 1;
    }

    private static int executeReload(CommandContext<CommandSourceStack> context) {
        CommandSourceStack source = context.getSource();

        try {
            LifeSteal.reloadConfig(source);
            source.sendSuccess(() -> Component.literal("Konfigurace úspěšně znovunačtena").withStyle(ChatFormatting.GREEN), false);
            return 1;
        } catch (Exception e) {
            LifeSteal.LOGGER.error("Chyba při znovunačítání konfigurace", e);
            source.sendFailure(Component.literal("Chyba při znovunačítání: " + e.getMessage()).withStyle(ChatFormatting.RED));
            return 0;
        }
    }

    // ===== Weekly Event Commands =====

    private static int executeEventList(CommandContext<CommandSourceStack> context) {
        CommandSourceStack source = context.getSource();
        WeeklyEventManager manager = LifeSteal.getWeeklyEventManager();

        if (manager == null) {
            source.sendFailure(Component.literal("Weekly event systém není inicializován.").withStyle(ChatFormatting.RED));
            return 0;
        }

        var events = manager.getAllEvents();
        if (events.isEmpty()) {
            source.sendSuccess(() -> Component.literal("§7Žádné weekly eventy nejsou registrované.").withStyle(ChatFormatting.GRAY), false);
            return 0;
        }

        source.sendSuccess(() -> Component.literal("§6Registrované weekly eventy (" + events.size() + "):").withStyle(ChatFormatting.GOLD), false);
        for (var event : events) {
            source.sendSuccess(() -> Component.literal("§7  " + event.getId() + " §f- §a" + event.getDisplayName() + " §7(" + event.getDescription() + ")").withStyle(ChatFormatting.GRAY), false);
        }
        return events.size();
    }

    private static int executeEventStatus(CommandContext<CommandSourceStack> context) {
        CommandSourceStack source = context.getSource();
        WeeklyEventManager manager = LifeSteal.getWeeklyEventManager();

        if (manager == null) {
            source.sendFailure(Component.literal("Weekly event systém není inicializován.").withStyle(ChatFormatting.RED));
            return 0;
        }

        Optional<WeeklyEventManager.ActiveEvent> active = manager.getActiveEvent();
        if (active.isEmpty()) {
            source.sendSuccess(() -> Component.literal("§7Žádný event momentálně neběží.").withStyle(ChatFormatting.GRAY), false);
            return 0;
        }

        WeeklyEventManager.ActiveEvent event = active.get();
        long remainingTicks = event.getRemainingTicks(source.getServer().getTickCount());
        String remainingStr = DurationParser.formatTicks(remainingTicks);

        source.sendSuccess(() -> Component.literal("§6Aktivní event: §a" + event.getEvent().getDisplayName() + " §7(" + event.getEvent().getId() + ")").withStyle(ChatFormatting.GOLD), false);
        source.sendSuccess(() -> Component.literal("§7  Run ID: §f" + event.getRunId()).withStyle(ChatFormatting.GRAY), false);
        source.sendSuccess(() -> Component.literal("§7  Zbývající čas: §f" + remainingStr + " §7(" + remainingTicks + " ticků)").withStyle(ChatFormatting.GRAY), false);
        source.sendSuccess(() -> Component.literal("§7  Spuštěn v ticku: §f" + event.getStartTick()).withStyle(ChatFormatting.GRAY), false);
        return 1;
    }

    private static int executeEventStart(CommandContext<CommandSourceStack> context) {
        CommandSourceStack source = context.getSource();
        WeeklyEventManager manager = LifeSteal.getWeeklyEventManager();
        WeeklyEventScheduler scheduler = LifeSteal.getWeeklyEventScheduler();

        if (manager == null || scheduler == null) {
            source.sendFailure(Component.literal("Weekly event systém není inicializován.").withStyle(ChatFormatting.RED));
            return 0;
        }

        String eventId = StringArgumentType.getString(context, "event");
        String durationStr = StringArgumentType.getString(context, "duration");

        // Check if event exists
        if (!manager.getEvent(eventId).isPresent()) {
            source.sendFailure(Component.literal("§cEvent '" + eventId + "' neexistuje nebo není zaregistrovaný.").withStyle(ChatFormatting.RED));
            return 0;
        }

        // Parse duration
        long durationTicks;
        try {
            durationTicks = DurationParser.parseOrFail(durationStr, source);
        } catch (IllegalArgumentException e) {
            return 0;
        }

        // Start the event
        Optional<UUID> runId = scheduler.startEventNow(source.getServer(), eventId, durationTicks);
        if (runId.isEmpty()) {
            source.sendFailure(Component.literal("§cNepodařilo se spustit event '" + eventId + "'. Zkontrolujte logy.").withStyle(ChatFormatting.RED));
            return 0;
        }

        source.sendSuccess(() -> Component.literal("§aEvent '" + eventId + "' spuštěn. Doba trvání: " + DurationParser.formatTicks(durationTicks) + " (runId: " + runId.get() + ")").withStyle(ChatFormatting.GREEN), false);
        return 1;
    }

    private static int executeEventStop(CommandContext<CommandSourceStack> context) {
        CommandSourceStack source = context.getSource();
        WeeklyEventManager manager = LifeSteal.getWeeklyEventManager();
        WeeklyEventScheduler scheduler = LifeSteal.getWeeklyEventScheduler();

        if (manager == null || scheduler == null) {
            source.sendFailure(Component.literal("Weekly event systém není inicializován.").withStyle(ChatFormatting.RED));
            return 0;
        }

        boolean stopped = scheduler.stopCurrentEvent(source.getServer());
        if (!stopped) {
            source.sendSuccess(() -> Component.literal("§7Žádný event momentálně neběží.").withStyle(ChatFormatting.GRAY), false);
            return 0;
        }

        source.sendSuccess(() -> Component.literal("§aAktivní event zastaven.").withStyle(ChatFormatting.GREEN), false);
        return 1;
    }

    // ===== Schedule Commands =====

    private static int executeScheduleList(CommandContext<CommandSourceStack> context) {
        CommandSourceStack source = context.getSource();
        WeeklyEventScheduler scheduler = LifeSteal.getWeeklyEventScheduler();

        if (scheduler == null) {
            source.sendFailure(Component.literal("Weekly event scheduler není inicializován.").withStyle(ChatFormatting.RED));
            return 0;
        }

        var schedules = scheduler.getAllSchedules();
        if (schedules.isEmpty()) {
            source.sendSuccess(() -> Component.literal("§7Žádné rozvrhy nejsou nastavené.").withStyle(ChatFormatting.GRAY), false);
            return 0;
        }

        source.sendSuccess(() -> Component.literal("§6Rozvrhy weekly eventů (" + schedules.size() + "):").withStyle(ChatFormatting.GOLD), false);
        for (var entry : schedules.entrySet()) {
            WeeklyEventScheduler.EventSchedule schedule = entry.getValue();
            String enabledStr = schedule.enabled ? "§aON" : "§cOFF";
            String dayName = getDayName(schedule.dayOfWeek);
            String durationStr = schedule.durationTicks > 0 ? DurationParser.formatTicks(schedule.durationTicks) : "výchozí";
            source.sendSuccess(() -> Component.literal("§7  " + schedule.eventId + " §f- " + enabledStr + " §7- " + dayName + " " + schedule.hour + ":" + String.format("%02d", schedule.minute) + " §7- délka: " + durationStr).withStyle(ChatFormatting.GRAY), false);
        }
        return schedules.size();
    }

    private static int executeScheduleSet(CommandContext<CommandSourceStack> context) {
        CommandSourceStack source = context.getSource();
        WeeklyEventScheduler scheduler = LifeSteal.getWeeklyEventScheduler();
        WeeklyEventManager manager = LifeSteal.getWeeklyEventManager();

        if (scheduler == null || manager == null) {
            source.sendFailure(Component.literal("Weekly event scheduler není inicializován.").withStyle(ChatFormatting.RED));
            return 0;
        }

        String eventId = StringArgumentType.getString(context, "event");
        int dayOfWeek = IntegerArgumentType.getInteger(context, "day");
        String timeStr = StringArgumentType.getString(context, "time");
        String durationStr = StringArgumentType.getString(context, "duration");

        // Check if event exists
        if (!manager.getEvent(eventId).isPresent()) {
            source.sendFailure(Component.literal("§cEvent '" + eventId + "' neexistuje nebo není zaregistrovaný.").withStyle(ChatFormatting.RED));
            return 0;
        }

        // Parse time (HH:mm)
        String[] timeParts = timeStr.split(":");
        if (timeParts.length != 2) {
            source.sendFailure(Component.literal("§cNeplatný formát času. Použijte HH:mm (např. 15:30).").withStyle(ChatFormatting.RED));
            return 0;
        }

        int hour, minute;
        try {
            hour = Integer.parseInt(timeParts[0]);
            minute = Integer.parseInt(timeParts[1]);
        } catch (NumberFormatException e) {
            source.sendFailure(Component.literal("§cNeplatný formát času. Použijte HH:mm (např. 15:30).").withStyle(ChatFormatting.RED));
            return 0;
        }

        if (hour < 0 || hour > 23 || minute < 0 || minute > 59) {
            source.sendFailure(Component.literal("§cNeplatný čas. Hodiny 0-23, minuty 0-59.").withStyle(ChatFormatting.RED));
            return 0;
        }

        // Parse duration
        long durationTicks;
        try {
            durationTicks = DurationParser.parseOrFail(durationStr, source);
        } catch (IllegalArgumentException e) {
            return 0;
        }

        boolean updated = scheduler.updateSchedule(eventId, true, dayOfWeek, hour, minute, durationTicks);
        if (!updated) {
            source.sendFailure(Component.literal("§cNepodařilo se aktualizovat rozvrh pro '" + eventId + "'.").withStyle(ChatFormatting.RED));
            return 0;
        }

        source.sendSuccess(() -> Component.literal("§aRozvrh pro '" + eventId + "' nastaven: den " + dayOfWeek + ", čas " + String.format("%02d:%02d", hour, minute) + ", délka " + DurationParser.formatTicks(durationTicks) + " (povoleno).").withStyle(ChatFormatting.GREEN), false);
        return 1;
    }

    private static int executeScheduleEnable(CommandContext<CommandSourceStack> context) {
        CommandSourceStack source = context.getSource();
        WeeklyEventScheduler scheduler = LifeSteal.getWeeklyEventScheduler();

        if (scheduler == null) {
            source.sendFailure(Component.literal("Weekly event scheduler není inicializován.").withStyle(ChatFormatting.RED));
            return 0;
        }

        String eventId = StringArgumentType.getString(context, "event");

        if (!scheduler.getSchedule(eventId).isPresent()) {
            source.sendFailure(Component.literal("§cRozvrh pro '" + eventId + "' neexistuje.").withStyle(ChatFormatting.RED));
            return 0;
        }

        boolean updated = scheduler.updateSchedule(eventId, true,
                scheduler.getSchedule(eventId).get().dayOfWeek,
                scheduler.getSchedule(eventId).get().hour,
                scheduler.getSchedule(eventId).get().minute,
                scheduler.getSchedule(eventId).get().durationTicks);

        if (updated) {
            source.sendSuccess(() -> Component.literal("§aRozvrh pro '" + eventId + "' povolen.").withStyle(ChatFormatting.GREEN), false);
        } else {
            source.sendFailure(Component.literal("§cNepodařilo se povolit rozvrh.").withStyle(ChatFormatting.RED));
            return 0;
        }
        return 1;
    }

    private static int executeScheduleDisable(CommandContext<CommandSourceStack> context) {
        CommandSourceStack source = context.getSource();
        WeeklyEventScheduler scheduler = LifeSteal.getWeeklyEventScheduler();

        if (scheduler == null) {
            source.sendFailure(Component.literal("Weekly event scheduler není inicializován.").withStyle(ChatFormatting.RED));
            return 0;
        }

        String eventId = StringArgumentType.getString(context, "event");

        if (!scheduler.getSchedule(eventId).isPresent()) {
            source.sendFailure(Component.literal("§cRozvrh pro '" + eventId + "' neexistuje.").withStyle(ChatFormatting.RED));
            return 0;
        }

        boolean updated = scheduler.updateSchedule(eventId, false,
                scheduler.getSchedule(eventId).get().dayOfWeek,
                scheduler.getSchedule(eventId).get().hour,
                scheduler.getSchedule(eventId).get().minute,
                scheduler.getSchedule(eventId).get().durationTicks);

        if (updated) {
            source.sendSuccess(() -> Component.literal("§aRozvrh pro '" + eventId + "' zakázán.").withStyle(ChatFormatting.GREEN), false);
        } else {
            source.sendFailure(Component.literal("§cNepodařilo se zakázat rozvrh.").withStyle(ChatFormatting.RED));
            return 0;
        }
        return 1;
    }

    private static String getDayName(int dayOfWeek) {
        return switch (dayOfWeek) {
            case 1 -> "Pondělí";
            case 2 -> "Úterý";
            case 3 -> "Středa";
            case 4 -> "Čtvrtek";
            case 5 -> "Pátek";
            case 6 -> "Sobota";
            case 7 -> "Neděle";
            default -> "Neznámý";
        };
    }

    /**
     * Tab completion provider for registered event IDs.
     */
    private static CompletableFuture<Suggestions> suggestEventIds(CommandContext<CommandSourceStack> context, SuggestionsBuilder builder) {
        WeeklyEventManager manager = LifeSteal.getWeeklyEventManager();
        String input = builder.getRemainingLowerCase();

        if (manager != null) {
            for (var event : manager.getAllEvents()) {
                String id = event.getId();
                if (id.toLowerCase().startsWith(input)) {
                    builder.suggest(id);
                }
            }
        }

        return builder.buildFuture();
    }

    /**
     * Tab completion provider for custom item identifiers.
     */
    private static CompletableFuture<Suggestions> suggestCustomItems(CommandContext<CommandSourceStack> context, SuggestionsBuilder builder) {
        CustomItemConfig config = LifeSteal.getCustomItemConfig();
        String input = builder.getRemainingLowerCase();

        if ("heart".startsWith(input)) {
            builder.suggest("heart");
        }

        if (config != null) {
            // Suggest from config (non-GUI items only)
            for (CustomItemDefinition def : config.getCustomItems()) {
                String id = def.id();
                if (id.toLowerCase().startsWith(input)) {
                    builder.suggest(id);
                    // Also suggest legacy namespaced version
                    builder.suggest("lifesteal:" + id);
                }
            }
        }
        
        return builder.buildFuture();
    }

    /**
     * Normalize item identifier to internal type.
     * Supports both short names and legacy "lifesteal:" prefixed identifiers.
     */
    private static String normalizeItemId(String itemId) {
        if (itemId.startsWith("lifesteal:")) {
            return itemId.substring("lifesteal:".length());
        }
        return itemId;
    }

    /**
     * Apply custom display name and lore to Lava Fishing items from config.
     */
    private static void applyCustomItemDisplay(ItemStack stack, String itemType) {
        CustomItemConfig config = LifeSteal.getCustomItemConfig();
        if (config == null) {
            // Fallback to hardcoded values if config not loaded
            applyFallbackCustomItemDisplay(stack, itemType);
            return;
        }
        
        Optional<CustomItemDefinition> defOpt = config.getItem(itemType);
        if (defOpt.isEmpty()) {
            applyFallbackCustomItemDisplay(stack, itemType);
            return;
        }
        
        CustomItemDefinition def = defOpt.get();
        Component name = CustomItemStyling.name(def.displayName(), getStyleForItem(itemType));
        List<Component> lore = def.lore().stream()
                .map(CustomItemStyling::lore)
                .toList();
        
        stack.set(DataComponents.CUSTOM_NAME, name);
        stack.set(DataComponents.LORE, new ItemLore(lore));
    }
    
    /**
     * Fallback display names if config is not available.
     */
    private static void applyFallbackCustomItemDisplay(ItemStack stack, String itemType) {
        Component name;
        List<Component> lore;
        switch (itemType) {
            case "concentrated_lava_ball" -> {
                name = Component.literal("Koncentrovaná Lava Koule").withStyle(ChatFormatting.LIGHT_PURPLE);
                lore = List.of(Component.literal("Unikátní předmět z Lavového Rybaření").withStyle(ChatFormatting.GRAY));
            }
            case "firenegrit_ingot" -> {
                name = Component.literal("FireNegrit Zlato").withStyle(ChatFormatting.GOLD);
                lore = List.of(Component.literal("Používá se k vylepšování zbroje").withStyle(ChatFormatting.GRAY));
            }
            case "firenegrit_upgrade_smithing_template" -> {
                name = Component.literal("FireNegrit Vylepšovací Šablona").withStyle(ChatFormatting.LIGHT_PURPLE);
                lore = List.of(Component.literal("Aplikuje FireNegrit vylepšení na netheritovou zbroj").withStyle(ChatFormatting.GRAY));
            }
            case "luck_of_the_lava_book" -> {
                name = Component.literal("Kouzelná Kniha: Štěstí Lavy").withStyle(ChatFormatting.DARK_PURPLE);
                lore = List.of(Component.literal("Zvyšuje šanci na lepší loot při Lavovém Rybaření").withStyle(ChatFormatting.GRAY));
            }
            case "firenegrit_helmet" -> {
                name = Component.literal("FireNegrit Helma").withStyle(ChatFormatting.AQUA);
                lore = List.of(Component.literal("Chrání před lavou a hořlavinou").withStyle(ChatFormatting.GRAY));
            }
            case "firenegrit_chestplate" -> {
                name = Component.literal("FireNegrit Plášť").withStyle(ChatFormatting.AQUA);
                lore = List.of(Component.literal("Chrání před lavou a hořlavinou").withStyle(ChatFormatting.GRAY));
            }
            case "firenegrit_leggings" -> {
                name = Component.literal("FireNegrit Nohavice").withStyle(ChatFormatting.AQUA);
                lore = List.of(Component.literal("Chrání před lavou a hořlavinou").withStyle(ChatFormatting.GRAY));
            }
            case "firenegrit_boots" -> {
                name = Component.literal("FireNegrit Boty").withStyle(ChatFormatting.AQUA);
                lore = List.of(Component.literal("Chrání před lavou a hořlavinou").withStyle(ChatFormatting.GRAY));
            }
            case "reinforced_diamond_helmet" -> {
                name = Component.literal("Zesílená Diamantová Helma").withStyle(ChatFormatting.AQUA);
                lore = List.of(
                        Component.literal("Nedokončená zesílená diamantová zbroj").withStyle(ChatFormatting.GRAY),
                        Component.literal("Při nošení tě upaluje").withStyle(ChatFormatting.GRAY),
                        Component.literal("Vylepší na FireNegrit zbroj pomocí FireNegrit vylepšovací šablony a FireNegrit zlata").withStyle(ChatFormatting.GRAY));
            }
            case "reinforced_diamond_chestplate" -> {
                name = Component.literal("Zesílený Diamantový Plášť").withStyle(ChatFormatting.AQUA);
                lore = List.of(
                        Component.literal("Nedokončená zesílená diamantová zbroj").withStyle(ChatFormatting.GRAY),
                        Component.literal("Při nošení tě upaluje").withStyle(ChatFormatting.GRAY),
                        Component.literal("Vylepší na FireNegrit zbroj pomocí FireNegrit vylepšovací šablony a FireNegrit zlata").withStyle(ChatFormatting.GRAY));
            }
            case "reinforced_diamond_leggings" -> {
                name = Component.literal("Zesílené Diamantové Nohavice").withStyle(ChatFormatting.AQUA);
                lore = List.of(
                        Component.literal("Nedokončená zesílená diamantová zbroj").withStyle(ChatFormatting.GRAY),
                        Component.literal("Při nošení tě upaluje").withStyle(ChatFormatting.GRAY),
                        Component.literal("Vylepší na FireNegrit zbroj pomocí FireNegrit vylepšovací šablony a FireNegrit zlata").withStyle(ChatFormatting.GRAY));
            }
            case "reinforced_diamond_boots" -> {
                name = Component.literal("Zesílené Diamantové Boty").withStyle(ChatFormatting.AQUA);
                lore = List.of(
                        Component.literal("Nedokončená zesílená diamantová zbroj").withStyle(ChatFormatting.GRAY),
                        Component.literal("Při nošení tě upaluje").withStyle(ChatFormatting.GRAY),
                        Component.literal("Vylepší na FireNegrit zbroj pomocí FireNegrit vylepšovací šablony a FireNegrit zlata").withStyle(ChatFormatting.GRAY));
            }
            default -> {
                return;
            }
        }
        name = CustomItemStyling.plain(name);
        lore = lore.stream().map(CustomItemStyling::plain).toList();
        stack.set(DataComponents.CUSTOM_NAME, name);
        stack.set(DataComponents.LORE, new ItemLore(lore));
    }
    
    /**
     * Get chat formatting style for item type.
     */
    private static ChatFormatting getStyleForItem(String itemType) {
        return switch (itemType) {
            case "concentrated_lava_ball", "luck_of_the_lava_book" -> ChatFormatting.LIGHT_PURPLE;
            case "firenegrit_ingot" -> ChatFormatting.GOLD;
            case "firenegrit_upgrade_smithing_template" -> ChatFormatting.LIGHT_PURPLE;
            case "firenegrit_helmet", "firenegrit_chestplate", "firenegrit_leggings", "firenegrit_boots" -> ChatFormatting.AQUA;
            case "reinforced_diamond_helmet", "reinforced_diamond_chestplate", "reinforced_diamond_leggings", "reinforced_diamond_boots" -> ChatFormatting.AQUA;
            default -> ChatFormatting.WHITE;
        };
    }

    /**
     * Execute the give command to give custom items to players.
     * Usage: /lifesteal give <item> [target] [amount]
     */
    private static int executeGive(CommandContext<CommandSourceStack> context) {
        CommandSourceStack source = context.getSource();
        String itemId = StringArgumentType.getString(context, "item");
        String normalizedId = normalizeItemId(itemId);

        // Create item stack using LavaFishingItems factory methods
        ItemStack stack;
        switch (normalizedId) {
            case "concentrated_lava_ball" -> stack = LavaFishingItems.createConcentratedLavaBall();
            case "heart" -> stack = HeartItemUtil.createHeart(LifeSteal.getConfig(), 1);
            case "firenegrit_ingot" -> stack = LavaFishingItems.createFireNegritIngot();
            case "firenegrit_upgrade_smithing_template" -> stack = LavaFishingItems.createFireNegritUpgradeSmithingTemplate();
            case "luck_of_the_lava_book" -> stack = LavaFishingItems.createLuckOfTheLavaBook();
            case "firenegrit_helmet" -> stack = LavaFishingItems.createFireNegritHelmet();
            case "firenegrit_chestplate" -> stack = LavaFishingItems.createFireNegritChestplate();
            case "firenegrit_leggings" -> stack = LavaFishingItems.createFireNegritLeggings();
            case "firenegrit_boots" -> stack = LavaFishingItems.createFireNegritBoots();
            case "reinforced_diamond_helmet" -> stack = LavaFishingItems.createReinforcedDiamondHelmet();
            case "reinforced_diamond_chestplate" -> stack = LavaFishingItems.createReinforcedDiamondChestplate();
            case "reinforced_diamond_leggings" -> stack = LavaFishingItems.createReinforcedDiamondLeggings();
            case "reinforced_diamond_boots" -> stack = LavaFishingItems.createReinforcedDiamondBoots();
            default -> {
                source.sendFailure(Component.literal("Neznámý item: " + itemId).withStyle(ChatFormatting.RED));
                return 0;
            }
        }

        // Set display name and lore for each custom item type
        applyCustomItemDisplay(stack, normalizedId);

        // Get amount (default 1)
        int amount = 1;
        try {
            amount = IntegerArgumentType.getInteger(context, "amount");
        } catch (Exception e) {
            // amount not provided, use default
        }

        // Clamp amount to max stack size
        int maxStackSize = stack.getMaxStackSize();
        if (amount > maxStackSize) {
            amount = maxStackSize;
        }

        stack.setCount(amount);

        // Get target player(s) - default to command sender
        Collection<ServerPlayer> targets;
        try {
            targets = EntityArgument.getPlayers(context, "target");
        } catch (CommandSyntaxException e) {
            // No target specified, use command sender
            if (source.getEntity() instanceof ServerPlayer player) {
                targets = java.util.Collections.singletonList(player);
            } else {
                source.sendFailure(Component.literal("Cílový hráč nenalezen a příkaz nebyl spuštěn hráčem.").withStyle(ChatFormatting.RED));
                return 0;
            }
        }

        CommandSourceStack finalSource = source;
        ItemStack finalStack = stack;
        int finalAmount = amount;

        for (ServerPlayer target : targets) {
            // Inventory.add mutates the passed stack to the part it could not store
            ItemStack leftover = finalStack.copy();
            target.getInventory().add(leftover);
            if (!leftover.isEmpty()) {
                // Inventory full - drop only the remainder at feet
                target.drop(leftover, false, net.minecraft.util.Prediction.SERVER_ONLY);
                finalSource.sendSuccess(() -> Component.literal("Inventář hráče " + target.getName().getString() + " je plný, item upuštěn u nohou.").withStyle(ChatFormatting.YELLOW), false);
                target.sendSystemMessage(Component.literal("Inventář plný, " + finalAmount + "x " + finalStack.getHoverName().getString() + " upuštěno u nohou.").withStyle(ChatFormatting.YELLOW));
            } else {
                finalSource.sendSuccess(() -> Component.literal("Dán " + finalAmount + "x " + finalStack.getHoverName().getString() + " hráči " + target.getName().getString()).withStyle(ChatFormatting.GREEN), false);
                target.sendSystemMessage(Component.literal("Obdržel jsi " + finalAmount + "x " + finalStack.getHoverName().getString() + " od administrátora.").withStyle(ChatFormatting.GREEN));
            }
        }

        return targets.size();
    }
}
