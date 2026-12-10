package me.hektortm.wossystems.systems.magic.model

import com.google.gson.JsonArray
import com.google.gson.JsonElement
import com.google.gson.JsonObject
import me.hektortm.wossystems.content.Json

/**
 * One node of a spell's graph: a shape or an effect, its fields, and (for shapes) the nodes
 * of each outlet. A field missing or of the wrong JSON type reads as the catalogue's default.
 */
class SpellNode private constructor(
    val kind: SpellCatalog.Kind,
    val id: String,
    private val data: JsonObject,
    private val children: Map<String, List<SpellNode>>,
) {

    val type: String get() = kind.type

    val isShape: Boolean get() = kind.isShape()

    val isEntityEffect: Boolean get() = kind.entityEffect

    fun children(outlet: String): List<SpellNode> = children[outlet] ?: listOf()

    private fun value(key: String): JsonElement? {
        val v = data.get(key)
        return if (v == null || v.isJsonNull) null else v
    }

    private fun fallback(key: String): JsonElement? = kind.defaults[key]

    fun num(key: String): Double {
        val v = value(key)
        if (isNumber(v)) return v!!.asDouble
        val d = fallback(key)
        return if (isNumber(d)) d!!.asDouble else 0.0
    }

    fun integer(key: String): Int = num(key).toInt()

    fun bool(key: String): Boolean {
        val v = value(key)
        if (v != null && v.isJsonPrimitive && v.asJsonPrimitive.isBoolean) return v.asBoolean
        val d = fallback(key)
        return d != null && d.isJsonPrimitive && d.asJsonPrimitive.isBoolean && d.asBoolean
    }

    fun str(key: String): String {
        val v = value(key)
        if (v != null && v.isJsonPrimitive && v.asJsonPrimitive.isString) return v.asString
        val d = fallback(key)
        return if (d != null && d.isJsonPrimitive && d.asJsonPrimitive.isString) d.asString else ""
    }

    fun strings(key: String): MutableList<String> {
        val v = value(key)
        val out = ArrayList<String>()
        if (v == null || !v.isJsonArray) return out
        for (e in v.asJsonArray) {
            if (e.isJsonPrimitive && e.asJsonPrimitive.isString) out.add(e.asString)
        }
        return out
    }

    /** A list field as raw JSON (conditions …); empty when missing or not a list. */
    fun array(key: String): JsonArray {
        val v = value(key)
        return if (v != null && v.isJsonArray) v.asJsonArray else JsonArray()
    }

    companion object {
        /**
         * Reads a list of nodes for a caster at `level`. Unknown types and non-objects are
         * skipped, each with a warning; their siblings stay. Nodes nest as deep as the spell has
         * them (no depth limit since 2026-11-03). An `at_level` node above `level` is left out (spec §3.5).
         *
         * A `use` node (`{"type":"use","node":"<id>"}`, feature request #25) stands for the node with
         * that id anywhere in `list`'s tree: the very same parsed object, so it runs again in the
         * use's place with that place's target. A use of a missing node, of another use, or of a node
         * it sits inside is skipped with a warning.
         */
        fun parseList(list: JsonArray, catalog: SpellCatalog, warnings: MutableList<String>, path: String, level: Int): List<SpellNode> {
            val index = HashMap<String, JsonObject>()
            indexIds(list, index)
            return Parser(catalog, warnings, level, index).list(list, path)
        }

        private const val USE = "use"

        /** Every object with an id in the tree, by id (the first one when an id repeats). */
        private fun indexIds(e: JsonElement, into: MutableMap<String, JsonObject>) {
            if (e.isJsonArray) {
                for (x in e.asJsonArray) indexIds(x, into)
            } else if (e.isJsonObject) {
                val o = e.asJsonObject
                val id = Json.str(o, "id", "")
                if (id.isNotEmpty()) into.putIfAbsent(id, o)
                for ((_, v) in o.entrySet()) if (v.isJsonArray) indexIds(v, into)
            }
        }

        fun isNumber(e: JsonElement?): Boolean = e != null && e.isJsonPrimitive && e.asJsonPrimitive.isNumber
    }

    /**
     * One spell's parse at one level. Each raw node is built once (keyed by the JSON object, so two
     * nodes that happen to share an id stay apart); its home and every use get that one object.
     */
    private class Parser(
        private val catalog: SpellCatalog,
        private val warnings: MutableList<String>,
        private val level: Int,
        private val index: Map<String, JsonObject>,
    ) {
        private val built = java.util.IdentityHashMap<JsonObject, SpellNode?>()

        /** The nodes being built right now (a use of one of them would run forever). */
        private val building = java.util.Collections.newSetFromMap(java.util.IdentityHashMap<JsonObject, Boolean>())

        fun list(list: JsonArray, path: String): List<SpellNode> {
            val out = ArrayList<SpellNode>()
            for (i in 0 until list.size()) {
                val at = "$path[$i]"
                val e = list.get(i)
                if (!e.isJsonObject) {
                    warnings.add("$at: not an object")
                    continue
                }
                val n = e.asJsonObject
                val node = if (Json.str(n, "type", "") == USE) use(n, at) else node(n, at)
                if (node != null) out.add(node)
            }
            return out
        }

        private fun use(n: JsonObject, at: String): SpellNode? {
            val id = Json.str(n, "node", "")
            val target = index[id]
            val problem = when {
                target == null -> ": there is no such node"
                Json.str(target, "type", "") == USE -> ": a use can't run another use"
                target in building -> " sits inside it"
                else -> return node(target, at)
            }
            warnings.add("$at: use of '$id'$problem")
            return null
        }

        private fun node(n: JsonObject, at: String): SpellNode? {
            if (built.containsKey(n)) return built[n]
            val type = Json.str(n, "type", "")
            val kind = catalog.kind(type)
            val node = when {
                kind == null -> {
                    warnings.add("$at: unknown type '$type'")
                    null
                }
                "at_level" == type && Json.integer(n, "level", 2) > level -> null
                else -> {
                    building.add(n)
                    val children = HashMap<String, List<SpellNode>>()
                    for (outlet in kind.outlets) {
                        val c = n.get(outlet)
                        if (c != null && c.isJsonArray) children[outlet] = list(c.asJsonArray, "$at.$outlet")
                    }
                    building.remove(n)
                    SpellNode(kind, Json.str(n, "id", ""), n, children)
                }
            }
            built[n] = node
            return node
        }
    }
}
