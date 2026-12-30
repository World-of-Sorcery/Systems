package me.hektortm.wossystems.database

import me.hektortm.wosCore.LangManager
import me.hektortm.wosCore.api.ApiException
import me.hektortm.wosCore.api.WosApi
import me.hektortm.wossystems.WoSSystems
import me.hektortm.wossystems.condition.ConditionDAO
import me.hektortm.wossystems.content.ApiSource
import me.hektortm.wossystems.content.ContentRegistry
import me.hektortm.wossystems.content.ContentStore
import me.hektortm.wossystems.content.Json
import me.hektortm.wossystems.placeholder.ConstantDAO
import me.hektortm.wossystems.player.ApiServices
import me.hektortm.wossystems.player.ApiWriter
import me.hektortm.wossystems.player.PlayerSessions
import me.hektortm.wossystems.player.SharedState
import me.hektortm.wossystems.systems.chat.NicknameDAO
import me.hektortm.wossystems.systems.citems.CitemDAO
import me.hektortm.wossystems.systems.commands.CommandsDAO
import me.hektortm.wossystems.systems.cooldowns.CooldownDAO
import me.hektortm.wossystems.systems.cosmetic.CosmeticsDAO
import me.hektortm.wossystems.systems.crecipes.CrecipeDAO
import me.hektortm.wossystems.systems.cscreens.CscreenDAO
import me.hektortm.wossystems.systems.dialogs.DialogDAO
import me.hektortm.wossystems.systems.economy.EconomyDAO
import me.hektortm.wossystems.systems.guis.GUIDAO
import me.hektortm.wossystems.systems.interactions.InteractionDAO
import me.hektortm.wossystems.systems.interactions.npclook.NpcSkins
import me.hektortm.wossystems.systems.leaderboards.LeaderboardDAO
import me.hektortm.wossystems.systems.loottables.LoottablesDAO
import me.hektortm.wossystems.systems.magic.MagicStores
import me.hektortm.wossystems.systems.fishing.FishingDAO
import me.hektortm.wossystems.systems.fishing.FishingJournal
import me.hektortm.wossystems.systems.profiles.ProfileDAO
import me.hektortm.wossystems.systems.quests.QuestStore
import me.hektortm.wossystems.systems.resourcepack.GlyphDAO
import me.hektortm.wossystems.systems.resourcepack.ResourcePackService
import me.hektortm.wossystems.systems.stats.StatsDAO
import me.hektortm.wossystems.systems.time.TimeDAO
import me.hektortm.wossystems.systems.timers.TimerDAO
import me.hektortm.wossystems.systems.unlockables.UnlockableDAO
import org.bukkit.Bukkit
import java.util.UUID

/**
 * Every data access object of the plugin, built once at start and handed to the managers.
 *
 * Content definitions and player / game state both come from wos-api: content through the
 * [ContentRegistry] (registration order = load order: conditions first, because the
 * interaction / GUI stores feed them), player state through [PlayerSessions] (loaded at
 * login). [handleWebhookInvalidation] reloads one content entity when the portal signals a
 * change.
 */
class DAOHub(api: WosApi, val content: ContentRegistry) {
    private val plugin = WoSSystems.getInstance()

    val sessions = PlayerSessions(plugin, api)

    /** The skins NPC looks show (library skins signed by the API, player names from Mojang). */
    val npcSkins = NpcSkins.live(api, plugin)

    /** The ordered writer every DAO uses (magic writes its player data through it too). */
    val writer: ApiWriter

    /** The values of the `global_` stats, unlockables and cooldowns. */
    val shared: SharedState

    /** The resource pack service (set once the plugin has built it; null before that). */
    @Volatile
    var resourcePacks: ResourcePackService? = null

    val conditionDAO: ConditionDAO
    val economyDAO: EconomyDAO
    val unlockableDAO: UnlockableDAO
    val statsDAO: StatsDAO
    val nicknameDAO: NicknameDAO
    val cosmeticsDAO: CosmeticsDAO
    val profileDAO: ProfileDAO
    val fishingDAO: FishingDAO
    val fishingJournal: FishingJournal
    val interactionDAO: InteractionDAO
    val guiDAO: GUIDAO
    val cscreenDAO: CscreenDAO
    val cooldownDAO: CooldownDAO
    val timerDAO: TimerDAO
    val leaderboardDAO: LeaderboardDAO
    val timeDAO: TimeDAO
    val citemDAO: CitemDAO
    val constantDAO: ConstantDAO
    val glyphDAO: GlyphDAO
    val dialogDAO: DialogDAO
    val loottablesDAO: LoottablesDAO
    val commandsDAO: CommandsDAO
    val crecipeDAO: CrecipeDAO
    val questStore: QuestStore
    val magicStores: MagicStores

