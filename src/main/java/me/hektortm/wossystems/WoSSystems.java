package me.hektortm.wossystems;

import me.hektortm.wossystems.web.WebhookServer;
import com.github.retrooper.packetevents.PacketEventsAPI;
import com.sk89q.worldguard.WorldGuard;
import com.sk89q.worldguard.protection.flags.Flag;
import com.sk89q.worldguard.protection.flags.StateFlag;
import com.sk89q.worldguard.protection.flags.StringFlag;
import com.sk89q.worldguard.protection.flags.registry.FlagConflictException;
import com.sk89q.worldguard.protection.flags.registry.FlagRegistry;
import me.hektortm.wossystems.player.JoinListener;
import me.hektortm.wossystems.player.QuitListener;
import me.hektortm.wossystems.systems.backpack.BackpackListener;
import me.hektortm.wossystems.systems.bugs.BugCommand;
import me.hektortm.wossystems.systems.chat.ChatListener;
import me.hektortm.wossystems.systems.chat.ChatManager;
import me.hektortm.wossystems.systems.chat.NicknameManager;
import me.hektortm.wossystems.systems.chat.cmd.NicknameCommand;
import me.hektortm.wossystems.systems.citems.*;
import me.hektortm.wossystems.systems.cosmetic.CosmeticManager;
import me.hektortm.wossystems.systems.cosmetic.cmd.CosmeticCommand;
import me.hektortm.wossystems.systems.cosmetic.cmd.QuickCommands;
import me.hektortm.wossystems.database.AsyncWriteQueue;
import me.hektortm.wossystems.database.DAOHub;
import me.hektortm.wossystems.player.Handoff;
import me.hektortm.wossystems.player.PlayerSessions;
import me.hektortm.wossystems.systems.economy.EcoManager;
import me.hektortm.wossystems.systems.economy.cmd.BalanceCommand;
import me.hektortm.wossystems.systems.economy.cmd.Coinflip;
import me.hektortm.wossystems.systems.economy.cmd.EcoCommand;
import me.hektortm.wossystems.systems.economy.cmd.PayCommand;
import me.hektortm.wossystems.systems.guis.InventoryClickListener;
import me.hektortm.wossystems.systems.interactions.InterListener;
import me.hektortm.wossystems.systems.linking.LinkCommand;
import me.hektortm.wossystems.systems.profiles.ProfileCommand;
import me.hektortm.wossystems.systems.profiles.ProfileDialogs;
import me.hektortm.wossystems.systems.regions.RegionHandler;
import me.hektortm.wossystems.systems.regions.RegionBossBar;
import me.hektortm.wossystems.systems.citems.cmd.SignCommand;
import me.hektortm.wossystems.systems.commands.BasicCommandExecutor;
import me.hektortm.wossystems.systems.cooldowns.CooldownManager;
import me.hektortm.wossystems.systems.cooldowns.cmd.CooldownCommand;
import me.hektortm.wossystems.systems.debug.DebugCommand;
import me.hektortm.wossystems.systems.debug.DebugLabels;
import me.hektortm.wossystems.systems.debug.DebugMode;
import me.hektortm.wossystems.systems.guis.GUIManager;
import me.hektortm.wossystems.systems.guis.cmd.GUICommand;
import me.hektortm.wossystems.systems.interactions.InteractionManager;
import me.hektortm.wossystems.systems.loottables.LoottableManager;
import me.hektortm.wossystems.systems.loottables.cmd.LoottableCommand;
import me.hektortm.wossystems.systems.tablist.TablistManager;
import me.hektortm.wossystems.systems.time.BossBarManager;
import me.hektortm.wossystems.systems.time.TimeEvents;
import me.hektortm.wossystems.systems.professions.fishing.FishingListener;
import me.hektortm.wossystems.systems.citems.cmd.CgiveCommand;
import me.hektortm.wossystems.systems.citems.cmd.CitemCommand;
import me.hektortm.wossystems.systems.citems.cmd.CremoveCommand;
import me.hektortm.wossystems.systems.interactions.cmd.InteractionCommand;
import me.hektortm.wossystems.systems.stats.StatsManager;
import me.hektortm.wossystems.systems.stats.cmd.GlobalStatCommand;
import me.hektortm.wossystems.systems.stats.cmd.StatsCommand;
import me.hektortm.wossystems.systems.quests.QuestEngine;
import me.hektortm.wossystems.systems.quests.QuestListener;
import me.hektortm.wossystems.systems.quests.cmd.QuestCommand;
import me.hektortm.wossystems.systems.unlockables.UnlockableManager;
import me.hektortm.wossystems.systems.unlockables.cmd.UnlockableCommand;
import me.hektortm.wossystems.action.ActionHandler;
import me.hektortm.wossystems.condition.ConditionHandler;
import me.hektortm.wossystems.job.DailyReset;
import me.hektortm.wossystems.permission.PermissionRegistry;
import me.hektortm.wossystems.placeholder.PlaceholderResolver;
import me.hektortm.wossystems.systems.commands.model.BasicCommand;
import me.hektortm.wosCore.LangManager;
import me.hektortm.wosCore.Utils;
import me.hektortm.wosCore.WoSCore;
import me.hektortm.wossystems.content.ContentRegistry;

