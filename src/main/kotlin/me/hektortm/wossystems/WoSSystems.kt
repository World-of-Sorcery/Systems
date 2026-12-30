package me.hektortm.wossystems

import com.sk89q.worldguard.WorldGuard
import com.sk89q.worldguard.protection.flags.StringFlag
import com.sk89q.worldguard.protection.flags.registry.FlagConflictException
import com.sk89q.worldguard.protection.flags.registry.FlagRegistry
import me.hektortm.wosCore.LangManager
import me.hektortm.wosCore.Utils
import me.hektortm.wosCore.WoSCore
import me.hektortm.wosCore.discord.DiscordLog
import me.hektortm.wosCore.discord.DiscordLogger
import me.hektortm.wosCore.logging.LogManager
import me.hektortm.wossystems.action.ActionHandler
import me.hektortm.wossystems.command.TabArg
import me.hektortm.wossystems.command.TabCompletion
import me.hektortm.wossystems.condition.ConditionHandler
import me.hektortm.wossystems.content.ContentRegistry
import me.hektortm.wossystems.database.AsyncWriteQueue
import me.hektortm.wossystems.database.DAOHub
import me.hektortm.wossystems.job.JobRules
import me.hektortm.wossystems.job.PeriodResets
import me.hektortm.wossystems.network.NetworkJoinLeave
import me.hektortm.wossystems.network.NetworkJoinLeaveListener
import me.hektortm.wossystems.network.WosConsoleCommand
import me.hektortm.wossystems.permission.PermissionRegistry
import me.hektortm.wossystems.placeholder.PlaceholderResolver
import me.hektortm.wossystems.player.Handoff
import me.hektortm.wossystems.player.JoinListener
import me.hektortm.wossystems.player.NetworkShared
import me.hektortm.wossystems.player.QuitListener
import me.hektortm.wossystems.systems.backpack.BackpackListener
import me.hektortm.wossystems.systems.bugs.BugCommand
import me.hektortm.wossystems.systems.chat.ChatListener
import me.hektortm.wossystems.systems.chat.ChatManager
import me.hektortm.wossystems.systems.chat.MsgService
import me.hektortm.wossystems.systems.chat.NetworkChat
import me.hektortm.wossystems.systems.chat.NetworkMsg
import me.hektortm.wossystems.systems.chat.NetworkStaffAlerts
import me.hektortm.wossystems.systems.chat.NicknameManager
import me.hektortm.wossystems.systems.chat.cmd.MsgCommand
import me.hektortm.wossystems.systems.chat.cmd.NicknameCommand
import me.hektortm.wossystems.systems.chat.cmd.ReplyCommand
import me.hektortm.wossystems.systems.citems.CitemDisplays
import me.hektortm.wossystems.systems.citems.CitemListener
import me.hektortm.wossystems.systems.citems.CitemManager
import me.hektortm.wossystems.systems.citems.DropListener
import me.hektortm.wossystems.systems.citems.HoverListener
import me.hektortm.wossystems.systems.citems.PlacedRemovals
import me.hektortm.wossystems.systems.citems.StashListener
import me.hektortm.wossystems.systems.citems.WearListener
import me.hektortm.wossystems.systems.citems.cmd.CgiveCommand
import me.hektortm.wossystems.systems.citems.cmd.CitemCommand
import me.hektortm.wossystems.systems.citems.cmd.CremoveCommand
import me.hektortm.wossystems.systems.citems.cmd.SignCommand
import me.hektortm.wossystems.systems.commands.BasicCommandExecutor
import me.hektortm.wossystems.systems.cooldowns.CooldownManager
import me.hektortm.wossystems.systems.cooldowns.cmd.CooldownCommand
import me.hektortm.wossystems.systems.cosmetic.CosmeticManager
import me.hektortm.wossystems.systems.cosmetic.cmd.CosmeticCommand
import me.hektortm.wossystems.systems.cosmetic.cmd.QuickCommands
import me.hektortm.wossystems.systems.crecipes.CrecipeListener
import me.hektortm.wossystems.systems.crecipes.CrecipeManager
import me.hektortm.wossystems.systems.cscreens.CscreenManager
import me.hektortm.wossystems.systems.cscreens.cmd.CscreenCommand
import me.hektortm.wossystems.systems.debug.DebugCommand
import me.hektortm.wossystems.systems.debug.DebugLabels
import me.hektortm.wossystems.systems.debug.DebugMode
import me.hektortm.wossystems.systems.dialogs.cmd.DialogCommand
import me.hektortm.wossystems.systems.economy.EcoManager
import me.hektortm.wossystems.systems.economy.cmd.BalanceCommand
import me.hektortm.wossystems.systems.economy.cmd.BaltopCommand
import me.hektortm.wossystems.systems.economy.cmd.Coinflip
import me.hektortm.wossystems.systems.economy.cmd.EcoCommand
import me.hektortm.wossystems.systems.economy.cmd.PayCommand
import me.hektortm.wossystems.systems.guis.GUIManager
import me.hektortm.wossystems.systems.guis.InventoryClickListener
import me.hektortm.wossystems.systems.guis.cmd.GUICommand
import me.hektortm.wossystems.systems.help.StaffHelpCommand
import me.hektortm.wossystems.systems.interactions.InterListener
import me.hektortm.wossystems.systems.interactions.InteractionManager
import me.hektortm.wossystems.systems.interactions.cmd.InteractionCommand
import me.hektortm.wossystems.systems.leaderboards.LeaderboardActions
import me.hektortm.wossystems.systems.leaderboards.NetworkLeaderboards
import me.hektortm.wossystems.systems.leaderboards.cmd.LeaderboardCommand
import me.hektortm.wossystems.systems.linking.LinkCommand
import me.hektortm.wossystems.systems.loottables.LoottableManager
import me.hektortm.wossystems.systems.loottables.cmd.LoottableCommand
import me.hektortm.wossystems.systems.magic.MagicSystem
import me.hektortm.wossystems.systems.magic.cast.MagicFlags
import me.hektortm.wossystems.systems.magic.cmd.MagicCommands
import me.hektortm.wossystems.systems.mail.ItemDelivery
import me.hektortm.wossystems.systems.mail.MailClient
import me.hektortm.wossystems.systems.mail.MailService
import me.hektortm.wossystems.systems.mail.Stacks
import me.hektortm.wossystems.systems.mail.cmd.MailCommand
import me.hektortm.wossystems.systems.moderation.EntryKind
import me.hektortm.wossystems.systems.moderation.JoinAddress
import me.hektortm.wossystems.systems.moderation.ModerationClient
import me.hektortm.wossystems.systems.moderation.ModerationService
import me.hektortm.wossystems.systems.moderation.ModerationTexts
import me.hektortm.wossystems.systems.moderation.MuteListener
import me.hektortm.wossystems.systems.moderation.NetworkKick
import me.hektortm.wossystems.systems.moderation.NetworkNames
import me.hektortm.wossystems.systems.moderation.WarningDialogs
import me.hektortm.wossystems.systems.moderation.cmd.HistoryCommand
import me.hektortm.wossystems.systems.moderation.cmd.LiftCommand
import me.hektortm.wossystems.systems.moderation.cmd.ModerationCalls
import me.hektortm.wossystems.systems.moderation.cmd.PunishCommand
import me.hektortm.wossystems.systems.moderation.cmd.ReportCommand
import me.hektortm.wossystems.systems.moderation.filter.ChatCase
import me.hektortm.wossystems.systems.moderation.filter.ChatFilter
import me.hektortm.wossystems.systems.moderation.filter.ChatLines
import me.hektortm.wossystems.systems.moderation.filter.FilterAlerts
import me.hektortm.wossystems.systems.moderation.filter.FilterClient
import me.hektortm.wossystems.systems.moderation.filter.Outbox
import me.hektortm.wossystems.systems.moderation.filter.PrivateMessage
import me.hektortm.wossystems.systems.moderation.filter.TalkCommandFilter
import me.hektortm.wossystems.systems.fishing.FishingListener
import me.hektortm.wossystems.systems.fishing.JournalMenu
import me.hektortm.wossystems.systems.fishing.cmd.FishingCommand
import me.hektortm.wossystems.systems.profiles.ProfileCommand
import me.hektortm.wossystems.systems.profiles.ProfileDialogs
import me.hektortm.wossystems.systems.quests.QuestEngine
import me.hektortm.wossystems.systems.quests.QuestHooks
import me.hektortm.wossystems.systems.quests.QuestListener
import me.hektortm.wossystems.systems.quests.cmd.QuestCommand
import me.hektortm.wossystems.systems.regions.RegionBossBar
import me.hektortm.wossystems.systems.regions.CollisionFlag
import me.hektortm.wossystems.systems.regions.RegionHandler
import me.hektortm.wossystems.systems.resourcepack.PackCommand
import me.hektortm.wossystems.systems.resourcepack.ResourcePackService
import me.hektortm.wossystems.systems.stats.StatsManager
import me.hektortm.wossystems.systems.stats.cmd.GlobalStatCommand
import me.hektortm.wossystems.systems.stats.cmd.StatsCommand
import me.hektortm.wossystems.systems.tablist.Nametags
import me.hektortm.wossystems.systems.tablist.NetworkTablist
import me.hektortm.wossystems.systems.tablist.TablistManager
import me.hektortm.wossystems.systems.time.BossBarManager
import me.hektortm.wossystems.systems.time.TimeEvents
import me.hektortm.wossystems.systems.timers.TimerManager
import me.hektortm.wossystems.systems.timers.cmd.TimerCommand
import me.hektortm.wossystems.systems.unlockables.UnlockableManager
import me.hektortm.wossystems.systems.unlockables.cmd.UnlockableCommand
import me.hektortm.wossystems.web.WebhookServer
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer
import org.aselstudios.luxdialoguesapi.DialogueProvider
import org.aselstudios.luxdialoguesapi.LuxDialoguesAPI
import org.bukkit.Bukkit
import org.bukkit.command.CommandExecutor
import org.bukkit.command.CommandSender
import org.bukkit.command.PluginCommand
import org.bukkit.event.Listener
import org.bukkit.permissions.PermissionDefault
import org.bukkit.plugin.Plugin
import org.bukkit.plugin.java.JavaPlugin
import java.io.IOException
import java.sql.SQLException
import java.time.Duration
import java.time.Instant
import java.time.ZonedDateTime
import java.util.UUID
import java.util.concurrent.CompletableFuture
import java.util.concurrent.Executor
import java.util.logging.Level
import java.util.logging.Logger