    init {
        val log = plugin.logger
        val s = ApiServices(api, content, sessions, ApiWriter(api, log, sessions.frozen()), log)
        writer = s.writer
        shared = SharedState({ path -> api.getJson(path).asJsonObject }, writer, log)
        conditionDAO = ConditionDAO(content, api)
        economyDAO = EconomyDAO(s)
        unlockableDAO = UnlockableDAO(s, shared)
        statsDAO = StatsDAO(s, shared)
        nicknameDAO = NicknameDAO(s)
        cosmeticsDAO = CosmeticsDAO(s)
        profileDAO = ProfileDAO(s)
        fishingDAO = FishingDAO(content, api, conditionDAO, log)
        fishingJournal = FishingJournal(sessions, writer)
        interactionDAO = InteractionDAO(s, conditionDAO)
        guiDAO = GUIDAO(content, api, conditionDAO, log)
        cscreenDAO = CscreenDAO(content, api, conditionDAO, log)
        cooldownDAO = CooldownDAO(s, shared)
        timerDAO = TimerDAO(s)
        leaderboardDAO = LeaderboardDAO(s)
        timeDAO = TimeDAO(content, api, log)
        citemDAO = CitemDAO(s)
        constantDAO = ConstantDAO(content, api, log)
        glyphDAO = GlyphDAO(content, api, log)
        dialogDAO = DialogDAO(content, api, log)
        loottablesDAO = LoottablesDAO(content, api, log)
        commandsDAO = CommandsDAO(content, api, log)
        crecipeDAO = CrecipeDAO(content, api, conditionDAO, log)
        questStore = QuestStore(s)
        magicStores = MagicStores(s)
        // Mail presets: only their ids are needed in game (tab completion); the API sends them.
        content.register(
            ContentStore("mailpresets", "Mail preset", ApiSource.flat(api, "/v1/content/mailpresets", "id", { j -> Json.str(j, "id")!! }, log)),
        )
    }

    /**
     * Handles the portal's cache-invalidation webhook: reloads one content entity
     * from wos-api. Every registered content type is supported (no per-type
     * switch). Blocking — called off the main thread by `WebhookServer`.
     */
    fun handleWebhookInvalidation(type: String, id: String, editorUUID: UUID?) {
        when {
            // A message edited in the portal: every plugin's messages live in WoSCore.
            type == "lang" -> LangManager.shared().reloadEdits()
            // A balance changed in the portal: apply the difference to the player's
            // cached balance (on the main thread, like every other balance change).
            type == "player_balance" -> Bukkit.getScheduler().runTask(plugin, Runnable { economyDAO.applyExternalChange(id) })
            // New mail for a player (who may be online here): the notice and the sound.
            type == "player_mail" -> Bukkit.getScheduler().runTask(plugin, Runnable { plugin.mailService?.arrived(id) })
            // The mailbox's look changed in the portal.
            type == "mail" -> plugin.mailService?.reloadSettings()
            // A staff member reset their test progress in the portal: reload their session here.
            type == "player_reset" -> sessions.reloadAfterReset(id)
            // A player was warned, muted, kicked or banned (or that was revoked), here or on another server.
            type == "moderation" -> plugin.moderation?.onWebhook(id)
            // The chat filter's words changed in the portal.
            type == "chat_filter" -> plugin.chatFilter?.reload()
            type == "skin_signed" -> id.toLongOrNull()?.let { npcSkins.forgetLibrary(it) }
            // Resource pack content changed in the portal: one batched refresh of the pack.
            type.startsWith("rp") -> {
                resourcePacks?.changed()
                // Glyph changes also reload the glyph store (what {glyph:id} reads). The API
                // serves glyphs only as one list (no /published/<id>), so reload all of them.
                if (type == "rpglyphs") {
                    try {
                        content.store(type)?.preload()
                    } catch (e: ApiException) {
                        plugin.logger.warning("[Content] reload rpglyphs failed: " + e.message)
                    }
                }
            }
            else -> content.reload(type, id, editorUUID)
        }
    }
}
