package me.hektortm.wossystems.systems.magic.model

import com.google.gson.JsonArray
import com.google.gson.JsonElement
import com.google.gson.JsonObject
import me.hektortm.wossystems.condition.Condition
import me.hektortm.wossystems.content.Json
import me.hektortm.wossystems.systems.quests.model.QuestDef
import java.util.Collections

/**
 * A published spell version (`GET /v1/content/spells/published`): its name, icon,
 * settings (the root node) and the nodes that run on cast.
 *
 * Levels (magic spec §3.5): `settings.levels` is a list of rows, row `i` being
 * level `i + 2`: `{"xp": <XP from the level before>, "set": {"cooldown": 1.5,
 * "bolt.damage": 6}}`. Each level is parsed once into its own tier, a SpellDef with that
 * level's numbers and only the `at_level` nodes it reaches; [at] picks one.
 * The parsed spell itself is level 1.
 */
class SpellDef private constructor(
    @get:JvmName("id") val id: String,
    @get:JvmName("version") val version: Int,
    private val rawName: String,
    @get:JvmName("description") val description: String,
    @get:JvmName("icon") val icon: String,
    private val settings: JsonObject,
    @get:JvmName("catalog") val catalog: SpellCatalog,
    @get:JvmName("roots") val roots: List<SpellNode>,
    /** What could not be read (unknown types …), for one warning at load. */
    @get:JvmName("warnings") val warnings: List<String>,
    /** The level of this tier (1 for the parsed spell). */
    @get:JvmName("level") val level: Int,
    /** Every tier of the spell, level 1 first (shared by all of them). */
    private val tiers: List<SpellDef>,
    /** `costs[i]`: the XP from level `i + 1` to `i + 2`. */
    private val costs: DoubleArray,
    /** Every effect of the spell is on the caster (no shape but self). */
    @get:JvmName("casterOnly") val casterOnly: Boolean,
) {

    /** The name players see; the id made readable when it has none. */
    fun name(): String = rawName.ifBlank { id }

    // ── levels ──

    /** The highest level (1 without a level table). */
    fun maxLevel(): Int = tiers.size

    /** The spell at a level, clamped to 1 .. [maxLevel] (a lowered table counts as its max). */
    fun at(lvl: Int): SpellDef = tiers[maxOf(1, minOf(tiers.size, lvl)) - 1]

    /** The XP needed from `lvl` to the next level; 0 at or above the max. */
    fun xpToNext(lvl: Int): Double {
        val i = maxOf(1, lvl) - 1
        return if (i < costs.size) costs[i] else 0.0
    }

    // ── settings ──

    private fun setting(key: String): JsonElement? {
        val v = settings.get(key)
        return if (v == null || v.isJsonNull) catalog.settingDefault(key) else v
    }

    private fun settingNum(key: String): Double {
        val v = settings.get(key)
        if (SpellNode.isNumber(v)) return v.asDouble
        val d = catalog.settingDefault(key)
        return if (SpellNode.isNumber(d)) d!!.asDouble else 0.0
    }

    private fun settingStr(key: String): String {
        val v = setting(key)
        if (v != null && v.isJsonPrimitive && v.asJsonPrimitive.isString) return v.asString
        val d = catalog.settingDefault(key)
        return if (d != null && d.isJsonPrimitive && d.asJsonPrimitive.isString) d.asString else ""
    }

    private fun settingBool(key: String): Boolean {
        val v = setting(key)
        if (v != null && v.isJsonPrimitive && v.asJsonPrimitive.isBoolean) return v.asBoolean
        val d = catalog.settingDefault(key)
        return d != null && d.isJsonPrimitive && d.asJsonPrimitive.isBoolean && d.asBoolean
    }

    /** The item model shown in the spellbook ("" = an enchanted book; spec 2026-11-11 §5). */
    fun bookIcon(): String = settingStr("book_icon")

    fun manaCost(): Double = settingNum("mana_cost")

    /** Seconds, before the cooldown attribute. */
    fun cooldown(): Double = settingNum("cooldown")

    fun conditions(): List<Condition> = QuestDef.conditions(Json.array(settings, "conditions"))

    fun matchOne(): Boolean = "one" == settingStr("condition_match")

    fun failMessage(): String = settingStr("fail_message")

    fun castSound(): String = settingStr("cast_sound")

    fun castParticle(): String = settingStr("cast_particle")

    fun castColor(): String = settingStr("cast_color")

    /** Seconds it charges before it fires (0: at once). */
    fun chargeTime(): Double = settingNum("charge_time")

    fun chargeParticle(): String = settingStr("charge_particle")

    fun chargeColor(): String = settingStr("charge_color")

    fun chargeSound(): String = settingStr("charge_sound")

    fun chargeSoundLoop(): Boolean = settingBool("charge_sound_loop")

    /** Slowness while charging: 0 off, 1–5 like Slowness I–V. */
    fun chargeSlow(): Int = settingNum("charge_slow").toInt()

    fun chargeInterrupt(): Boolean = settingBool("charge_interrupt")

    fun xpCast(): Double = settingNum("xp_cast")

    fun xpHit(): Double = settingNum("xp_hit")

    fun xpKill(): Double = settingNum("xp_kill")

    /** Command lines run on each new level ({level}: the new level). */
    fun levelUpActions(): List<String> = Json.strings(settings, "level_up_actions")

    companion object {
        @JvmStatic
        fun parse(v: JsonObject, catalog: SpellCatalog): SpellDef {
            val settings = Json.`object`(v, "settings")
            val graph = Json.`object`(v, "graph")
            val rows = Json.array(settings, "levels")
            val costs = DoubleArray(rows.size())
            for (i in 0 until rows.size()) {
                val xp = if (rows.get(i).isJsonObject) rows.get(i).asJsonObject.get("xp") else null
                costs[i] = if (SpellNode.isNumber(xp)) maxOf(0.0, xp!!.asDouble) else 0.0
            }
            val casterOnly = onlyCaster(Json.array(graph, "on_cast"), catalog)
            val tiers = ArrayList<SpellDef>()
            val shared: List<SpellDef> = Collections.unmodifiableList(tiers)
            val set = LinkedHashMap<String, JsonElement>()
            for (lvl in 1..rows.size() + 1) {
                if (lvl >= 2 && rows.get(lvl - 2).isJsonObject) {
                    val row = Json.`object`(rows.get(lvl - 2).asJsonObject, "set")
                    for ((key, value) in row.entrySet()) set[key] = value
                }
                var s = settings
                var g = graph
                if (set.isNotEmpty()) {
                    s = settings.deepCopy()
                    g = graph.deepCopy()
                    apply(set, s, g)
                }
                val warnings = ArrayList<String>()
                val roots = SpellNode.parseList(Json.array(g, "on_cast"), catalog, warnings, "on_cast", lvl)
                tiers.add(SpellDef(Json.str(v, "spell_id", ""), Json.integer(v, "version", 0), Json.str(v, "name", ""),
                    Json.str(v, "description", ""), Json.str(v, "icon", ""), s, catalog, java.util.List.copyOf(roots),
                    java.util.List.copyOf(warnings), lvl, shared, costs, casterOnly))
            }
            return tiers[0]
        }

        /** Sets each level key: a setting ("cooldown") or a node's field ("bolt.damage", split at the last dot). */
        private fun apply(set: Map<String, JsonElement>, settings: JsonObject, graph: JsonObject) {
            for ((key, value) in set) {
                val dot = key.lastIndexOf('.')
                if (dot < 0) {
                    settings.add(key, value)
                    continue
                }
                findNode(graph, key.substring(0, dot))?.add(key.substring(dot + 1), value)
            }
        }

        private fun findNode(e: JsonElement, id: String): JsonObject? {
            if (e.isJsonArray) {
                for (c in e.asJsonArray) findNode(c, id)?.let { return it }
            } else if (e.isJsonObject) {
                val o = e.asJsonObject
                if (o.has("type") && id == Json.str(o, "id")) return o
                for ((_, value) in o.entrySet()) {
                    if (!value.isJsonArray) continue
                    findNode(value, id)?.let { return it }
                }
            }
            return null
        }

        /** No shape but `self` anywhere: every effect is on the caster (spec §3.5, XP for hitting yourself). */
        private fun onlyCaster(nodes: JsonArray, catalog: SpellCatalog): Boolean {
            for (e in nodes) {
                if (!e.isJsonObject) continue
                val n = e.asJsonObject
                val type = Json.str(n, "type", "")
                val k = catalog.kind(type) ?: continue
                if (k.isShape() && "self" != type) return false
                for (outlet in k.outlets) {
                    if (!onlyCaster(Json.array(n, outlet), catalog)) return false
                }
            }
            return true
        }
    }
}
