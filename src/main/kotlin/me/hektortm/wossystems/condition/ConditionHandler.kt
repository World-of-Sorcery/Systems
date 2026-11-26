package me.hektortm.wossystems.condition

import me.hektortm.wosCore.discord.DiscordLog
import me.hektortm.wosCore.discord.DiscordLogger
import me.hektortm.wossystems.WoSSystems
import me.hektortm.wossystems.database.DAOHub
import me.hektortm.wossystems.placeholder.Maths
import me.hektortm.wossystems.systems.citems.CitemManager
import me.hektortm.wossystems.systems.cooldowns.CooldownManager
import me.hektortm.wossystems.systems.cosmetic.model.CosmeticType
import me.hektortm.wossystems.systems.cscreens.CscreenRules
import me.hektortm.wossystems.systems.interactions.SpellHits
import me.hektortm.wossystems.systems.interactions.model.InteractionKey
import me.hektortm.wossystems.systems.magic.MagicData
import me.hektortm.wossystems.systems.stats.StatsManager
import me.hektortm.wossystems.systems.unlockables.UnlockableManager
import org.bukkit.OfflinePlayer
import org.bukkit.entity.Player
import java.util.logging.Level

/**
 * Evaluates named [Condition] objects against the current state of a
 * player at runtime.
 *
 * Conditions are expressed as a triple of (name, value, parameter) and
 * mapped to concrete checks such as item ownership, stat comparisons, region
 * membership, cooldown state, cosmetic ownership, currency balance, and
 * permission checks. Unknown condition names return `false`.
 *
 * A condition's value and parameter may hold placeholders and calculations
 * (`{stats.amount:a}`, `{{stats.amount:a} * 2}`); they are filled in
 * for the player before the check. On a custom screen's click the inputs too
 * (`{input.<key>}`).
 *
 * Evaluation errors are logged to Discord and to the server log at SEVERE
 * level; the method then returns `false` so callers continue safely.
 *
 * @param hub the DAO hub used to access cosmetic and economy data
 */
class ConditionHandler(private val hub: DAOHub) {
    private val plugin: WoSSystems = WoSSystems.getPlugin(WoSSystems::class.java)
    private val citems: CitemManager = plugin.citemManager
    private val unlockables: UnlockableManager = plugin.unlockableManager
    private val stats: StatsManager = plugin.statsManager

    @Suppress("unused") // kept as the Java version had it (read at construction)
    private val cooldowns: CooldownManager = plugin.cooldownManager

    /**
     * Returns `true` only if *all* conditions in the list pass for the given player.
     *
     * @param conditions the list of conditions; `null` or empty returns `true`
     * @param key        the [InteractionKey] used for local-cooldown conditions
     */
    fun checkConditions(player: Player, conditions: List<Condition>?, key: InteractionKey?): Boolean {
        if (conditions.isNullOrEmpty()) return true
        for (condition in conditions) {
            if (!evaluate(player, condition, key)) return false
        }
        return true
    }

    /**
     * Evaluates a single condition against the given player.
     *
     * Supported condition names include:
     * `has_citem`, `has_not_citem`,
     * `is_holding_citem`, `is_not_holding_citem` (the main hand),
     * `has_unlockable`, `has_not_unlockable`,
     * `has_stats_greater_than`, `has_stats_less_than`, `has_stats_equal_to`,
     * `global_stats_greater_than`, `global_stats_less_than`, `global_stats_equal_to`,
     * `is_in_region`, `is_not_in_region`,
     * `has_active_cooldown`, `has_not_active_cooldown`,
     * `has_active_local_cooldown`, `has_not_active_local_cooldown`,
     * `has_badge`, `has_not_badge`,
     * `has_title`, `has_not_title`,
     * `has_currency`, `has_not_currency`,
     * `has_permission`,
     * `in_world`,
     * `is_sneaking`, `is_not_sneaking`;
     * magic: `has_spell`, `has_not_spell`, `has_spell_level_greater_than|less_than|equal_to`,
     * `has_spell_selected`, `has_not_spell_selected`, `has_spell_cooldown`,
     * `has_not_spell_cooldown`, `has_mana`, `has_not_mana` (the value is the amount),
     * `has_wand`, `has_not_wand`, `is_holding_wand`, `is_not_holding_wand`,
     * and in an interaction's spell rows `hit_by_spell`, `not_hit_by_spell` ([SpellHits]).
     *
     * @param key the [InteractionKey] used for local-cooldown conditions; may be `null`
     * @return `true` if the condition passes; `false` on failure or error
     */
    fun evaluate(player: Player, condition: Condition, key: InteractionKey?): Boolean = evaluate(player, condition, key, null)