/**
 * The plugin: builds every system in a fixed order at enable (the content preload needs
 * wos-api first), registers the WorldGuard flags at load, and tears down at disable.
 * [getInstance] is set once [onEnable] starts.
 */
class WoSSystems : JavaPlugin() {

    private lateinit var hub: DAOHub
    private lateinit var mailClient: MailClient
    private lateinit var moderationClient: ModerationClient
    private lateinit var warningDialogs: WarningDialogs
    private var handoff: Handoff? = null
    private var webhookServer: WebhookServer? = null
    lateinit var cooldownManager: CooldownManager
        private set
    private lateinit var chatManager: ChatManager
    private lateinit var msgService: MsgService
    private lateinit var chatLines: ChatLines
    private lateinit var filterAlerts: FilterAlerts
    private lateinit var coinflipCommand: Coinflip
    private val journalMenu: JournalMenu by lazy { JournalMenu(hub) }
    private lateinit var profileDialogs: ProfileDialogs
    private lateinit var timeEvents: TimeEvents
    private lateinit var tab: TablistManager
    private var networkTablist: NetworkTablist? = null
    private var crecipeManager: CrecipeManager? = null
    private lateinit var periodResets: PeriodResets

    lateinit var core: WoSCore
        private set
    lateinit var logManager: LogManager
        private set
    lateinit var placeholderResolver: PlaceholderResolver
        private set
    lateinit var statsManager: StatsManager
        private set
    lateinit var ecoManager: EcoManager
        private set
    lateinit var unlockableManager: UnlockableManager
        private set
    lateinit var citemManager: CitemManager
        private set
    lateinit var citemDisplays: CitemDisplays
        private set

