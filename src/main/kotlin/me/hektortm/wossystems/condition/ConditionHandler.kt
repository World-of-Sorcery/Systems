package me.hektortm.wossystems.condition

import me.hektortm.wosCore.discord.DiscordLog
import me.hektortm.wosCore.discord.DiscordLogger
import me.hektortm.wossystems.WoSSystems
import me.hektortm.wossystems.database.DAOHub
import me.hektortm.wossystems.placeholder.Maths
import me.hektortm.wossystems.systems.citems.CitemManager
import me.hektortm.wossystems.systems.citems.CitemValues
import me.hektortm.wossystems.systems.cosmetic.model.CosmeticType
import me.hektortm.wossystems.systems.cscreens.CscreenRules
import me.hektortm.wossystems.systems.interactions.LookRules
import me.hektortm.wossystems.systems.interactions.LookTargets
import me.hektortm.wossystems.systems.interactions.SpellHits
import me.hektortm.wossystems.systems.interactions.model.InteractionKey
import me.hektortm.wossystems.systems.stats.StatsManager
import me.hektortm.wossystems.systems.unlockables.UnlockableManager
import org.bukkit.OfflinePlayer
import org.bukkit.entity.Player
import java.util.logging.Level
import org.bukkit.plugin.java.JavaPlugin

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
    private val plugin: WoSSystems = JavaPlugin.getPlugin(WoSSystems::class.java)
    private val citems: CitemManager = plugin.citemManager
    private val unlockables: UnlockableManager = plugin.unlockableManager
    private val stats: StatsManager = plugin.statsManager

    private val magic = MagicConditions { plugin.magic }
    private val quests = QuestConditions({ plugin.questEngine }, { hub.sessions })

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
     * `has_citem_value_greater_than|less_than|equal_to` (any carried copy),
     * `holding_citem_value_greater_than|less_than|equal_to` (the main hand; value `<citem>:<name>`, see [CitemValues]),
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
     * `is_weather`, `is_not_weather` (`clear` | `rain` | `thunder`), `is_in_biome`, `is_not_in_biome`,
     * `time_between`, `time_not_between` (value = start tick, parameter = end tick) ([WorldConditions]),
     * `is_sneaking`, `is_not_sneaking`;
     * `is_looking_at`, `is_not_looking_at` (value = target: `self` the row's own NPC or block,
     * `display` any display of the row's interaction, `display:<id>` that one; parameter = max
     * distance, default 6; without a binding or with a bad target both fail) ([LookRules], [LookTargets]);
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

                "has_citem_value_greater_than" -> citemValues(player, v, false).any { it > amount(condition) }
                "has_citem_value_less_than" -> citemValues(player, v, false).any { it < amount(condition) }
                "has_citem_value_equal_to" -> citemValues(player, v, false).any { it.toDouble() == amount(condition) }
                "holding_citem_value_greater_than" -> citemValues(player, v, true).any { it > amount(condition) }
                "holding_citem_value_less_than" -> citemValues(player, v, true).any { it < amount(condition) }
                "holding_citem_value_equal_to" -> citemValues(player, v, true).any { it.toDouble() == amount(condition) }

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

                // The world: an unknown weather word or no biome fails both the condition and its "not" twin.
                "is_weather" -> WorldConditions.weatherIs(player.world, v) ?: false
                "is_not_weather" -> WorldConditions.weatherIs(player.world, v)?.not() ?: false
                "is_in_biome" -> WorldConditions.biomeIs(WorldConditions.biome(player), v) ?: false
                "is_not_in_biome" -> WorldConditions.biomeIs(WorldConditions.biome(player), v)?.not() ?: false
                // A tick that is no number or outside 0..23999 throws NumberFormatException: both fail.
                "time_between" -> timeBetween(player, condition)
                "time_not_between" -> !timeBetween(player, condition)

                "is_on_quest" -> quests.isOn(player, v)
                "is_not_on_quest" -> !quests.isOn(player, v)
                "has_completed_quest" -> quests.completed(player, v)
                "has_not_completed_quest" -> !quests.completed(player, v)
                "is_on_quest_step" -> quests.isOnStep(player, v, condition.parameter)
                "is_not_on_quest_step" -> !quests.isOnStep(player, v, condition.parameter)

                "is_sneaking" -> player.isSneaking
                "is_not_sneaking" -> !player.isSneaking
                // Value = target (binding or a display); parameter = max distance. Can't check: both fail.
                LookRules.LOOKING -> LookTargets.lookingAt(player, key, condition.value, condition.parameter) ?: false
                LookRules.NOT_LOOKING -> LookTargets.lookingAt(player, key, condition.value, condition.parameter)?.not() ?: false

                // Magic (spec §9). Without magic data (magic off, not loaded yet) the "has" ones fail.
                "has_spell" -> magic.knows(player, v)
                "has_not_spell" -> !magic.knows(player, v)
                "has_spell_level_greater_than" -> magic.level(player, v).toDouble() > amount(condition)
                "has_spell_level_less_than" -> magic.level(player, v).toDouble() < amount(condition)
                "has_spell_level_equal_to" -> magic.level(player, v).toDouble() == amount(condition)
                "has_spell_selected" -> v!!.equals(magic.selected(player), ignoreCase = true)
                "has_not_spell_selected" -> !v!!.equals(magic.selected(player), ignoreCase = true)
                "has_spell_cooldown" -> magic.cooldownMs(player, v) > 0
                "has_not_spell_cooldown" -> magic.cooldownMs(player, v) <= 0
                // parseDouble ignores surrounding spaces itself, as the Java version's trim() did
                "has_mana" -> magic.mana(player) >= java.lang.Double.parseDouble(v!!)
                "has_not_mana" -> magic.mana(player) < java.lang.Double.parseDouble(v!!)
                "has_wand" -> magic.hasWand(player)
                "has_not_wand" -> !magic.hasWand(player)
                "is_holding_wand" -> magic.holdsWand(player)
                "is_not_holding_wand" -> !magic.holdsWand(player)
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
                "has_citem", "has_not_citem" -> "has " + citems.countCitem(player, id!!)
                "is_holding_citem", "is_not_holding_citem" -> {
                    val held = citems.heldCitemId(player)
                    if (held == null) "holds no custom item" else "holds $held"
                }
                "has_citem_value_greater_than", "has_citem_value_less_than", "has_citem_value_equal_to" ->
                    citemValueStatus(player, id, false)
                "holding_citem_value_greater_than", "holding_citem_value_less_than", "holding_citem_value_equal_to" ->
                    citemValueStatus(player, id, true)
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
                "is_weather", "is_not_weather" -> "weather " + WorldConditions.weather(player.world)
                "is_in_biome", "is_not_in_biome" -> "in biome " + WorldConditions.biome(player)
                LookRules.LOOKING, LookRules.NOT_LOOKING -> LookTargets.problem(key, condition.value, condition.parameter)
                    ?: when (LookTargets.lookingAt(player, key, condition.value, condition.parameter)) {
                        true -> "looking"
                        false -> "not looking"
                        null -> "can't check"
                    }
                "time_between", "time_not_between" -> "time " + WorldConditions.tick(player.world)
                "is_on_quest", "is_not_on_quest" -> if (quests.isOn(player, id)) "on it" else "not on it"
                "has_completed_quest", "has_not_completed_quest" -> if (quests.completed(player, id)) "completed" else "not completed"
                "is_on_quest_step", "is_not_on_quest_step" -> quests.steps(player, id)
                "has_spell", "has_not_spell" -> if (magic.knows(player, id)) "knows it" else "doesn't know it"
                "has_spell_level_greater_than", "has_spell_level_less_than", "has_spell_level_equal_to" ->
                    "level " + magic.level(player, id)
                "has_spell_selected", "has_not_spell_selected" -> {
                    val selected = magic.selected(player)
                    if (selected == null) "has no spell selected" else "has $selected selected"
                }
                "has_spell_cooldown", "has_not_spell_cooldown" -> {
                    val left = magic.cooldownMs(player, id)
                    if (left <= 0) "ready" else ((left + 999) / 1000).toString() + "s left"
                }
                "has_mana", "has_not_mana" -> "has " + magic.mana(player)
                "has_wand", "has_not_wand" -> if (magic.hasWand(player)) "has a wand" else "has no wand"
                "is_holding_wand", "is_not_holding_wand" -> if (magic.holdsWand(player)) "holds their wand" else "holds no wand"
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

    /** Whether the world's time of day is from the value's tick to the parameter's (wrapping past 23999). */
    private fun timeBetween(player: Player, condition: Condition): Boolean = WorldConditions.timeBetween(
        WorldConditions.tick(player.world),
        WorldConditions.parseTick(condition.value),
        WorldConditions.parseTick(condition.parameter),
    )

    /**
     * The numbers a citem value condition looks at (value `<citem>:<name>`): every carried copy's,
     * or (`held`) the main hand's when it is that item. Empty for a bad value or an unknown name.
     */
    private fun citemValues(player: Player, v: String?, held: Boolean): List<Long> {
        val (id, name) = CitemValues.conditionTarget(v) ?: return listOf()
        val stacks = if (held) {
            listOf(player.inventory.itemInMainHand).filter { CitemManager.citemIdOf(it) == id }
        } else {
            citems.copies(player, id)
        }
        return stacks.mapNotNull { citems.valueOf(it, name) }
    }

    /** Debug text of a citem value condition: also says when the item has no such value (a typo, a renamed value). */
    private fun citemValueStatus(player: Player, v: String?, held: Boolean): String {
        val target = CitemValues.conditionTarget(v)
        return CitemValues.conditionStatus(target, citems.valueDefs(target?.first), citemValues(player, v, held), held)
    }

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
