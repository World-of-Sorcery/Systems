package me.hektortm.wossystems.systems.citems

import com.google.gson.JsonArray
import com.google.gson.JsonElement
import com.google.gson.JsonObject
import com.google.gson.JsonParseException
import com.google.gson.JsonParser
import me.hektortm.wossystems.placeholder.Placeholders
import me.hektortm.wossystems.util.Operations

/**
 * A custom item's values: numbers each copy of the item keeps (a contract's `classes`, 3 of 5),
 * set up in the portal on the item (its data's `values`: name, start, max) and kept on each copy
 * ([Keys.VALUES], JSON name → number). A copy has no number for a value until one is changed, and
 * reads the value's start until then. Numbers never go below 0 or above the max.
 *
 * Pure: reading and writing the settings and numbers, changing a number, the remove rule
 * (`classes>=5`), a condition's value (`contract:classes`) and the `{citem.value|max:<name>}`
 * placeholders. The item and the player come from the caller ([CitemManager]).
 */
object CitemValues {

    /** The placeholder namespace: `{citem.value:<name>}`, `{citem.max:<name>}`. */
    const val NAMESPACE = "citem"

    private val NAME = Regex("[a-z0-9_]+")
    private val NUMBER = Regex("[0-9]+")

    /** One value as set up in the portal; [max] null: no max. */
    data class Def(val name: String, val start: Long, val max: Long?)

    /** A remove rule's comparison, as written. */
    enum class Cmp(val symbol: String) { GE(">="), LE("<="), GT(">"), LT("<"), EQ("=") }

    /** A remove rule: `classes>=5`. */
    data class Rule(val name: String, val cmp: Cmp, val number: Long) {
        fun matches(value: Long): Boolean = when (cmp) {
            Cmp.GE -> value >= number
            Cmp.LE -> value <= number
            Cmp.GT -> value > number
            Cmp.LT -> value < number
            Cmp.EQ -> value == number
        }
    }

    /**
     * The values set up in a citem's data, in order. A bad or repeated name is left out (the
     * portal refuses them; this only keeps a hand-made one from breaking the item); a start below
     * 0 becomes 0, a max below the start becomes the start.
     */
    fun defs(data: JsonObject): List<Def> {
        val values = data.get("values")
        return if (values != null && values.isJsonArray) defsOf(values.asJsonArray) else listOf()
    }

    private fun defsOf(array: JsonArray): List<Def> {
        val out = LinkedHashMap<String, Def>()
        for (e in array) {
            if (!e.isJsonObject) continue
            val o = e.asJsonObject
            val name = text(o.get("name")) ?: continue
            if (!NAME.matches(name) || name in out) continue
            val start = (number(o.get("start")) ?: 0).coerceAtLeast(0)
            val max = number(o.get("max"))?.coerceAtLeast(start)
            out[name] = Def(name, start, max)
        }
        return out.values.toList()
    }

    /** The settings as kept on the item ([Keys.VALUE_DEFS]). */
    fun writeDefs(defs: List<Def>): String {
        val array = JsonArray()
        for (d in defs) {
            val o = JsonObject()
            o.addProperty("name", d.name)
            o.addProperty("start", d.start)
            if (d.max != null) o.addProperty("max", d.max)
            array.add(o)
        }
        return array.toString()
    }

    /** The settings kept on an item, by name in their order; empty when there are none or they don't parse. */
    fun readDefs(json: String?): Map<String, Def> {
        val parsed = parse(json) ?: return emptyMap()
        if (!parsed.isJsonArray) return emptyMap()
        val out = LinkedHashMap<String, Def>()
        for (d in defsOf(parsed.asJsonArray)) out[d.name] = d
        return out
    }

    /** A copy's numbers ([Keys.VALUES]); empty when there are none or they don't parse. */
    fun readNumbers(json: String?): MutableMap<String, Long> {
        val out = LinkedHashMap<String, Long>()
        val parsed = parse(json) ?: return out
        if (!parsed.isJsonObject) return out
        for ((name, value) in parsed.asJsonObject.entrySet()) {
            number(value)?.let { out[name] = it }
        }
        return out
    }

    /** A copy's numbers as kept on it. */
    fun writeNumbers(numbers: Map<String, Long>): String {
        val o = JsonObject()
        for ((name, value) in numbers) o.addProperty(name, value)
        return o.toString()
    }

    /**
     * A copy's numbers as they should be kept: in the citem's value order, without names it has
     * no value for and without numbers equal to the start (a missing number reads as the start).
     * Copies with equal numbers are then stored alike and stack; empty means keep none.
     */
    fun normalize(numbers: Map<String, Long>, defs: Map<String, Def>): Map<String, Long> {
        val out = LinkedHashMap<String, Long>()
        for (def in defs.values) {
            val n = numbers[def.name] ?: continue
            if (n != def.start) out[def.name] = n
        }
        return out
    }

