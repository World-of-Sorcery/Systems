package me.hektortm.wossystems.placeholder

import me.hektortm.wossystems.WoSSystems
import me.hektortm.wossystems.database.DAOHub
import me.hektortm.wossystems.systems.citems.CitemManager
import me.hektortm.wossystems.systems.citems.CitemTags
import me.hektortm.wossystems.systems.citems.CitemValues
import me.hektortm.wossystems.systems.citems.Keys
import me.hektortm.wossystems.systems.cosmetic.model.CosmeticType
import me.hektortm.wossystems.systems.fishing.FishingPlaceholders
import me.hektortm.wossystems.systems.interactions.model.InteractionKey
import me.hektortm.wossystems.systems.leaderboards.LeaderboardPlaceholders
import me.hektortm.wossystems.systems.magic.MagicRules
import me.hektortm.wossystems.systems.resourcepack.Shift
import me.hektortm.wossystems.systems.timers.TimerPlaceholders
import me.hektortm.wossystems.util.Parsers
import org.bukkit.entity.Player
import java.math.BigDecimal
import java.util.Locale
import org.bukkit.plugin.java.JavaPlugin

/**
 * Fills in `{placeholder}` tokens with live values, for one player. Used
 * by every text the systems show: action commands (`send_message`,
 * titles, console commands …), GUI titles / names / lore / models / tooltips / player heads, dialogs, holograms
 * and quest messages.
 *
 * - `{player_name}`, `{player_nick}` (the nickname, else the name), `{player_uuid}`
 * - `{player_cosmetic.<type>}`: the equipped cosmetic (title, badge)
 * - `{stats.amount:<id>}`, `{stats.max:<id>}`: the player's stat, its max
 * - `{global_stats.amount:<id>}`, `{global_stats.max:<id>}`
 * - `{economy.balance:<currency>}`: the player's balance
 * - `{cooldowns.duration:<id>}` (`HH:MM:SS` left), `{cooldowns.seconds:<id>}`
 * - `{cooldowns.local_duration:<id>}`, `{cooldowns.local_seconds:<id>}`: the cooldown at
 *   one bound block / NPC; only where that binding is known (an interaction's holograms and commands)
 * - `{timers.duration|seconds|best|last:<id>}`: the running timer (`m:ss.cc` / whole
 *   seconds), the player's best time, the run that stopped last; empty when there is none
 * - `{leaderboard.name|uuid|value:<id>:<rank>}`, `{leaderboard.lines|locked|rank:<id>}`:
 *   a leaderboard as this server last read it ([LeaderboardPlaceholders])
 * - `{fishing.level|xp|journal|journal_total}`: the player's fishing level and XP, the catches in their
 *   journal, the catches that exist ([FishingPlaceholders])
 * - `{citems.name|lore|material|model|tooltip:<id>}`: a custom item's data
 * - `{citem.value|max:<name>}`: a value of the custom item in the player's main hand, its max
 *   (in a custom item's own name and lore: that copy's, see [CitemValues])
 * - `{<constant id>}`: a constant's value (which may hold placeholders itself)
 *
 * Then calculations in braces are worked out ([Maths]):
 * `{{stats.amount:a} + {stats.amount:b}}` becomes the sum.
 *
 * Unknown tokens, and player tokens without a player, are left as written.
 * All lookups read loaded data (no API calls), so this is cheap on the main thread.
 *
 * @param hub the DAO hub used to access all data sources
 */
class PlaceholderResolver(private val hub: DAOHub) {
    private val plugin: WoSSystems = JavaPlugin.getPlugin(WoSSystems::class.java)

    /**
     * `input` with its placeholders filled in for `player`.
     *
     * @param input  text with `{placeholder}` tokens (null stays null)
     * @param player whose values player tokens show; null leaves them as written
     */
    fun resolvePlaceholders(input: String?, player: Player?): String? = Maths.fill(resolve(input, player, null, 0))

    /**
     * As [resolvePlaceholders], at one bound block / NPC:
     * `{cooldowns.local_duration|local_seconds:<id>}` then show the
     * player's cooldown there. Without a binding they stay as written.
     */
    fun resolvePlaceholders(input: String?, player: Player?, binding: InteractionKey?): String? =
        Maths.fill(resolve(input, player, binding, 0))

    /** Lines with their placeholders filled in; a multi-line value (like lore) adds lines. */
    fun resolveLines(lines: List<String?>, player: Player?): MutableList<String?> = fillLines(lines, lookup(player))

