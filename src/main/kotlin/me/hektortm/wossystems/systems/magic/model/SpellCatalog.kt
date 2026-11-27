package me.hektortm.wossystems.systems.magic.model

import com.google.gson.JsonElement
import com.google.gson.JsonObject
import me.hektortm.wossystems.content.Json

/**
 * The spell format as wos-api defines it (`GET /v1/content/spells/catalog`): every
 * node kind with its field defaults and outlets, the settings' defaults, and the limits.
 * The plugin never hard-codes a default, so the portal, the agent guide and the engine agree.
 */
class SpellCatalog private constructor(
    private val kinds: Map<String, Kind>,
    private val settingDefaults: Map<String, JsonElement>,
    @get:JvmName("limits") val limits: Limits,
) {

    /** One node kind: its defaults by field key, its outlet keys, whether it acts on a target entity. */
    @JvmRecord
    data class Kind(
        val type: String,
        val category: String,
        val defaults: Map<String, JsonElement>,
        val outlets: List<String>,
        val entityEffect: Boolean,
        val harmful: Boolean,
        val harmlessWhen: Map<String, List<String>>,
    ) {
        fun isShape(): Boolean = "shape" == category

        fun harmful(n: SpellNode): Boolean {
            if (!harmful) return false
            if (harmlessWhen.isEmpty()) return true
            for ((key, values) in harmlessWhen) {
                if (values.contains(n.str(key))) return false
            }
            return true
        }
    }

    /** The caps every spell obeys (spec §3.4). */
    @JvmRecord
    data class Limits(
        val maxShapes: Int, val maxAreas: Int, val maxCommands: Int, val areaEntitiesPerTick: Int, val maxAnimations: Int,
        val maxLevel: Int, val maxVelocity: Int, val maxRuns: Int, val maxItems: Int, val maxDisplays: Int, val maxFakeBlocks: Int,
        val maxCastDepth: Int, val maxFragments: Int,
    )

    fun kind(type: String?): Kind? = if (type == null) null else kinds[type]

    fun settingDefault(key: String): JsonElement? = settingDefaults[key]

    companion object {
        @JvmStatic
        fun parse(json: JsonObject): SpellCatalog {
            val kinds = HashMap<String, Kind>()
            for (e in Json.array(json, "kinds")) {
                if (!e.isJsonObject) continue
                val k = e.asJsonObject
                val outlets = ArrayList<String>()
                for (o in Json.array(k, "outlets")) {
                    if (o.isJsonObject) outlets.add(Json.str(o.asJsonObject, "key", ""))
                }
                val type = Json.str(k, "type", "")
                val harmful = Json.bool(k, "harmful", false)
                val harmlessWhen = HashMap<String, List<String>>()
                val hw = Json.`object`(k, "harmless_when")
                for (key in hw.keySet()) {
                    val elem = hw.get(key)
                    if (elem != null && elem.isJsonArray) {
                        val list = ArrayList<String>()
                        for (item in elem.asJsonArray) {
                            if (item.isJsonPrimitive && item.asJsonPrimitive.isString) list.add(item.asString)
                        }
                        harmlessWhen[key] = java.util.List.copyOf(list)
                    }
                }
                kinds[type] = Kind(type, Json.str(k, "category", ""), defaults(Json.array(k, "fields")), java.util.List.copyOf(outlets),
                    Json.bool(k, "entity_effect", false), harmful, java.util.Map.copyOf(harmlessWhen))
            }
            val l = Json.`object`(json, "limits")
            val limits = Limits(Json.integer(l, "max_shapes", 10),
                Json.integer(l, "max_areas", 4), Json.integer(l, "max_commands", 20), Json.integer(l, "area_entities_per_tick", 16),
                Json.integer(l, "max_animations", 8), Json.integer(l, "max_level", 20), Json.integer(l, "max_velocity", 4),
                Json.integer(l, "max_runs", 500), Json.integer(l, "max_items", 64), Json.integer(l, "max_displays", 16),
                Json.integer(l, "max_fake_blocks", 200), Json.integer(l, "max_cast_depth", 2), Json.integer(l, "max_fragments", 64))
            return SpellCatalog(java.util.Map.copyOf(kinds), defaults(Json.array(json, "settings")), limits)
        }

        /** A catalogue that knows nothing (before the first load): every spell's nodes are skipped. */
        @JvmStatic
        fun empty(): SpellCatalog = parse(JsonObject())

        private fun defaults(fields: Iterable<JsonElement>): Map<String, JsonElement> {
            val out = HashMap<String, JsonElement>()
            for (f in fields) {
                if (!f.isJsonObject) continue
                val o = f.asJsonObject
                val d = o.get("default")
                if (d != null && !d.isJsonNull) out[Json.str(o, "key", "")] = d
            }
            return java.util.Map.copyOf(out)
        }
    }
}