    /** How the plugin hands items to players: what doesn't fit goes to the mail. */
    lateinit var itemDelivery: ItemDelivery
        private set

    /** The mailbox in game (null before the plugin finished starting). */
    var mailService: MailService? = null
        private set
    var moderation: ModerationService? = null
        private set

    /** The filter for public chat and nicknames. */
    var chatFilter: ChatFilter? = null
        private set
    lateinit var bossBarManager: BossBarManager
        private set
    lateinit var regionBossBarManager: RegionBossBar
        private set
    lateinit var cosmeticManager: CosmeticManager
        private set
    lateinit var conditionHandler: ConditionHandler
        private set
    lateinit var actionHandler: ActionHandler
        private set
    lateinit var interactionManager: InteractionManager
        private set
    lateinit var leaderboardActions: LeaderboardActions
        private set
    lateinit var guiManager: GUIManager
        private set
    lateinit var cscreenManager: CscreenManager
        private set
    lateinit var nickManager: NicknameManager
        private set
    lateinit var lootTableManager: LoottableManager
        private set

    /** Quests (null before onEnable built it: the condition handler is made earlier). */
    var questEngine: QuestEngine? = null
        private set

    /** WoS magic (spells, wands, mana); null before onEnable built it. */
    var magic: MagicSystem? = null
        private set

    /** The nametags above players' heads (prefix and name, like the tab list). */
    val nametags = Nametags()
    val debugMode = DebugMode()
    val debugLabels = DebugLabels(debugMode)

    /** player → every WorldGuard region they stand in, most specific first (see `RegionHandler`). */
    val playerRegions: MutableMap<UUID, List<String>> = HashMap()

    /** The most specific region the player stands in (highest priority, child before parent), or null. */
    fun playerRegion(player: UUID): String? = playerRegions[player]?.firstOrNull()

    val langManager: LangManager get() = lang
    val dialogueApi: DialogueProvider get() = LuxDialoguesAPI.getProvider()