    /** How each token's live value is read for `player` (null: player tokens stay as written); for [fill] and [fillLines]. */
    fun lookup(player: Player?): (Placeholders.Token) -> String? = { token -> value(token, player, null, 0) }

    /** `input` with its tokens filled in through `lookup` (a frozen item's saved values, say), then its calculations. */
    fun fill(input: String?, lookup: (Placeholders.Token) -> String?): String? =
        Maths.fill(Placeholders.replace(input) { lookup(it) })

    /** As [fill], for lines; a multi-line value (like lore) adds lines. */
    fun fillLines(lines: List<String?>, lookup: (Placeholders.Token) -> String?): MutableList<String?> {
        val out = Placeholders.replaceLines(lines) { lookup(it) }
        out.replaceAll { Maths.fill(it) }
        return out
    }

    private fun resolve(input: String?, player: Player?, binding: InteractionKey?, depth: Int): String? =
        Placeholders.replace(input) { token -> value(token, player, binding, depth) }

    private fun glyph(id: String?): String? = if (id == null) null else hub.glyphDAO.get(id)?.character()

    /** The token's value, or null if unknown. */
    private fun value(token: Placeholders.Token, player: Player?, binding: InteractionKey?, depth: Int): String? {
        if (token.isBare()) return bare(token.raw, player, binding, depth)
        val key = token.key!!
        val id = token.id
        return when (token.namespace) {
            "player_cosmetic" -> if (player == null) null else cosmetic(key, player)
            "stats" -> if (player == null || id == null) null else stat(key, id, player)
            "global_stats" -> if (id == null) null else globalStat(key, id)
            "economy" -> if (player == null || id == null || "balance" != key) {
                null
            } else {
                plugin.ecoManager.getCurrencyBalance(player.uniqueId, id).toString()
            }
            "cooldowns" -> if (player == null || id == null) null else cooldown(key, id, player, binding)
            "leaderboard" -> if (id == null) {
                null
            } else {
                val boards = hub.leaderboardDAO
                LeaderboardPlaceholders.value(key, id, { boards.get(it) }, { boards.board(it) }, { b, u -> boards.rankOf(b, u) }, player?.uniqueId)
            }
            "timers" -> if (player == null || id == null) {
                null
            } else {
                TimerPlaceholders.value(key, hub.timerDAO.runningMillis(player, id), hub.timerDAO.best(player, id), hub.timerDAO.lastRun(player, id))
            }
            "fishing" -> if (player == null) null else fishing(key, player)
            // A custom item's name and lore are stored as typed, so their own placeholders are filled in here.
            "citems" -> if (id == null) null else nested(citem(key, id), player, binding, depth)
            CitemValues.NAMESPACE -> if (player == null) null else heldCitemValue(token, player)
            "spells" -> if (player == null || id == null || plugin.magic == null) null else spell(key, id, player)
            "glyph" -> glyph(id)
            // Without an id ({text.sheet}, {shift.x}) the token is left as written.
            "text" -> if (id == null) null else hub.glyphDAO.sheetText(key, id)
            "shift" -> if (id == null) null else shift(id)
            else -> null
        }
    }

    private fun fishing(key: String, player: Player): String? {
        val settings = hub.fishingDAO.settings()
        return FishingPlaceholders.value(
            key, settings, { hub.statsDAO.getPlayerStatValue(player.uniqueId, settings.xpStat) },
            { hub.fishingJournal.entries(player.uniqueId) }, { hub.fishingDAO.all().mapNotNull { it.id } },
        )
    }

    /** A value that may hold placeholders itself (a constant, a custom item's lore), filled in up to [MAX_DEPTH]. */
    private fun nested(value: String?, player: Player?, binding: InteractionKey?, depth: Int): String? =
        if (value == null || depth >= MAX_DEPTH) value else resolve(value, player, binding, depth + 1)

    private fun bare(name: String, player: Player?, binding: InteractionKey?, depth: Int): String? =
        when (name) {
            "player_name" -> player?.name
            "player_uuid" -> player?.uniqueId?.toString()
            "mana", "mana_max", "mana_regen", "spell_selected", "wand_color" ->
                if (player == null || plugin.magic == null) null else magic(name, player)
            "player_nick" -> {
                if (player == null) {
                    null
                } else {
                    val nick = hub.nicknameDAO.getNickname(player.uniqueId)
                    if (nick.isNullOrBlank()) player.name else nick.replace("_", " ")
                }
            }
            else -> {
                val constant = hub.constantDAO.getConstant(name)
                if (constant == null) null else nested(constant.value, player, binding, depth)
            }
        }

