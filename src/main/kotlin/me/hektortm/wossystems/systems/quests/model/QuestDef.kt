package me.hektortm.wossystems.systems.quests.model

import com.google.gson.JsonElement
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import me.hektortm.wossystems.condition.Condition
import me.hektortm.wossystems.content.Json
import java.util.Collections

/**
 * One published version of a quest or sequence (wos-api
 * `GET /v1/content/quests/published` or `…/versions/{n}`):
 * its nodes, the edges between them and its settings.
 */
class QuestDef(
    @get:JvmName("id") val id: String,
    @get:JvmName("version") val version: Int,
    @get:JvmName("type") val type: String,
    @get:JvmName("settings") val settings: JsonObject,
    nodes: Map<String, QuestNode>,
    edges: List<Edge>,
) {

    /** One edge: leaves `source` through the exit `handle`. */
    @JvmRecord
    data class Edge(val source: String, val handle: String, val target: String)

    @get:JvmName("nodes") val nodes: Map<String, QuestNode> = Collections.unmodifiableMap(nodes)
    @get:JvmName("edges") val edges: List<Edge> = java.util.List.copyOf(edges)

    @get:JvmName("sequence") val sequence: Boolean get() = "sequence" == type

    fun node(id: String?): QuestNode? = nodes[id]

    fun start(): QuestNode? = nodes.values.firstOrNull { it.`is`("start") }

    /** Where the exit `handle` of `source` leads, or null when it is not connected. */
    fun next(source: String, handle: String): String? =
        edges.firstOrNull { it.source == source && it.handle == handle }?.target

    /** Every exit of a node that is connected, with its target (a split's branches). */
    fun exitsOf(source: String): List<Edge> = edges.filter { it.source == source }

    /** How many edges lead into a node (a join waits for that many with mode all). */
    fun inbound(target: String): Int = edges.count { it.target == target }

    /** Every interaction a click node of this graph targets (clicks on them belong to the sequence). */
    fun clickTargets(): List<String> {
        val out = ArrayList<String>()
        for (n in nodes.values) {
            val t = n.str("target")
            if (n.`is`("click") && t.isNotEmpty() && !out.contains(t)) out.add(t)
        }
        return out
    }

    // ── settings ──

    fun setting(key: String): String = Json.str(settings, key, "")

    fun repeatable(): Boolean = "repeatable" == setting("repeat")

    fun cooldown(): String = setting("cooldown")

    fun startsAt(): String = setting("starts_at")

    /** Whether the generated recipe menu lists it (`menu: false` turns that off). */
    fun inMenu(): Boolean = flagOrTrue("menu")

    fun menuIcon(): String = Json.str(Json.`object`(settings, "menu_icon"), "citem", "")

    /** `off`, `local` or `stat`. */
    fun scoreMode(): String = Json.str(Json.`object`(settings, "score"), "mode", "off")

    fun scoreStat(): String = Json.str(Json.`object`(settings, "score"), "stat", "")

    fun scoreOn(): Boolean = "local" == scoreMode() || "stat" == scoreMode()

    fun theme(key: String): String = Json.str(Json.`object`(settings, "theme"), key, "")

    fun returnOnCancel(): Boolean = flagOrTrue("return_on_cancel")

    fun startMatchOne(): Boolean = "one" == setting("start_match")

    fun startConditions(): List<Condition> = conditions(Json.array(settings, "start_conditions"))

    /** A boolean setting that is on unless it is written as `false`. */
    private fun flagOrTrue(key: String): Boolean {
        val e = Json.field(settings, key)
        return e == null || !e.isJsonPrimitive || !e.asJsonPrimitive.isBoolean || e.asBoolean
    }

    companion object {
        /** Reads a version row: `quest_id, version, type, settings, graph`. */
        @JvmStatic
        fun parse(row: JsonObject): QuestDef {
            val graph = obj(row, "graph")
            val nodes = LinkedHashMap<String, QuestNode>()
            for (e in Json.array(graph, "nodes")) {
                if (!e.isJsonObject) continue
                val n = e.asJsonObject
                val id = Json.str(n, "id", "")
                if (id.isNotEmpty()) nodes[id] = QuestNode(id, Json.str(n, "kind", ""), Json.`object`(n, "data"))
            }
            val edges = ArrayList<Edge>()
            for (e in Json.array(graph, "edges")) {
                if (!e.isJsonObject) continue
                val x = e.asJsonObject
                edges.add(Edge(Json.str(x, "source", ""), Json.str(x, "sourceHandle", ""), Json.str(x, "target", "")))
            }
            val id = Json.str(row, "quest_id", Json.str(row, "id", ""))
            return QuestDef(id, Json.integer(row, "version", 0), Json.str(row, "type", "quest"), obj(row, "settings"), nodes, edges)
        }

        /** A JSON object field, also one stored as JSON text. */
        private fun obj(o: JsonObject, key: String): JsonObject {
            val e = Json.field(o, key) ?: return JsonObject()
            if (e.isJsonObject) return e.asJsonObject
            return try {
                val parsed = JsonParser.parseString(e.asString)
                if (parsed.isJsonObject) parsed.asJsonObject else JsonObject()
            } catch (ex: RuntimeException) {
                JsonObject()
            }
        }

        /** The conditions of a Check node or the start conditions (key, value, parameter). */
        @JvmStatic
        fun conditions(list: Iterable<JsonElement>): List<Condition> {
            val out = ArrayList<Condition>()
            for (e in list) {
                if (!e.isJsonObject) continue
                val c = e.asJsonObject
                out.add(Condition(Json.str(c, "condition_key", ""), Json.str(c, "value", ""), Json.str(c, "parameter", "")))
            }
            return out
        }
    }
}