    /**
     * What a citem value condition saw, for debug mode: a bad value, a value name the item doesn't
     * have (a typo or a renamed value), or the numbers of the copies carried (`held`: in the hand).
     */
    fun conditionStatus(target: Pair<String, String>?, defs: Map<String, Def>, numbers: List<Long>, held: Boolean): String {
        if (target == null) return "the value must be <citem>:<value>"
        val (id, name) = target
        if (name !in defs) return "custom item '$id' has no value '$name'"
        if (numbers.isEmpty()) return if (held) "holds none" else "carries none"
        return if (held) "holds one at " + numbers[0] else "carries " + numbers.joinToString(", ")
    }

    /** The copy's number for the value: its own, else the start; within 0 and the max. */
    fun current(numbers: Map<String, Long>, def: Def): Long = clamp(numbers[def.name] ?: def.start, def)

    /** The number after `op` (add, take, set, reset to the start), within 0 and the max. */
    fun change(current: Long, op: Operations, amount: Long, def: Def): Long = clamp(
        when (op) {
            Operations.GIVE -> current + amount
            Operations.TAKE -> current - amount
            Operations.SET -> amount
            Operations.RESET -> def.start
        },
        def,
    )

    private fun clamp(n: Long, def: Def): Long = n.coerceIn(0, def.max ?: Long.MAX_VALUE)

    /** Remove rules joined with commas (`classes>=5,exams>=2`), or null when any of them is broken. */
    fun parseRules(text: String): List<Rule>? = text.split(',').map { parseRule(it) ?: return null }

    /** True when the copy meets every rule; `value` is its number of a value, null when its item has no such value. */
    fun meetsAll(rules: List<Rule>, value: (String) -> Long?): Boolean =
        rules.all { rule -> value(rule.name)?.let(rule::matches) ?: false }

    /** A remove rule (`classes>=5`: a value name, `>=` `<=` `>` `<` or `=`, a whole number), or null. */
    fun parseRule(text: String): Rule? {
        val at = text.indexOfFirst { it == '<' || it == '>' || it == '=' }
        if (at <= 0) return null
        val name = text.substring(0, at)
        val rest = text.substring(at)
        val cmp = Cmp.entries.sortedByDescending { it.symbol.length }.firstOrNull { rest.startsWith(it.symbol) } ?: return null
        val number = rest.substring(cmp.symbol.length)
        if (!NAME.matches(name) || !NUMBER.matches(number)) return null
        return Rule(name, cmp, number.toLongOrNull() ?: return null)
    }

    /** A citem value condition's value (`contract:classes`) as citem id and value name, or null. */
    fun conditionTarget(value: String?): Pair<String, String>? {
        if (value == null) return null
        val at = value.indexOf(':')
        if (at <= 0 || at == value.length - 1) return null
        return value.substring(0, at) to value.substring(at + 1)
    }

    /**
     * How a copy's text reads its tokens: `{citem.value:<name>}` and `{citem.max:<name>}` from
     * this copy's numbers and its citem's settings; every other token through `other`. A `citem`
     * token is always answered here, never by `other`, so a frozen item never saves it; one the
     * item has no value (or no max) for stays as written.
     */
    fun lookup(
        numbers: Map<String, Long>,
        defs: Map<String, Def>,
        other: (Placeholders.Token) -> String?,
    ): (Placeholders.Token) -> String? = { token ->
        if (token.namespace == NAMESPACE) token(token, numbers, defs) else other(token)
    }

    /** A `citem` token for a copy: its number or its value's max; null when the copy has neither. */
    fun token(token: Placeholders.Token, numbers: Map<String, Long>, defs: Map<String, Def>): String? {
        val def = defs[token.id ?: return null] ?: return null
        return when (token.key) {
            "value" -> current(numbers, def).toString()
            "max" -> def.max?.toString()
            else -> null
        }
    }

    private fun parse(json: String?): JsonElement? {
        if (json.isNullOrBlank()) return null
        return try {
            JsonParser.parseString(json)
        } catch (e: JsonParseException) {
            null
        }
    }

    private fun text(e: JsonElement?): String? =
        if (e != null && e.isJsonPrimitive && e.asJsonPrimitive.isString) e.asString else null

    private fun number(e: JsonElement?): Long? {
        if (e == null || !e.isJsonPrimitive || !e.asJsonPrimitive.isNumber) return null
        val d = e.asDouble
        return if (d == Math.floor(d) && !d.isInfinite()) d.toLong() else null
    }
}