    /**
     * As [evaluate], with what the player entered on a custom screen: `{input.<key>}` in the
     * value or parameter becomes that value.
     */
    fun evaluate(player: Player, raw: Condition, key: InteractionKey?, inputs: Map<String, String>?): Boolean {
        val condition = filled(player, raw, key, inputs)
        try {
            if (Compare.`is`(condition.name)) return Compare.test(condition.name!!, condition.value, condition.parameter)
            val v = condition.value
            return when (condition.name!!.lowercase()) {
                "has_citem" -> citems.hasCitemAmount(player, v, Math.ceil(amount(condition)).toInt()) // Placeholder until i have a correct method for it
                "has_not_citem" -> !citems.hasCitemAmount(player, v, Math.ceil(amount(condition)).toInt())
                "is_holding_citem" -> v!! == citems.heldCitemId(player)
                "is_not_holding_citem" -> v!! != citems.heldCitemId(player)

                "has_unlockable" -> unlockables.hasPlayerUnlockable(player, v)
                "has_not_unlockable" -> !unlockables.hasPlayerUnlockable(player, v)

                "has_stats_greater_than" -> stats.getPlayerStat(player.uniqueId, v).toDouble() > amount(condition)
                "has_stats_less_than" -> stats.getPlayerStat(player.uniqueId, v).toDouble() < amount(condition)
                "has_stats_equal_to" -> stats.getPlayerStat(player.uniqueId, v).toDouble() == amount(condition)

                "global_stats_greater_than" -> stats.getGlobalStatValue(v).toDouble() > amount(condition)
                "global_stats_less_than" -> stats.getGlobalStatValue(v).toDouble() < amount(condition)
                "global_stats_equal_to" -> stats.getGlobalStatValue(v).toDouble() == amount(condition)

                "is_in_region" -> isInRegion(player, v)
                "is_not_in_region" -> !isInRegion(player, v)

                "has_active_cooldown" -> isCooldownActive(player, v)
                "has_not_active_cooldown" -> !isCooldownActive(player, v)
                "has_active_local_cooldown" -> isLocalCooldownActive(player, v, key)
                "has_not_active_local_cooldown" -> !isLocalCooldownActive(player, v, key)

                "has_badge" -> hub.cosmeticsDAO.hasCosmetic(player.uniqueId, CosmeticType.BADGE, v)
                "has_not_badge" -> !hub.cosmeticsDAO.hasCosmetic(player.uniqueId, CosmeticType.BADGE, v)
                "has_title" -> hub.cosmeticsDAO.hasCosmetic(player.uniqueId, CosmeticType.TITLE, v)
                "has_not_title" -> !hub.cosmeticsDAO.hasCosmetic(player.uniqueId, CosmeticType.TITLE, v)

                "has_currency" -> hub.economyDAO.getPlayerCurrency(player.uniqueId, v).toDouble() >= amountOrZero(condition)
                "has_not_currency" -> hub.economyDAO.getPlayerCurrency(player.uniqueId, v).toDouble() <= amountOrZero(condition)
                "has_permission" -> player.hasPermission(v!!)

                "in_world" -> player.world.name.equals(v!!, ignoreCase = true)

                "is_on_quest" -> isOnQuest(player, v)
                "is_not_on_quest" -> !isOnQuest(player, v)
                "has_completed_quest" -> hasCompletedQuest(player, v)
                "has_not_completed_quest" -> !hasCompletedQuest(player, v)
                "is_on_quest_step" -> isOnQuestStep(player, v, condition.parameter)
                "is_not_on_quest_step" -> !isOnQuestStep(player, v, condition.parameter)

                "is_sneaking" -> player.isSneaking
                "is_not_sneaking" -> !player.isSneaking

                // Magic (spec §9). Without magic data (magic off, not loaded yet) the "has" ones fail.
                "has_spell" -> knows(player, v)
                "has_not_spell" -> !knows(player, v)
                "has_spell_level_greater_than" -> spellLevel(player, v).toDouble() > amount(condition)
                "has_spell_level_less_than" -> spellLevel(player, v).toDouble() < amount(condition)
                "has_spell_level_equal_to" -> spellLevel(player, v).toDouble() == amount(condition)
                "has_spell_selected" -> v!!.equals(selectedSpell(player), ignoreCase = true)
                "has_not_spell_selected" -> !v!!.equals(selectedSpell(player), ignoreCase = true)
                "has_spell_cooldown" -> spellCooldownMs(player, v) > 0
                "has_not_spell_cooldown" -> spellCooldownMs(player, v) <= 0
                // parseDouble ignores surrounding spaces itself, as the Java version's trim() did
                "has_mana" -> mana(player) >= java.lang.Double.parseDouble(v!!)
                "has_not_mana" -> mana(player) < java.lang.Double.parseDouble(v!!)
                "has_wand" -> hasWand(player)
                "has_not_wand" -> !hasWand(player)
                "is_holding_wand" -> holdsWand(player)
                "is_not_holding_wand" -> !holdsWand(player)
                // Only in an interaction's spell rows: the spell that hit it (SpellHits).
                SpellHits.HIT_BY -> SpellHits.matches(v, SpellHits.spell(inputs))
                SpellHits.NOT_HIT_BY -> SpellHits.spell(inputs) != null && !SpellHits.matches(v, SpellHits.spell(inputs))

                else -> false
            }
        } catch (e: NumberFormatException) {
            // An amount that is no number (a typo, or a placeholder without a value here): the condition fails.
            // Not logged: interactions check their conditions every second, and debug mode lists the value.
            return false
        } catch (e: Exception) {
            DiscordLogger.log(
                DiscordLog(
                    Level.SEVERE,
                    plugin,
                    "CH:61ed507d",
                    "Error evaluating condition: " + condition.name + " for player: " + player.name + ". Error: ",
                    e,
                ),
            )
            plugin.writeLog(
                "ConditionHandler", Level.SEVERE,
                "Error evaluating condition: " + condition.name + " for player: " + player.name + ". Error: " + e.message,
            )
            return false
        }
    }