    override fun onEnable() {
        instance = this
        try {
            val found: WoSCore? = JavaPlugin.getPlugin(WoSCore::class.java)
            if (found == null) {
                logger.severe("WoSCore not found. Disabling plugin.")
                Bukkit.getPluginManager().disablePlugin(this)
                return
            }
            core = found
            val databaseManager = core.databaseManager

            // Content and player/game state come from wos-api.
            val content = ContentRegistry(this)
            hub = DAOHub(core.api, content)
            // Mail: the mailbox routes, and the one way the plugin hands out items (what doesn't fit is mailed).
            mailClient = MailClient.of(core.api, { task -> Bukkit.getScheduler().runTaskAsynchronously(this, task) }, logger)
            moderationClient = ModerationClient(core.api) { task -> Bukkit.getScheduler().runTaskAsynchronously(this, task) }
            itemDelivery = ItemDelivery(
                mailClient::overflow,
                { stack -> Stacks.attachment(stack, CitemManager.citemIdOf(stack)) },
                { stack -> CitemManager.citemIdOf(stack) },
                { task -> Bukkit.getScheduler().runTask(this, task) },
                { player, key, count -> Utils.info(player, "mail", key, "%count%", count.toString()) },
                logger,
            )
            // Tab completion suggests the ids of whatever content is loaded.
            TabCompletion.contentSource { type ->
                if (type == "globalstats") hub.statsDAO.getAllGlobalStats().keys else content.store(type)?.asMap()?.keys ?: listOf()
            }
            // Session hand-off between servers sharing player data: a login takes the player's
            // lease first; other servers ask this one to release over the Redis bus.
            val sessions = hub.sessions
            val h = Handoff.create(
                core.api, core.network(), sessions.frozen(),
                { AsyncWriteQueue.barrier() }, { uuid -> sessions.get(uuid) != null },
                sessions::leavingSaveOnMainThread, logger,
            )
            handoff = h
            h.register()
            sessions.useHandoff(h)
            // Registered before anything else so sessions load ahead of other login handlers.
            eventReg(sessions)

            databaseManager.initializeAllDAOs()

            // Content must be loaded before the managers below are built — several
            // (time events, custom commands) read definitions on construction.
            if (!content.preloadAll()) {
                logger.severe(
                    "Could not load game content from wos-api (" + core.config.getString("api.url") +
                        "). Check that the API is running and WoSCore's api.token is set. Disabling WoSSystems.",
                )
                Bukkit.getPluginManager().disablePlugin(this)
                return
            }
            // Before players can join: what a reset due since the last start clears, then the global_ values.
            periodResets = PeriodResets(
                JobRules.runsScheduled(), hub.writer, { body -> core.api.send("POST", PeriodResets.PATH, body) },
                { periods ->
                    hub.sessions.clear(periods)
                    hub.shared.clear(periods)
                },
                { task -> server.scheduler.runTask(this, task) }, ZonedDateTime::now, logger,
            )
            periodResets.catchUp()
            hub.shared.load()
        } catch (e: SQLException) {
            println("Failed to connect to Database" + e.message)
            Bukkit.getPluginManager().disablePlugin(this)
            return
        }

        bossBarManager = BossBarManager()
        regionBossBarManager = RegionBossBar()
        tab = TablistManager(this, nametags)
        timeEvents = TimeEvents(hub, bossBarManager)
        lang = LangManager(core)
        logManager = LogManager(lang, core)

        statsManager = StatsManager(hub)
        ecoManager = EcoManager(hub)
        unlockableManager = UnlockableManager(hub)

        citemManager = CitemManager(hub)
        citemDisplays = CitemDisplays(hub)

        placeholderResolver = PlaceholderResolver(hub)
        conditionHandler = ConditionHandler(hub)
        guiManager = GUIManager(hub)

        actionHandler = ActionHandler(hub)
        cscreenManager = CscreenManager(hub)
        val mail = MailService(this, hub, mailClient)
        mailService = mail
        mail.reloadSettings()
        interactionManager = InteractionManager(hub)
        cooldownManager = CooldownManager(hub)
        // Leaderboards: changes go to the API, then to the other servers of the realm (Redis; nothing without it).
        val onMain = Executor { task -> server.scheduler.runTask(this, task) }
        leaderboardActions = LeaderboardActions(
            hub.leaderboardDAO, hub.timerDAO, hub.statsDAO, hub.sessions, hub.writer, core.network(), WoSCore.identity().realm(), onMain,
        )
        NetworkLeaderboards(
            WoSCore.identity().id(), WoSCore.identity().realm(), onMain,
            leaderboardActions::clearSource, hub.leaderboardDAO::refresh,
        ).register(core.network())
        nickManager = NicknameManager(hub)
        profileDialogs = ProfileDialogs(hub, nickManager)
        chatManager = ChatManager(hub, nickManager, placeholderResolver, profileDialogs)
        // Punishments: enforced at the login, applied while online; the API tells every server about each.
        val texts = ModerationTexts(lang)
        val warnings = WarningDialogs(
            moderationClient, hub.sessions::get, mail.sendBox()::putAway, WarningDialogs.screen(texts, onMain),
            { ticks, task -> server.scheduler.runTaskLater(this, Runnable { task() }, ticks) }, onMain, logger,
        )
        warningDialogs = warnings
        val punishments = ModerationService(
            moderationClient, texts, hub.sessions::get, server::getOnlinePlayers,
            { player, text -> NetworkKick.kick(core, player, text) }, warnings::showNext, onMain, Instant::now, logger,
        )
        moderation = punishments
        hub.sessions.refuseWhen(punishments::banScreen)

        val privateMessages = startChatFilter(texts, onMain)
        msgService = MsgService(this, core.network(), core.networkOnline(), WoSCore.identity().id(), lang, punishments::mutedNotice) {
            privateMessages.put(UUID.randomUUID(), it)
        }

        lootTableManager = LoottableManager(hub)
        coinflipCommand = Coinflip(ecoManager, this, lang)
        cosmeticManager = CosmeticManager(hub, placeholderResolver)

        crecipeManager = CrecipeManager(hub)
        val quests = QuestEngine(this, hub)
        questEngine = quests
        magic = MagicSystem(this, hub)
        // The writes a quit makes (QuitListener, QuestListener); they also run when another
        // server takes a player over before this server sees the quit (session hand-off).
        // Temporary things stay: switching servers is not leaving the network.
        hub.sessions.onLeaving { uuid ->
            hub.cooldownDAO.savePresent(uuid)
            quests.saveForLeaving(uuid)
        }
        // "Reset my test progress" while online: the quest runs held here are the deleted ones.
        hub.sessions.onReset { session -> Bukkit.getPlayer(session.uuid())?.let { quests.resetRuns(it) } }

        for (file in LANG_FILES) lang.loadLangFileExternal(this, file, core)

        for (p in Bukkit.getOnlinePlayers()) {
            bossBarManager.removeBossBar(p)
            bossBarManager.createBossBar(p)
            regionBossBarManager.removeBossBar(p)
            regionBossBarManager.createBossBar(p)
        }
        // Time events run on real time: the activity boss bar and the start / end interactions.
        timeEvents.start()
        registerBasicCommands()
        registerCommands()
        registerEvents()
        // The portal's resource pack: sent on join, refreshed (batched) when the portal changes it.
        val resourcePacks = ResourcePackService.create(this)
        hub.resourcePacks = resourcePacks
        eventReg(resourcePacks)
        resourcePacks.start()
        // Switching servers: the hand-off tells the next server which pack the player has, so it is not sent twice.
        handoff?.usePackCarry(resourcePacks::loadedPack, resourcePacks::packArrived)
        // Placed items a pull-back took away: their displays and blocks leave this world now.
        val placedRemovals = PlacedRemovals(this, hub.citemDAO)
        eventReg(placedRemovals)
        placedRemovals.start()
        interactionManager.interactionTask()
        guiManager.startRefresh()
        quests.startTasks()
        for (p in Bukkit.getOnlinePlayers()) quests.load(p) // after a reload
        tab.runTablist()
        // Only with the bus on: a lone server has nobody else to show and must not ask wos-api every 5 s.
        val online = core.networkOnline()
        if (core.network().isEnabled && online != null) {
            networkTablist = NetworkTablist(this, online, WoSCore.identity().id(), nametags).also { it.start() }
        }
        cooldownManager.start()
        TimerManager(hub.timerDAO).start()
        // Leaderboards: read off the main thread every 30 s, and at once after a new best time here.
        hub.leaderboardDAO.useExecutor { task -> server.scheduler.runTaskAsynchronously(this, task) }
        hub.timerDAO.onNewBest { id -> hub.leaderboardDAO.refreshSource("timer", id) }
        server.scheduler.runTaskTimerAsynchronously(this, Runnable { hub.leaderboardDAO.refreshAll() }, 20L, 600L)
        crecipeManager?.start()
        server.scheduler.runTaskTimer(this, Runnable { periodResets.tick() }, 20L, 20L)
        shareGlobals()

        // Optional: without it, portal edits just don't hot-reload — never disable the plugin over it.
        try {
            webhookServer = WebhookServer(this, hub).also { it.start() }
        } catch (e: IOException) {
            logger.severe(
                "[Webhook] Failed to start on port " + config.getInt("webhook.port") + ": " + e.message +
                    " — portal edits will not hot-reload (is another process on that port? wos-api uses 8080)",
            )
        }
        saveDefaultConfig()
        PermissionRegistry.registerAll(this, PermissionDefault.OP)
    }

