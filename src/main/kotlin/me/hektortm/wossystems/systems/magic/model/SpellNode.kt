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
    @get:JvmName("kind") val kind: SpellCatalog.Kind,
    @get:JvmName("id") val id: String,
    private val data: JsonObject,
    private val children: Map<String, List<SpellNode>>,
) {

    @get:JvmName("type") val type: String get() = kind.type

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
         */
        @JvmStatic
        fun parseList(list: JsonArray, catalog: SpellCatalog, warnings: MutableList<String>, path: String, level: Int): List<SpellNode> {
            val out = ArrayList<SpellNode>()
            for (i in 0 until list.size()) {
                val at = "$path[$i]"
                val e = list.get(i)
                if (!e.isJsonObject) {
                    warnings.add("$at: not an object")
                    continue
                }
                val n = e.asJsonObject
                val type = Json.str(n, "type", "")
                val kind = catalog.kind(type)
                if (kind == null) {
                    warnings.add("$at: unknown type '$type'")
                    continue
                }
                if ("at_level" == type && Json.integer(n, "level", 2) > level) continue
                val children = HashMap<String, List<SpellNode>>()
                for (outlet in kind.outlets) {
                    val c = n.get(outlet)
                    if (c != null && c.isJsonArray) {
                        children[outlet] = parseList(c.asJsonArray, catalog, warnings, "$at.$outlet", level)
                    }
                }
                out.add(SpellNode(kind, Json.str(n, "id", ""), n, children))
            }
            return out
        }

        @JvmStatic
        fun isNumber(e: JsonElement?): Boolean = e != null && e.isJsonPrimitive && e.asJsonPrimitive.isNumber
    }
}