    /**
     * What a condition looks at, as it is for the player right now (their stat,
     * balance, region …), for debug mode: it says why a condition passed or
     * failed. Null for conditions that are a plain yes / no, or on an error.
     */
    fun actual(player: Player, condition: Condition, key: InteractionKey?): String? = actual(player, condition, key, null)

    /** As [actual], with a custom screen's inputs. */
    fun actual(player: Player, raw: Condition, key: InteractionKey?, inputs: Map<String, String>?): String? {
        try {
            val condition = filled(player, raw, key, inputs)
            val id = condition.value
            if (Compare.`is`(condition.name)) return "'" + id + "' vs '" + condition.parameter + "'"
            return when (condition.name!!.lowercase()) {
                "has_citem", "has_not_citem" -> "has " + citems.countCitem(player, id)
                "is_holding_citem", "is_not_holding_citem" -> {
                    val held = citems.heldCitemId(player)
                    if (held == null) "holds no custom item" else "holds $held"
                }
                "has_stats_greater_than", "has_stats_less_than", "has_stats_equal_to" ->
                    "is " + stats.getPlayerStat(player.uniqueId, id)
                "global_stats_greater_than", "global_stats_less_than", "global_stats_equal_to" ->
                    "is " + stats.getGlobalStatValue(id)
                "is_in_region", "is_not_in_region" -> {
                    val regions = plugin.playerRegions[player.uniqueId]
                    if (regions.isNullOrEmpty()) "in no region" else "in " + regions.joinToString(", ")
                }
                "has_active_cooldown", "has_not_active_cooldown" -> {
                    val left = hub.cooldownDAO.getRemainingSeconds(player, id)
                    if (left == null) "not running" else "${left}s left"
                }
                "has_currency", "has_not_currency" -> "has " + hub.economyDAO.getPlayerCurrency(player.uniqueId, id)
                "in_world" -> "in " + player.world.name
                "is_on_quest", "is_not_on_quest" -> if (isOnQuest(player, id)) "on it" else "not on it"
                "has_completed_quest", "has_not_completed_quest" -> if (hasCompletedQuest(player, id)) "completed" else "not completed"
                "is_on_quest_step", "is_not_on_quest_step" -> questSteps(player, id)
                "has_spell", "has_not_spell" -> if (knows(player, id)) "knows it" else "doesn't know it"
                "has_spell_level_greater_than", "has_spell_level_less_than", "has_spell_level_equal_to" ->
                    "level " + spellLevel(player, id)
                "has_spell_selected", "has_not_spell_selected" -> {
                    val selected = selectedSpell(player)
                    if (selected == null) "has no spell selected" else "has $selected selected"
                }
                "has_spell_cooldown", "has_not_spell_cooldown" -> {
                    val left = spellCooldownMs(player, id)
                    if (left <= 0) "ready" else ((left + 999) / 1000).toString() + "s left"
                }
                "has_mana", "has_not_mana" -> "has " + mana(player)
                "has_wand", "has_not_wand" -> if (hasWand(player)) "has a wand" else "has no wand"
                "is_holding_wand", "is_not_holding_wand" -> if (holdsWand(player)) "holds their wand" else "holds no wand"
                SpellHits.HIT_BY, SpellHits.NOT_HIT_BY -> {
                    val hit = SpellHits.spell(inputs)
                    if (hit == null) "not a spell hit" else "hit by $hit"
                }
                else -> null
            }
        } catch (e: Exception) {
            return null
        }
    }