import me.hektortm.wosCore.database.DatabaseManager;
import me.hektortm.wosCore.discord.DiscordLog;
import me.hektortm.wosCore.discord.DiscordLogger;
import me.hektortm.wosCore.logging.LogManager;
import org.aselstudios.luxdialoguesapi.DialogueProvider;
import org.aselstudios.luxdialoguesapi.LuxDialoguesAPI;
import org.bukkit.Bukkit;
import org.bukkit.command.*;
import org.bukkit.entity.Player;
import org.bukkit.event.Listener;
import org.bukkit.permissions.PermissionDefault;
import org.bukkit.plugin.Plugin;
import org.bukkit.plugin.java.JavaPlugin;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.sql.SQLException;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Main plugin class for WoSSystems.
 *
 * <p>Responsible for the full plugin lifecycle: initialising all managers,
 * registering WorldGuard flags, loading language files, wiring commands and
 * event listeners, and tearing everything down cleanly on disable.</p>
 *
 * <p>A singleton instance is available via {@link #getInstance()} after
 * {@link #onEnable()} returns.</p>
 */
public final class WoSSystems extends JavaPlugin {

    private static WoSSystems instance;
    private PacketEventsAPI packetEventsApi;
    private DAOHub daoHub;
    private me.hektortm.wossystems.systems.mail.MailClient mailClient;
    private me.hektortm.wossystems.systems.mail.ItemDelivery itemDelivery;
    private me.hektortm.wossystems.systems.mail.MailService mailService;
    private Handoff handoff;
    private WebhookServer webhookServer;
    private WoSCore core;
    private static LangManager lang;
    private LogManager log;
    private CitemManager citemManager;
    private CooldownManager cooldownManager;
    private EcoManager ecoManager;
    private StatsManager statsManager;
    private UnlockableManager unlockableManager;
    private ActionHandler actionHandler;
    private InteractionManager interactionManager;
    private me.hektortm.wossystems.systems.leaderboards.LeaderboardActions leaderboardActions;
    private PlaceholderResolver resolver;
    private ConditionHandler conditionHandler;
    private me.hektortm.wossystems.systems.crecipes.CrecipeManager crecipeManager;
    private ChatManager chatManager;
    private me.hektortm.wossystems.systems.chat.MsgService msgService;
    private NicknameManager nickManager;
    private Coinflip coinflipCommand;
    private LoottableManager lootTableManager;
    private GUIManager guiManager;
    private me.hektortm.wossystems.systems.cscreens.CscreenManager cscreenManager;
    private BossBarManager bossBarManager;
    private TimeEvents timeEvents;
    private RegionBossBar regionBossBarManager;
    private TablistManager tab;
    private final me.hektortm.wossystems.systems.tablist.Nametags nametags = new me.hektortm.wossystems.systems.tablist.Nametags();
    private me.hektortm.wossystems.systems.tablist.NetworkTablist networkTablist;
    private CosmeticManager cosmeticManager;
    private ProfileDialogs profileDialogs;
    private LuxDialoguesAPI luxApi;
    private CitemDisplays citemDisplays;
    private DailyReset dailyReset;
    private QuestEngine questEngine;
    private me.hektortm.wossystems.systems.magic.MagicSystem magic;
    private final DebugMode debugMode = new DebugMode();
    private final DebugLabels debugLabels = new DebugLabels(debugMode);


    public static StringFlag DISPLAY_NAME;
    public static StringFlag ENTER_INTERACTION;
    public static StringFlag LEAVE_INTERACTION;
    /** player → every WorldGuard region they stand in, most specific first (see {@code RegionHandler}). */
    public final Map<UUID, List<String>> playerRegions = new HashMap<>();

    @Override
    public void onEnable() {
        instance = this;
//        PacketEvents.getAPI().init();
//        packetEventsApi =  PacketEvents.getAPI();
//        SpigotEntityLibPlatform platform = new SpigotEntityLibPlatform(this);
//        APIConfig settings = new APIConfig(PacketEvents.getAPI())
//                .debugMode()
//                .tickTickables()
//                .trackPlatformEntities()
//                .usePlatformLogger();
//
//        EntityLib.init(platform, settings);
        luxApi = LuxDialoguesAPI.getAPI();
        try {
            core = WoSCore.getPlugin(WoSCore.class);
            if (core == null) {
                getLogger().severe("WoSCore not found. Disabling plugin.");
                Bukkit.getPluginManager().disablePlugin(this);
                return;
            }

            DatabaseManager databaseManager = core.getDatabaseManager();

            // Content and player/game state come from wos-api .
            ContentRegistry content = new ContentRegistry(this);
            daoHub = new DAOHub(databaseManager, core.getApi(), content);
            // Mail: the mailbox routes, and the one way the plugin hands out items (what doesn't fit is mailed).
            mailClient = me.hektortm.wossystems.systems.mail.MailClient.of(core.getApi(),
                    task -> Bukkit.getScheduler().runTaskAsynchronously(this, task), getLogger());
            itemDelivery = new me.hektortm.wossystems.systems.mail.ItemDelivery(mailClient::overflow,
                    stack -> me.hektortm.wossystems.systems.mail.Stacks.attachment(stack,
                            me.hektortm.wossystems.systems.citems.CitemManager.citemIdOf(stack)),
                    me.hektortm.wossystems.systems.citems.CitemManager::citemIdOf,
                    task -> Bukkit.getScheduler().runTask(this, task),
                    (player, key, count) -> me.hektortm.wosCore.Utils.info(player, "mail", key, "%count%", String.valueOf(count)),
                    getLogger());
            // Tab completion suggests the ids of whatever content is loaded.
            me.hektortm.wossystems.command.TabCompletion.contentSource(type -> {
                var store = content.store(type);
                return store == null ? java.util.List.of() : store.asMap().keySet();
            });
            // Session hand-off between servers sharing player data: a login takes the player's
            // lease first; other servers ask this one to release over the Redis bus.
            PlayerSessions sessions = daoHub.getSessions();
            handoff = Handoff.create(core.getApi(), core.network(), sessions.frozen(),
                    AsyncWriteQueue::barrier, uuid -> sessions.get(uuid) != null,
                    sessions::leavingSaveOnMainThread, getLogger());
            handoff.register();
            sessions.useHandoff(handoff);
            // Registered before anything else so sessions load ahead of other login handlers.
            eventReg(sessions);

            databaseManager.initializeAllDAOs();

            // Content must be loaded before the managers below are built — several
            // (time events, custom commands) read definitions on construction.
            if (!content.preloadAll()) {
                getLogger().severe("Could not load game content from wos-api (" + getCore().getConfig().getString("api.url")
                        + "). Check that the API is running and WoSCore's api.token is set. Disabling WoSSystems.");
                Bukkit.getPluginManager().disablePlugin(this);
                return;
            }
        } catch (SQLException e) {
            System.out.println("Failed to connect to Database"+ e.getMessage());
            Bukkit.getPluginManager().disablePlugin(this);
            return;
        }



        bossBarManager = new BossBarManager();
        regionBossBarManager = new RegionBossBar();
        tab = new TablistManager(this, nametags);
        timeEvents = new TimeEvents(daoHub, bossBarManager);
        lang = new LangManager(core);
        log = new LogManager(lang, core);

        statsManager = new StatsManager(daoHub);
        ecoManager = new EcoManager(daoHub);
        unlockableManager = new UnlockableManager(daoHub);

        citemManager = new CitemManager(daoHub);
        citemDisplays = new CitemDisplays(daoHub);

        resolver = new PlaceholderResolver(daoHub);
        conditionHandler = new ConditionHandler(daoHub);
        guiManager = new GUIManager(daoHub);

        actionHandler = new ActionHandler(daoHub);
        cscreenManager = new me.hektortm.wossystems.systems.cscreens.CscreenManager(daoHub);
        mailService = new me.hektortm.wossystems.systems.mail.MailService(this, daoHub, mailClient);
        mailService.reloadSettings();
        interactionManager = new InteractionManager(daoHub);
        cooldownManager = new CooldownManager(daoHub);
        // Leaderboards: changes go to the API, then to the other servers of the realm (Redis; nothing without it).
        java.util.concurrent.Executor onMain = task -> getServer().getScheduler().runTask(this, task);
        leaderboardActions = new me.hektortm.wossystems.systems.leaderboards.LeaderboardActions(daoHub.getLeaderboardDAO(),
                daoHub.getTimerDAO(), daoHub.getSessions(), daoHub.getWriter(), core.network(), WoSCore.identity().realm(), onMain);
        new me.hektortm.wossystems.systems.leaderboards.NetworkLeaderboards(WoSCore.identity().id(), WoSCore.identity().realm(), onMain,
                leaderboardActions::clearSource, daoHub.getLeaderboardDAO()::refresh).register(core.network());
        nickManager = new NicknameManager(daoHub);
        profileDialogs = new ProfileDialogs(daoHub, nickManager);
        chatManager = new ChatManager(daoHub, nickManager, getPlaceholderResolver(), profileDialogs);
        msgService = new me.hektortm.wossystems.systems.chat.MsgService(this, core.network(), core.networkOnline(),
                WoSCore.identity().id(), lang);

        lootTableManager = new LoottableManager(daoHub);
        coinflipCommand = new Coinflip(ecoManager, this, lang);
        cosmeticManager = new CosmeticManager(daoHub, getPlaceholderResolver());

// Initialize the remaining managers
        crecipeManager = new me.hektortm.wossystems.systems.crecipes.CrecipeManager(daoHub);
        questEngine = new QuestEngine(this, daoHub);
        magic = new me.hektortm.wossystems.systems.magic.MagicSystem(this, daoHub);
        // The writes a quit makes (QuitListener, QuestListener); they also run when another
        // server takes a player over before this server sees the quit (session hand-off).
        daoHub.getSessions().onLeaving(uuid -> {
            daoHub.getUnlockableDAO().removeAllTemps(uuid);
            questEngine.saveForLeaving(uuid);
        });
        // "Reset my test progress" while online: the quest runs held here are the deleted ones.
        daoHub.getSessions().onReset(session -> {
            Player p = Bukkit.getPlayer(session.uuid());
            if (p != null) questEngine.resetRuns(p);
        });

        dailyReset = new DailyReset(daoHub);



        // Check for core initialization
        if (core != null) {
            lang.loadLangFileExternal(this, "citems", core);
            lang.loadLangFileExternal(this, "stats", core);
            lang.loadLangFileExternal(this, "unlockables", core);
            lang.loadLangFileExternal(this, "economy", core);
            lang.loadLangFileExternal(this, "nicknames", core);
            lang.loadLangFileExternal(this, "chat", core);
            lang.loadLangFileExternal(this, "loottables", core);
            lang.loadLangFileExternal(this, "cosmetics", core);
            lang.loadLangFileExternal(this, "cooldowns", core);
            lang.loadLangFileExternal(this, "interactions", core);
            lang.loadLangFileExternal(this, "guis", core);
            lang.loadLangFileExternal(this, "cscreens", core);
            lang.loadLangFileExternal(this, "timers", core);
            lang.loadLangFileExternal(this, "leaderboards", core);
            lang.loadLangFileExternal(this, "mail", core);
            lang.loadLangFileExternal(this, "activities", core);
            lang.loadLangFileExternal(this, "quests", core);
            lang.loadLangFileExternal(this, "dialogs", core);
            lang.loadLangFileExternal(this, "global_stats", core);
            lang.loadLangFileExternal(this, "bugs", core);
            lang.loadLangFileExternal(this, "debug", core);
            lang.loadLangFileExternal(this, "help", core);
            lang.loadLangFileExternal(this, "resourcepack", core);
            lang.loadLangFileExternal(this, "magic", core);
            lang.loadLangFileExternal(this, "magic_spell", core);
            lang.loadLangFileExternal(this, "magic_mana", core);
            lang.loadLangFileExternal(this, "magic_wand", core);
        } else {
            getLogger().severe("WoSCore not found. Disabling WoSSystems");
        }

        // Finalize initialization

        for (Player p : Bukkit.getOnlinePlayers()) {
            bossBarManager.removeBossBar(p);
            bossBarManager.createBossBar(p);
            regionBossBarManager.removeBossBar(p);
            regionBossBarManager.createBossBar(p);
        }
        // Time events run on real time: the activity boss bar and the start / end interactions.
        timeEvents.start();
        registerBasicCommands();
        registerCommands();
        registerEvents();
        // The portal's resource pack: sent on join, refreshed (batched) when the portal changes it.
        var resourcePacks = me.hektortm.wossystems.systems.resourcepack.ResourcePackService.create(this);
        daoHub.setResourcePacks(resourcePacks);
        eventReg(resourcePacks);
        resourcePacks.start();
        // Placed items a pull-back took away: their displays and blocks leave this world now.
        PlacedRemovals placedRemovals = new PlacedRemovals(this, daoHub.getCitemDAO());
        eventReg(placedRemovals);
        placedRemovals.start();
        //interactionManager.loadInteraction();
        interactionManager.interactionTask();
        guiManager.startRefresh();
        questEngine.startTasks();
        for (Player p : Bukkit.getOnlinePlayers()) questEngine.load(p); // after a reload
        tab.runTablist();
        // Only with the bus on: a lone server has nobody else to show and must not ask wos-api every 5 s.
        if (core.network().isEnabled() && core.networkOnline() != null) {
            networkTablist = new me.hektortm.wossystems.systems.tablist.NetworkTablist(this, core.networkOnline(), WoSCore.identity().id(), nametags);
            networkTablist.start();
        }
        cooldownManager.start();
        new me.hektortm.wossystems.systems.timers.TimerManager(daoHub.getTimerDAO()).start();
        // Leaderboards: read off the main thread every 30 s, and at once after a new best time here.
        daoHub.getLeaderboardDAO().useExecutor(task -> getServer().getScheduler().runTaskAsynchronously(this, task));
        daoHub.getTimerDAO().onNewBest(id -> daoHub.getLeaderboardDAO().refreshSource("timer", id));
        getServer().getScheduler().runTaskTimerAsynchronously(this, daoHub.getLeaderboardDAO()::refreshAll, 20L, 600L);
        crecipeManager.start();
        dailyReset.startResetTimer();

        // Optional: without it, portal edits just don't hot-reload — never disable the plugin over it.
        try {
            webhookServer = new WebhookServer(this, daoHub);
            webhookServer.start();
        } catch (IOException e) {
            getLogger().severe("[Webhook] Failed to start on port " + getConfig().getInt("webhook.port")
                    + ": " + e.getMessage() + " — portal edits will not hot-reload (is another process on that port? wos-api uses 8080)");
        }
        this.saveDefaultConfig();
        PermissionRegistry.registerAll(this, PermissionDefault.OP);
    }

    @Override
    public void onDisable() {
        // onEnable may have stopped early (missing WoSCore, API unreachable), so any
        // of these can still be null here.
        // Player mail packages waiting for their dialog live only in memory: give them back first.
        if (mailService != null) mailService.sendBox().returnAll(Bukkit::getPlayer);
        for (Player p : Bukkit.getOnlinePlayers()) {
            if (bossBarManager != null) bossBarManager.removeBossBar(p);
            if (regionBossBarManager != null) regionBossBarManager.removeBossBar(p);
            if (interactionManager != null) interactionManager.getHologramManager().removeAllHolograms(p);
            if (interactionManager != null) interactionManager.getDisplayManager().removeAllDisplays(p);
        }
        if (questEngine != null) {
            for (Player p : Bukkit.getOnlinePlayers()) questEngine.unload(p);
            questEngine.shutdown();
        }
        if (networkTablist != null) networkTablist.stop();
        nametags.clear();
//        PacketEvents.getAPI().terminate();
        if (webhookServer != null) webhookServer.stop();
        if (crecipeManager != null) crecipeManager.stop();
        PermissionRegistry.unregisterAll();
        AsyncWriteQueue.shutdown(); // flush all pending DB writes before the JVM exits
        if (handoff != null) {
            // Players are still online here (plugins stop before players are kicked): their
            // data is written now, so hand their leases back for the server they go to next.
            if (daoHub != null) handoff.releaseAllNow(daoHub.getSessions().onlineIds(), java.time.Duration.ofSeconds(5));
            handoff.shutdown();
        }
    }

    @Override
    public void onLoad() {
//        PacketEvents.setAPI(SpigotPacketEventsBuilder.build(this));
//        PacketEvents.getAPI().load();

        FlagRegistry registry = WorldGuard.getInstance().getFlagRegistry();

        DISPLAY_NAME = registerStringFlag("display-name", registry);
        ENTER_INTERACTION = registerStringFlag("enter-interaction", registry);
        LEAVE_INTERACTION = registerStringFlag("leave-interaction", registry);
        me.hektortm.wossystems.systems.magic.cast.MagicFlags.register(registry); // wos-spells

    }

    /**
     * Attempts to register a {@link StateFlag} with WorldGuard.  If a flag with
     * the same name already exists and is a {@code StateFlag}, no action is taken.
     *
     * @param flagName the WorldGuard flag name
     * @param registry the WorldGuard flag registry
     */
    private void registerStateFlag(String flagName, FlagRegistry registry) {
        try {
            StateFlag flag = new StateFlag(flagName, false);
            registry.register(flag);
        } catch (FlagConflictException e) {
            Flag<?> existing = registry.get(flagName);
            if (existing instanceof StateFlag) {
                Bukkit.getLogger().warning("Flag already exists");
            } else {
                Bukkit.getLogger().warning("wtf is happening");
            }
        }
    }

    /**
     * Attempts to register a {@link StringFlag} with WorldGuard.  If a flag with
     * the same name already exists and is a {@code StringFlag}, the existing flag
     * is returned.  Returns {@code null} if there is a type conflict.
     *
     * @param flagName the WorldGuard flag name
     * @param registry the WorldGuard flag registry
     * @return the registered or pre-existing {@link StringFlag}, or {@code null}
     */
    private StringFlag registerStringFlag(String flagName, FlagRegistry registry) {
        try {
            StringFlag flag = new StringFlag(flagName);
            registry.register(flag);
            return flag;
        } catch (FlagConflictException e) {
            Flag<?> existing = registry.get(flagName);
            if (existing instanceof StringFlag) {
                Bukkit.getLogger().warning("Flag already exists");
                return (StringFlag) existing;
            } else {
                Bukkit.getLogger().warning("Flag conflict with incompatible type!");
                return null;
            }
        }
    }

    /**
     * Dynamically registers a Bukkit command executor for each {@link BasicCommand}
     * loaded from the database, binding each command to an interaction.
     */
    private void registerBasicCommands() {
        for (BasicCommand command : daoHub.getCommandsDAO().getCommands()) {
            registerCommand(command.getCommand(), new BasicCommandExecutor(command));
        }
    }

    /**
     * Dynamically registers a plugin command at runtime by reflectively accessing
     * the server's {@code commandMap}.  Used for commands that are not declared in
     * {@code plugin.yml} (e.g. database-driven basic commands).
     *
     * @param commandName the name of the command to register
     * @param executor    the executor that handles the command
     */
    private void registerCommand(String commandName, CommandExecutor executor) {
        try {
            // Get the server's command map
            Field commandMapField = Bukkit.getServer().getClass().getDeclaredField("commandMap");
            commandMapField.setAccessible(true);
            CommandMap commandMap = (CommandMap) commandMapField.get(Bukkit.getServer());

            // Create a new PluginCommand
            Constructor<PluginCommand> constructor = PluginCommand.class.getDeclaredConstructor(String.class, Plugin.class);
            constructor.setAccessible(true);
            PluginCommand command = constructor.newInstance(commandName, this);

            // Set the executor
            command.setExecutor(executor);

            // Register the command
            commandMap.register(commandName, command);
        } catch (Exception e) {
            getLogger().severe("Failed to register command: " + commandName);
            e.printStackTrace();
        }
    }

    private void registerCommands() {

        //cmdReg("opengui", new GUIcommand(guiManager, interactionManager));
        cmdReg("interaction", new InteractionCommand(daoHub));
        cmdReg("citem", new CitemCommand(daoHub));
        cmdReg("cgive", new CgiveCommand(citemManager));
        cmdReg("cremove", new CremoveCommand(daoHub));
        cmdReg("stats", new StatsCommand(statsManager));
        cmdReg("globalstats", new GlobalStatCommand(statsManager));
        cmdReg("unlockable", new UnlockableCommand(daoHub));
        cmdReg("economy", new EcoCommand(ecoManager, lang, log));
        cmdReg("balance", new BalanceCommand(ecoManager, core));
        cmdReg("pay", new PayCommand(ecoManager, lang));
        cmdReg("baltop", new me.hektortm.wossystems.systems.economy.cmd.BaltopCommand(ecoManager, lang, core.getApi()));
        cmdReg("coinflip", coinflipCommand);
        cmdReg("nickname", new NicknameCommand());
        cmdReg("msg", new me.hektortm.wossystems.systems.chat.cmd.MsgCommand(msgService));
        cmdReg("r", new me.hektortm.wossystems.systems.chat.cmd.ReplyCommand(msgService));
        cmdReg("loottable", new LoottableCommand(daoHub, lootTableManager));
        cmdReg("sign", new SignCommand(citemManager, ecoManager));
        cmdReg("cosmetic", new CosmeticCommand(cosmeticManager, daoHub));
        cmdReg("badges", new QuickCommands.BadgeCommand());
        cmdReg("titles", new QuickCommands.TitleCommand());
        cmdReg("profile", new ProfileCommand(profileDialogs));
        cmdReg("gui", new GUICommand(daoHub));
        cmdReg("cscreen", new me.hektortm.wossystems.systems.cscreens.cmd.CscreenCommand(cscreenManager));
        cmdReg("timer", new me.hektortm.wossystems.systems.timers.cmd.TimerCommand(daoHub.getTimerDAO()));
        cmdReg("leaderboard", new me.hektortm.wossystems.systems.leaderboards.cmd.LeaderboardCommand(daoHub.getLeaderboardDAO(), leaderboardActions));
        cmdReg("mail", new me.hektortm.wossystems.systems.mail.cmd.MailCommand(mailService, mailClient));
        cmdReg("wosdebug", new DebugCommand(debugMode));
        cmdReg("woshelp", new me.hektortm.wossystems.systems.help.StaffHelpCommand());
        cmdReg("wos", new me.hektortm.wossystems.network.WosConsoleCommand());
        cmdReg("cooldown", new CooldownCommand(daoHub));
        cmdReg("link", new LinkCommand());
        cmdReg("dialog", new me.hektortm.wossystems.systems.dialogs.cmd.DialogCommand(daoHub));
        cmdReg("quest", new QuestCommand(questEngine));
        cmdReg("spell", me.hektortm.wossystems.systems.magic.cmd.MagicCommands.spell(this, magic));
        cmdReg("mana", me.hektortm.wossystems.systems.magic.cmd.MagicCommands.mana(magic));
        cmdReg("wand", me.hektortm.wossystems.systems.magic.cmd.MagicCommands.wand(magic));
        cmdReg("spells", me.hektortm.wossystems.systems.magic.cmd.MagicCommands.spells(magic));
        cmdReg("bug", new BugCommand(this));
    }

    private void registerEvents() {
        eventReg(new InterListener(daoHub));
        eventReg(mailService);
        eventReg(mailService == null ? null : mailService.gui());
        eventReg(mailService == null ? null : mailService.sendBox());
        eventReg(new DropListener());
        eventReg(new HoverListener(citemManager));
        eventReg(new CitemListener(daoHub));
        eventReg(new WearListener());
        eventReg(new StashListener());
        eventReg(new QuitListener(core, unlockableManager, daoHub, coinflipCommand, this));
        eventReg(new FishingListener(daoHub));
        eventReg(new JoinListener(this, daoHub));
        eventReg(new ChatListener(chatManager, unlockableManager, core.network()));
        // Chat lines typed on other servers (nothing arrives without Redis). Chat has no channels yet: everyone reads "global".
        new me.hektortm.wossystems.systems.chat.NetworkChat(me.hektortm.wosCore.WoSCore.identity().id(),
                task -> getServer().getScheduler().runTask(this, task),
                () -> getServer().getOnlinePlayers(),
                (viewer, channel) -> me.hektortm.wossystems.systems.chat.NetworkChat.GLOBAL.equals(channel),
                getLogger()).register(core.network());
        // /msg from other servers, staff warnings from other servers, and network-wide join / leave lines (all need Redis).
        String selfId = WoSCore.identity().id();
        java.util.concurrent.Executor mainThread = task -> getServer().getScheduler().runTask(this, task);
        eventReg(msgService);
        new me.hektortm.wossystems.systems.chat.NetworkMsg(selfId, mainThread, uuid -> getServer().getPlayer(uuid),
                msgService.book(), msgService::fromLine).register(core.network());
        new me.hektortm.wossystems.systems.chat.NetworkStaffAlerts(selfId, mainThread, log::sendWarning).register(core.network());
        me.hektortm.wossystems.network.NetworkJoinLeave joinLeave = new me.hektortm.wossystems.network.NetworkJoinLeave(selfId, mainThread,
                core.network()::publish, line -> getServer().broadcast(
                        net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer.legacySection().deserialize(line)),
                java.time.Instant::now);
        joinLeave.register(core.network());
        eventReg(new me.hektortm.wossystems.network.NetworkJoinLeaveListener(this, core.network(), core.networkOnline(), joinLeave));
        eventReg(new RegionHandler(regionBossBarManager));
        eventReg(new BackpackListener());
        eventReg(guiManager); // the same instance that opens GUIs, so clicks see what it opened
        eventReg(new QuestListener(questEngine));
        eventReg(questEngine.clicks().menu());
        eventReg(new me.hektortm.wossystems.systems.crecipes.CrecipeListener(crecipeManager));
        eventReg(debugMode);
        eventReg(debugLabels);
        getServer().getPluginManager().registerEvents(new InventoryClickListener(ecoManager, coinflipCommand, lang, nickManager.getNickRequests() ,nickManager, daoHub), this);
    }

    /**
     * Writes a log entry using the JUL {@link Logger} with the given name.
     *
     * @param name    the logger name (typically a class or system identifier)
     * @param level   the logging level
     * @param message the message to log
     */
    public void writeLog(String name, Level level, String message) {
        Logger LOGGER = Logger.getLogger(name);
        LOGGER.log(level, message);
    }

    private void eventReg(Listener l) {
        if (l == null) return;
        getServer().getPluginManager().registerEvents(l, this);
    }

    private void cmdReg(String cmd, CommandExecutor e) {
        this.getCommand(cmd).setExecutor(e);
    }

    /**
     * Sends a localised economy-prefixed message to a command sender.
     *
     * @param sender the recipient
     * @param file   the language file key
     * @param msg    the message key within that file
     */
    public static void ecoMsg(CommandSender sender, String file, String msg) {
        sender.sendMessage(lang.getMessage("general","prefix.economy")+lang.getMessage(file, msg));
    }

    /**
     * Sends a localised economy message with one placeholder substitution.
     *
     * @param sender  the recipient
     * @param file    the language file key
     * @param msg     the message key within that file
     * @param oldChar the placeholder string to replace
     * @param value   the replacement value
     */
    public static void ecoMsg1Value(CommandSender sender,String file, String msg, String oldChar, String value) {
        String message = lang.getMessage(file, msg).replace(oldChar, value);
        String newMessage = lang.getMessage("general","prefix.economy")+message;
        sender.sendMessage(Utils.replaceColorPlaceholders(newMessage));
    }

    /**
     * Sends a localised economy message with two placeholder substitutions.
     *
     * @param sender   the recipient
     * @param file     the language file key
     * @param msg      the message key within that file
     * @param oldChar1 first placeholder string to replace
     * @param value1   replacement for the first placeholder
     * @param oldChar2 second placeholder string to replace
     * @param value2   replacement for the second placeholder
     */
    public static void ecoMsg2Values(CommandSender sender,String file, String msg, String oldChar1, String value1, String oldChar2, String value2) {
        String message = lang.getMessage(file, msg).replace(oldChar1, value1).replace(oldChar2, value2);
        String newMessage = lang.getMessage("general","prefix.economy")+message;
        sender.sendMessage(Utils.replaceColorPlaceholders(newMessage));
    }

    /**
     * Sends a localised economy message with three placeholder substitutions.
     *
     * @param sender   the recipient
     * @param file     the language file key
     * @param msg      the message key within that file
     * @param oldChar1 first placeholder string to replace
     * @param value1   replacement for the first placeholder
     * @param oldChar2 second placeholder string to replace
     * @param value2   replacement for the second placeholder
     * @param oldChar3 third placeholder string to replace
     * @param value3   replacement for the third placeholder
     */
    public static void ecoMsg3Values(CommandSender sender,String file, String msg, String oldChar1, String value1, String oldChar2, String value2, String oldChar3, String value3) {
        String message = lang.getMessage(file, msg).replace(oldChar1, value1).replace(oldChar2, value2).replace(oldChar3, value3);
        String newMessage = lang.getMessage("general", "prefix.economy") + message;
        sender.sendMessage(Utils.replaceColorPlaceholders(newMessage));
    }

    /**
     * Posts a structured log entry to Discord via {@link DiscordLogger}.
     *
     * @param level   the severity level
     * @param uuid    a short identifier string for the log entry (e.g. a code location tag)
     * @param message the log message
     * @param e       an optional exception to include; may be {@code null}
     */
    public static void discordLog(Level level, String uuid, String message, @Nullable Exception e) {
        DiscordLogger.log(new DiscordLog(
                level,
                WoSSystems.getPlugin(WoSSystems.class),
                uuid,
                message,
                e
        ));
    }

    /** @return the singleton plugin instance */
    public static WoSSystems getInstance() {
        return instance;
    }
    public WoSCore getCore() {
        return core;
    }
    /** The nametags above players' heads (prefix and name, like the tab list). */
    public me.hektortm.wossystems.systems.tablist.Nametags getNametags() {
        return nametags;
    }
    public LogManager getLogManager() {
        return log;
    }
    public LangManager getLangManager() {
        return lang;
    }
    public PlaceholderResolver getPlaceholderResolver() {
        return resolver;
    }
    public StatsManager getStatsManager() {
        return statsManager;
    }
    public EcoManager getEcoManager() {
        return ecoManager;
    }
    public CooldownManager getCooldownManager() {
        return cooldownManager;
    }
    public UnlockableManager getUnlockableManager() {
        return unlockableManager;
    }
    public CitemManager getCitemManager() {
        return citemManager;
    }
    /** The mailbox routes of wos-api. */
    public me.hektortm.wossystems.systems.mail.MailClient getMailClient() {
        return mailClient;
    }
    /** The mailbox in game (null before the plugin finished starting). */
    public me.hektortm.wossystems.systems.mail.MailService getMailService() {
        return mailService;
    }
    /** How the plugin hands items to players: what doesn't fit goes to the mail. */
    public me.hektortm.wossystems.systems.mail.ItemDelivery getItemDelivery() {
        return itemDelivery;
    }
    public CitemDisplays getCitemDisplays() {
        return citemDisplays;
    }
    public BossBarManager getBossBarManager() {
        return bossBarManager;
    }
    public RegionBossBar getRegionBossBarManager() {
        return regionBossBarManager;
    }
    public ChatManager getChatManager() {
        return chatManager;
    }
    public CosmeticManager getCosmeticManager() {
        return cosmeticManager;
    }
    public ProfileDialogs getProfileDialogs() {
        return profileDialogs;
    }
    public ConditionHandler getConditionHandler() {
        return conditionHandler;
    }
    public ActionHandler getActionHandler() {
        return actionHandler;
    }
    public InteractionManager getInteractionManager() {
        return interactionManager;
    }
    public me.hektortm.wossystems.systems.leaderboards.LeaderboardActions getLeaderboardActions() {
        return leaderboardActions;
    }
    public GUIManager getGuiManager() {
        return guiManager;
    }
    public me.hektortm.wossystems.systems.cscreens.CscreenManager getCscreenManager() {
        return cscreenManager;
    }
    public DebugMode getDebugMode() {
        return debugMode;
    }
    public DebugLabels getDebugLabels() {
        return debugLabels;
    }
    public NicknameManager getNickManager() {
        return nickManager;
    }
    public DialogueProvider getDialogueApi() {
        return LuxDialoguesAPI.getProvider();
    }
    public PacketEventsAPI getPacketEventsAPI() {
        return packetEventsApi;
    }
    public me.hektortm.wossystems.systems.crecipes.CrecipeManager getCrecipeManager() {
        return crecipeManager;
    }
    /** WoS magic (spells, wands, mana); null before onEnable built it. */
    public me.hektortm.wossystems.systems.magic.MagicSystem getMagic() {
        return magic;
    }

    public QuestEngine getQuestEngine() {
        return questEngine;
    }
    public LoottableManager getLootTableManager() {
        return lootTableManager;
    }

    /** @return player UUID → every WorldGuard region they stand in, most specific first */
    public Map<UUID, List<String>> getPlayerRegions() {
        return playerRegions;
    }

    /** @return the most specific region the player stands in (highest priority, child before parent), or null */
    public String getPlayerRegion(UUID player) {
        List<String> regions = playerRegions.get(player);
        return regions == null || regions.isEmpty() ? null : regions.get(0);
    }

}