    override fun onDisable() {
        // onEnable may have stopped early (missing WoSCore, API unreachable), so any
        // of these can still be unset here.
        // Player mail packages waiting for their dialog live only in memory: give them back first.
        mailService?.sendBox()?.returnAll { Bukkit.getPlayer(it) }
        for (p in Bukkit.getOnlinePlayers()) {
            if (::bossBarManager.isInitialized) bossBarManager.removeBossBar(p)
            if (::regionBossBarManager.isInitialized) regionBossBarManager.removeBossBar(p)
            if (::interactionManager.isInitialized) {
                interactionManager.hologramManager.removeAllHolograms(p)
                interactionManager.displayManager.removeAllDisplays(p)
            }
        }
        questEngine?.let { q ->
            for (p in Bukkit.getOnlinePlayers()) q.unload(p)
            q.shutdown()
        }
        networkTablist?.stop()
        nametags.clear()
        webhookServer?.stop()
        crecipeManager?.stop()
        PermissionRegistry.unregisterAll()
        if (::hub.isInitialized) for (uuid in hub.sessions.onlineIds()) hub.cooldownDAO.savePresent(uuid)
        AsyncWriteQueue.shutdown() // flush all pending writes before the JVM exits
        handoff?.let { h ->
            // Players are still online here (plugins stop before players are kicked): their
            // data is written now, so hand their leases back for the server they go to next.
            if (::hub.isInitialized) h.releaseAllNow(hub.sessions.onlineIds(), Duration.ofSeconds(5))
            h.shutdown()
        }
    }