    /** A run of that quest or sequence is going (false before the quest engine has started). */
    private fun isOnQuest(player: Player, id: String?): Boolean {
        val engine = plugin.questEngine ?: return false
        val run = engine.runsOf(player)[id]
        return run != null && run.running()
    }

    /**
     * A run of that quest or sequence is waiting at that step (a Wait, Wait for,
     * Click or Run sequence node; the other kinds are passed at once). A quest
     * whose sequence is running is at its Run sequence node.
     */
    private fun isOnQuestStep(player: Player, id: String?, step: String?): Boolean {
        val engine = plugin.questEngine
        if (engine == null || step.isNullOrBlank()) return false
        val run = engine.runsOf(player)[id]
        return run != null && run.running() && run.active().contains(step.trim { it <= ' ' })
    }

    /** For debug mode: the steps the player's run of that quest waits at. */
    private fun questSteps(player: Player, id: String?): String {
        val run = plugin.questEngine?.runsOf(player)?.get(id)
        if (run == null || !run.running()) return "not on it"
        return if (run.active().isEmpty()) "on it, at no step" else "at " + run.active().joinToString(", ")
    }

    /** The player's magic data; null when magic is off or not loaded for them. */
    private fun magic(player: Player): MagicData? = plugin.magic?.players()?.data(player)

    private fun knows(player: Player, spellId: String?): Boolean = magic(player)?.knows(spellId) == true

    /** The player's level of the spell; 0 when they don't know it. */
    private fun spellLevel(player: Player, spellId: String?): Int {
        val d = magic(player)
        return if (d == null || !d.knows(spellId)) 0 else d.level(spellId)
    }

    private fun selectedSpell(player: Player): String? = magic(player)?.selected()

    private fun spellCooldownMs(player: Player, spellId: String?): Long = magic(player)?.cooldownLeft(spellId, System.currentTimeMillis()) ?: 0

    private fun mana(player: Player): Double = magic(player)?.mana() ?: 0.0

    /** The player has a wand of their own (they may not be carrying it). */
    private fun hasWand(player: Player): Boolean = magic(player)?.wand() != null

    private fun holdsWand(player: Player): Boolean = plugin.magic?.wands()?.holdsWand(player) == true

    /** The player finished that quest with success at least once (sequences record no completion). */
    private fun hasCompletedQuest(player: Player, id: String?): Boolean =
        hub.sessions.get(player.uniqueId)?.completedQuests?.contains(id) == true

    /**
     * The condition with its value and parameter filled in for the player:
     * placeholders, then the inputs, then calculations.
     */
    fun filled(player: Player, condition: Condition, key: InteractionKey?, inputs: Map<String, String>?): Condition =
        Condition(condition.name, fill(condition.value, player, key, inputs), fill(condition.parameter, player, key, inputs))

    private fun fill(text: String?, player: Player, key: InteractionKey?, inputs: Map<String, String>?): String? {
        if (text == null || text.indexOf('{') < 0) return text
        return Maths.fill(CscreenRules.fillInputs(plugin.placeholderResolver.resolvePlaceholders(text, player, key), inputs))
    }

    /**
     * Returns `true` if the player has a currently active (non-expired)
     * global cooldown with the given ID.
     */
    fun isCooldownActive(oP: OfflinePlayer, cooldownId: String?): Boolean = hub.cooldownDAO.getRemainingSeconds(oP, cooldownId) != null

    /** True when the player stands in the region, also when it is an outer region of a nested set. */
    private fun isInRegion(oP: OfflinePlayer, regionId: String?): Boolean =
        plugin.playerRegions[oP.uniqueId]?.any { it.equals(regionId, ignoreCase = true) } == true

    /**
     * Returns `true` if the player has a currently active local cooldown
     * with the given ID scoped to the provided [InteractionKey].
     */
    fun isLocalCooldownActive(oP: OfflinePlayer, cooldownId: String?, key: InteractionKey?): Boolean =
        hub.cooldownDAO.isLocalCooldownActive(oP, cooldownId, key)

    private companion object {
        /** The condition's parameter as a number (an amount); a NumberFormatException if it is none. */
        fun amount(condition: Condition): Double {
            val p = condition.parameter ?: throw NumberFormatException("no amount")
            return java.lang.Double.parseDouble(p) // ignores surrounding spaces, as trim() + parse did
        }

        /** As [amount], with 0 when no amount is given. */
        fun amountOrZero(condition: Condition): Double = if (condition.parameter.isNullOrBlank()) 0.0 else amount(condition)
    }
}