    /** The magic placeholders (spec §4, §9): mana, max, regen per second, the selected spell's name, the wand colour. */
    private fun magic(name: String, player: Player): String? {
        val m = plugin.magic!!
        val d = m.players.data(player) ?: return ""
        return when (name) {
            "mana" -> MagicRules.manaText(d.mana)
            "mana_max" -> MagicRules.manaText(d.max)
            "mana_regen" -> BigDecimal.valueOf(d.regen).stripTrailingZeros().toPlainString()
            "spell_selected" -> {
                val selected = d.selected
                val spell = if (selected == null) null else m.stores.spell(selected)
                spell?.name() ?: ""
            }
            else -> d.wand?.color ?: ""
        }
    }

    /**
     * `{spells.<key>:<spell>}`: the player's `level` (0 when they don't know it),
     * `xp` towards the next level, the spell's `name`, and `cooldown`
     * (whole seconds left, 0 when ready).
     */
    private fun spell(key: String, id: String, player: Player): String? {
        val m = plugin.magic!!
        val d = m.players.data(player)
        return when (key) {
            "level" -> (if (d == null || !d.knows(id)) 0 else d.level(id)).toString()
            "xp" -> if (d == null || !d.knows(id)) "0" else BigDecimal.valueOf(d.progress(id).xp).stripTrailingZeros().toPlainString()
            "name" -> m.stores.spell(id)?.name() ?: ""
            "cooldown" -> (if (d == null) 0 else (d.cooldownLeft(id, System.currentTimeMillis()) + 999) / 1000).toString()
            else -> null
        }
    }

    private fun cosmetic(key: String, player: Player): String? =
        try {
            val type = CosmeticType.valueOf(key.uppercase(Locale.ROOT))
            hub.cosmeticsDAO.getCurrentCosmetic(player, type) ?: ""
        } catch (e: IllegalArgumentException) {
            null
        }

    private fun stat(key: String, id: String, player: Player): String? =
        when (key) {
            "amount" -> plugin.statsManager.getPlayerStat(player.uniqueId, id).toString()
            "max" -> plugin.statsManager.getStatMax(id).toString()
            else -> null
        }

    private fun globalStat(key: String, id: String): String? =
        when (key) {
            "amount" -> plugin.statsManager.getGlobalStatValue(id).toString()
            "max" -> plugin.statsManager.getGlobalStatMax(id).toString()
            else -> null
        }

    private fun cooldown(key: String, id: String, player: Player, binding: InteractionKey?): String? {
        val local = key.startsWith("local_")
        if (local && binding == null) return null // no binding here: left as written
        val seconds = if (local) hub.cooldownDAO.getRemainingLocalSeconds(player, id, binding) else hub.cooldownDAO.getRemainingSeconds(player, id)
        val left = seconds ?: 0
        return when (if (local) key.substring("local_".length) else key) {
            "duration" -> Parsers.formatCooldownTime(left)
            "seconds" -> left.toString()
            else -> null
        }
    }

    /** `{citem.value|max:<name>}` for the custom item in the player's main hand; null when it has no such value. */
    private fun heldCitemValue(token: Placeholders.Token, player: Player): String? {
        val held = player.inventory.itemInMainHand
        val defs = plugin.citemManager.valueDefs(CitemManager.citemIdOf(held) ?: return null)
        return CitemValues.token(token, CitemValues.readNumbers(CitemTags.text(held, Keys.VALUES)), defs)
    }

    @Suppress("DEPRECATION") // getDisplayName / getLore: the legacy texts the items are stored as
    private fun citem(key: String, id: String): String? {
        val item = hub.citemDAO.getCitem(id) ?: return null
        val meta = item.itemMeta ?: return if ("material" == key) item.type.toString() else ""
        return when (key) {
            "name" -> if (meta.hasDisplayName()) meta.displayName else ""
            "lore" -> meta.lore?.joinToString("\n") ?: ""
            "material" -> item.type.toString()
            "model" -> meta.itemModel?.key ?: ""
            "tooltip" -> meta.tooltipStyle?.key ?: ""
            else -> null
        }
    }

    private companion object {
        /** How deep constants may hold placeholders of other constants (stops loops). */
        const val MAX_DEPTH = 3

        fun shift(arg: String): String? =
            try {
                Shift.of(Integer.parseInt(arg))
            } catch (e: NumberFormatException) {
                null
            }
    }
}