    override fun onLoad() {
        val registry = WorldGuard.getInstance().flagRegistry
        DISPLAY_NAME = registerStringFlag("display-name", registry)
        ENTER_INTERACTION = registerStringFlag("enter-interaction", registry)
        LEAVE_INTERACTION = registerStringFlag("leave-interaction", registry)
        MagicFlags.register(registry) // wos-spells
        CollisionFlag.register(registry) // player-collision
    }

    /**
     * Registers a [StringFlag] with WorldGuard. If a flag with the same name already exists
     * and is a [StringFlag], that one is returned; on a type conflict, null.
     */
    private fun registerStringFlag(flagName: String, registry: FlagRegistry): StringFlag? = try {
        StringFlag(flagName).also { registry.register(it) }
    } catch (e: FlagConflictException) {
        val existing = registry.get(flagName)
        if (existing is StringFlag) {
            Bukkit.getLogger().warning("Flag already exists")
            existing
        } else {
            Bukkit.getLogger().warning("Flag conflict with incompatible type!")
            null
        }
    }

    /** Keeps the global_ stats, unlockables and cooldowns the same on every server, and tells quests about them. */
    private fun shareGlobals() {
        val shared = hub.shared
        val everyone = { source: String, entry: String, facts: Map<String, String?> ->
            for (p in Bukkit.getOnlinePlayers()) QuestHooks.report(p.uniqueId, source, entry, facts)
        }
        shared.onStat = { id, value -> everyone("stat", "reached", mapOf("stat" to id, "value" to value.toString())) }
        shared.onUnlock = { id -> everyone("unlockable", "unlocked", mapOf("unlockable" to id)) }
        val network = NetworkShared(WoSCore.identity().id(), WoSCore.identity().realm(), shared::refresh)
        network.register(core.network())
        shared.onSaved = { network.publish(core.network()) }
        server.scheduler.runTaskTimerAsynchronously(this, Runnable { shared.refresh() }, 200L, 200L)
    }

    /** Registers a command for each custom (portal-made) command, bound to its interaction. */
    private fun registerBasicCommands() {
        for (command in hub.commandsDAO.getCommands()) registerCommand(command.command, BasicCommandExecutor(command))
    }

    /**
     * Registers a command that is not in `plugin.yml` at runtime (the custom commands).
     * `PluginCommand`'s constructor is not public, hence the reflection.
     */
    private fun registerCommand(commandName: String?, executor: CommandExecutor) {
        try {
            val constructor = PluginCommand::class.java.getDeclaredConstructor(String::class.java, Plugin::class.java)
            constructor.isAccessible = true
            val command = constructor.newInstance(checkNotNull(commandName), this)
            command.setExecutor(executor)
            server.commandMap.register(commandName, command)
        } catch (e: Exception) {
            logger.severe("Failed to register command: $commandName")
            e.printStackTrace()
        }
    }

    private fun registerCommands() {
        val magic = magic!!
        val quests = questEngine!!
        val mail = mailService!!
        cmdReg("interaction", InteractionCommand(hub))
        cmdReg("pack", PackCommand { hub.resourcePacks })
        cmdReg("citem", CitemCommand(hub))
        cmdReg("cgive", CgiveCommand(citemManager))
        cmdReg("cremove", CremoveCommand(hub))
        cmdReg("stats", StatsCommand(statsManager))
        cmdReg("globalstats", GlobalStatCommand(statsManager))
        cmdReg("unlockable", UnlockableCommand(hub))
        cmdReg("economy", EcoCommand(ecoManager, lang, logManager))
        cmdReg("balance", BalanceCommand(ecoManager))
        cmdReg("pay", PayCommand(ecoManager, lang))
        cmdReg("baltop", BaltopCommand(ecoManager, lang, core.api))
        cmdReg("coinflip", coinflipCommand)
        cmdReg("nickname", NicknameCommand())
        cmdReg("msg", MsgCommand(msgService))
        cmdReg("r", ReplyCommand(msgService))
        registerModerationCommands()
        cmdReg("loottable", LoottableCommand(hub, lootTableManager))
        cmdReg("sign", SignCommand(citemManager, ecoManager))
        cmdReg("cosmetic", CosmeticCommand(cosmeticManager, hub))
        cmdReg("badges", QuickCommands.BadgeCommand())
        cmdReg("titles", QuickCommands.TitleCommand())
        cmdReg("profile", ProfileCommand(profileDialogs))
        cmdReg("gui", GUICommand(hub))
        cmdReg("cscreen", CscreenCommand(cscreenManager))
        cmdReg("timer", TimerCommand(hub.timerDAO))
        cmdReg("fishing", FishingCommand(hub, journalMenu))
        cmdReg("leaderboard", LeaderboardCommand(hub.leaderboardDAO, leaderboardActions))
        cmdReg("mail", MailCommand(mail, mailClient))
        cmdReg("wosdebug", DebugCommand(debugMode))
        cmdReg("woshelp", StaffHelpCommand())
        cmdReg("wos", WosConsoleCommand())
        cmdReg("cooldown", CooldownCommand(hub))
        cmdReg("link", LinkCommand())
        cmdReg("dialog", DialogCommand(hub))
        cmdReg("quest", QuestCommand(quests))
        cmdReg("spell", MagicCommands.spell(this, magic))
        cmdReg("mana", MagicCommands.mana(magic))
        cmdReg("wand", MagicCommands.wand(magic))
        cmdReg("spells", MagicCommands.spells(magic))
        cmdReg("bug", BugCommand(this))
    }

    /** The word list, the chat lines around a flag or report, and what waits for the API. Answers where private messages go. */
    private fun startChatFilter(texts: ModerationTexts, onMain: Executor): Outbox<PrivateMessage> {
        val self = WoSCore.identity().id()
        val client = FilterClient(core.api, { task -> server.scheduler.runTaskAsynchronously(this, task) }, self)
        val cases = Outbox<ChatCase>("flags and reports", 200, logger) { _, case -> client.putCase(case) }
        val messages = Outbox("private messages", 200, logger, client::putMessage)
        val send = { case: ChatCase -> cases.put(case.key, case) }
        val lines = ChatLines(Instant::now, send)
        val alerts = FilterAlerts(self, core.network(), onMain, server::getOnlinePlayers, texts)
        eventReg(JoinAddress(client::joined, alerts::tellSharedIp, logger))
        val filter = ChatFilter(client, lines, alerts, send, Instant::now, logger)
        chatLines = lines
        filterAlerts = alerts
        chatFilter = filter
        val every = { seconds: Long, task: () -> Unit -> server.scheduler.runTaskTimerAsynchronously(this, Runnable { task() }, 0L, seconds * 20) }
        every(1) { lines.tick() }
        every(10) {
            cases.retry()
            messages.retry()
        }
        every(60) { filter.reload() } // also when a change was announced while this server could not be reached
        return messages
    }

    private fun registerModerationCommands() {
        val calls = ModerationCalls(
            moderationClient, moderation!!::apply,
            { name -> server.getPlayerExact(name)?.let { CompletableFuture.completedFuture(it.uniqueId) } ?: mailClient.uuidOf(name) },
            { task -> server.scheduler.runTask(this, task) }, logger,
        )
        // Everyone on the network; without that list (no wos-api answer yet) the players here.
        val names = NetworkNames(core.networkOnline())
        val players = TabArg { sender -> names.names().ifEmpty { TabArg.PLAYER.options(sender) } }
        for ((name, kind) in mapOf(
            "note" to EntryKind.NOTE, "warn" to EntryKind.WARNING, "kick" to EntryKind.KICK, "mute" to EntryKind.MUTE, "ban" to EntryKind.BAN,
        )) cmdReg(name, PunishCommand(kind, calls, players))
        cmdReg("unmute", LiftCommand(EntryKind.MUTE, calls, players))
        cmdReg("unban", LiftCommand(EntryKind.BAN, calls, players))
        cmdReg("history", HistoryCommand(calls, ModerationTexts(lang), players))
        cmdReg("report", ReportCommand(calls, chatLines, filterAlerts, players, Instant::now))
    }

    private fun registerEvents() {
        val quests = questEngine!!
        eventReg(InterListener(hub))
        eventReg(me.hektortm.wossystems.systems.dialogs.NpcFocus)
        eventReg(mailService)
        eventReg(mailService?.gui())
        eventReg(mailService?.sendBox())
        eventReg(DropListener())
        eventReg(HoverListener(citemManager))
        eventReg(CitemListener(hub))
        eventReg(WearListener())
        eventReg(StashListener())
        eventReg(QuitListener(hub, coinflipCommand, this))
        eventReg(FishingListener(hub))
        eventReg(journalMenu)
        eventReg(JoinListener(this))
        eventReg(ChatListener(chatManager, unlockableManager, core.network(), moderation!!::mutedNotice, chatFilter!!))
        // Chat lines typed on other servers (nothing arrives without Redis). Chat has no channels yet: everyone reads "global".
        val selfId = WoSCore.identity().id()
        val mainThread = Executor { task -> server.scheduler.runTask(this, task) }
        NetworkChat(selfId, mainThread, { server.onlinePlayers }, { _, channel -> NetworkChat.GLOBAL == channel }, logger, chatLines::add)
            .register(core.network())
        // /msg from other servers, staff warnings from other servers, and network-wide join / leave lines (all need Redis).
        eventReg(msgService)
        eventReg(moderation)
        eventReg(warningDialogs)
        eventReg(MuteListener(moderation!!::mutedNotice))
        eventReg(TalkCommandFilter(chatFilter!!))
        filterAlerts.register()
        NetworkMsg(selfId, mainThread, { uuid -> server.getPlayer(uuid) }, msgService.book(), msgService::fromLine).register(core.network())
        NetworkStaffAlerts(selfId, mainThread, logManager::sendWarning).register(core.network())
        val joinLeave = NetworkJoinLeave(
            selfId, mainThread, core.network()::publish,
            { line -> server.broadcast(LegacyComponentSerializer.legacySection().deserialize(line)) },
            Instant::now,
        )
        joinLeave.register(core.network())
        eventReg(NetworkJoinLeaveListener(this, core.network(), core.networkOnline(), joinLeave))
        eventReg(RegionHandler(regionBossBarManager))
        eventReg(BackpackListener())
        eventReg(guiManager) // the same instance that opens GUIs, so clicks see what it opened
        eventReg(QuestListener(quests))
        eventReg(quests.clicks.menu)
        eventReg(CrecipeListener(crecipeManager!!))
        eventReg(debugMode)
        eventReg(debugLabels)
        eventReg(InventoryClickListener(ecoManager, coinflipCommand, lang, nickManager.getNickRequests(), nickManager))
    }

    /** Writes a log entry with the JUL [Logger] of the given name. */
    fun writeLog(name: String, level: Level, message: String) {
        Logger.getLogger(name).log(level, message)
    }

    private fun eventReg(l: Listener?) {
        if (l == null) return
        server.pluginManager.registerEvents(l, this)
    }

    private fun cmdReg(cmd: String, e: CommandExecutor) {
        getCommand(cmd)!!.setExecutor(e)
    }

    companion object {
        private lateinit var instance: WoSSystems
        private lateinit var lang: LangManager

        /** The language files this plugin adds to WoSCore's, in load order. */
        private val LANG_FILES = listOf(
            "citems", "stats", "unlockables", "economy", "nicknames", "chat", "loottables", "cosmetics",
            "cooldowns", "interactions", "guis", "cscreens", "timers", "leaderboards", "mail", "activities",
            "quests", "dialogs", "global_stats", "moderation", "bugs", "debug", "help", "resourcepack", "magic",
            "magic_spell", "magic_mana", "magic_wand", "fishing",
        )

        var DISPLAY_NAME: StringFlag? = null
            private set
        var ENTER_INTERACTION: StringFlag? = null
            private set
        var LEAVE_INTERACTION: StringFlag? = null
            private set

        /** The plugin (set when [onEnable] starts). */
        fun getInstance(): WoSSystems = instance

        /** The plugin, or null outside a running server (tests) and before [onEnable]. */
        fun instanceOrNull(): WoSSystems? = if (this::instance.isInitialized) instance else null

        /** Sends a localised economy-prefixed message. */
        fun ecoMsg(sender: CommandSender, file: String, msg: String) {
            sender.sendMessage(lang.getMessage("general", "prefix.economy") + lang.getMessage(file, msg))
        }

        /** An economy message with one placeholder replaced. */
        fun ecoMsg1Value(sender: CommandSender, file: String, msg: String, oldChar: String, value: String) {
            ecoSend(sender, lang.getMessage(file, msg).replace(oldChar, value))
        }

        /** An economy message with two placeholders replaced. */
        fun ecoMsg2Values(sender: CommandSender, file: String, msg: String, oldChar1: String, value1: String, oldChar2: String, value2: String) {
            ecoSend(sender, lang.getMessage(file, msg).replace(oldChar1, value1).replace(oldChar2, value2))
        }

        /** An economy message with three placeholders replaced. */
        fun ecoMsg3Values(
            sender: CommandSender, file: String, msg: String,
            oldChar1: String, value1: String, oldChar2: String, value2: String, oldChar3: String, value3: String,
        ) {
            ecoSend(sender, lang.getMessage(file, msg).replace(oldChar1, value1).replace(oldChar2, value2).replace(oldChar3, value3))
        }

        private fun ecoSend(sender: CommandSender, message: String) {
            sender.sendMessage(Utils.replaceColorPlaceholders(lang.getMessage("general", "prefix.economy") + message))
        }

        /** Posts a structured log entry to Discord ([uuid] is a short code-location tag). */
        fun discordLog(level: Level, uuid: String, message: String, e: Exception?) {
            DiscordLogger.log(DiscordLog(level, JavaPlugin.getPlugin(WoSSystems::class.java), uuid, message, e))
        }
    }
}
