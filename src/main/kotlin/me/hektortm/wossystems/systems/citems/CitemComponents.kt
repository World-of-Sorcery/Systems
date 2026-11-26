package me.hektortm.wossystems.systems.citems

import com.google.gson.JsonArray
import com.google.gson.JsonElement
import com.google.gson.JsonObject
import com.google.gson.JsonPrimitive
import java.math.BigDecimal

/**
 * Turns a custom item's data components (as the portal stores them, JSON) into
 * Minecraft's own component syntax: the `[id=value,…]` part of
 * `/give @s stick[minecraft:equippable={slot:"head"}]`.
 *
 * [CitemBuilder] applies a handful of components itself through
 * `ItemMeta` ([TYPED]); every other one goes through here and the
 * server's item parser, so any vanilla component works — also ones added in
 * later versions — without code for each.
 *
 * A few portal editors store a friendlier shape than vanilla's; those are
 * translated in [snbt] (id, value).
 */
object CitemComponents {

    /** Applied by CitemBuilder through ItemMeta, not through the item parser. */
    @JvmField
    val TYPED: Set<String> = setOf(
        "minecraft:rarity", "minecraft:enchantment_glint_override", "minecraft:hide_tooltip",
        "minecraft:hide_additional_tooltip", "minecraft:item_name", "minecraft:damage",
        "minecraft:max_damage", "minecraft:unbreakable", "minecraft:repair_cost",
        "minecraft:max_stack_size", "minecraft:enchantments", "minecraft:stored_enchantments",
        "minecraft:food", "minecraft:trim",
        "minecraft:banner_patterns", "minecraft:map_color", "minecraft:map_id",
        "minecraft:written_book_content", "minecraft:fire_resistant",
    )

    private val COMPONENT_ID = Regex("[a-z0-9_.-]+:[a-z0-9_./-]+")

    /** `equippable` → `minecraft:equippable`. */
    @JvmStatic
    fun namespaced(id: String): String = if (id.contains(":")) id else "minecraft:$id"

    /**
     * The components the item parser applies: id → value in component syntax,
     * in the order given. Leaves out the [TYPED] ones, components
     * switched off (`false` / null) and ids that aren't component ids.
     */
    @JvmStatic
    fun vanilla(components: JsonObject): Map<String, String> {
        val out = LinkedHashMap<String, String>()
        for ((key, value) in components.entrySet()) {
            val id = namespaced(key.trim { it <= ' ' })
            if (TYPED.contains(id) || !COMPONENT_ID.matches(id)) continue
            val snbt = snbt(id, value)
            if (snbt != null) out[id] = snbt
        }
        return out
    }

    /** `minecraft:stick[a=1,b={}]`: what `ItemFactory#createItemStack` parses. */
    @JvmStatic
    fun itemString(itemId: String, components: Map<String, String>): String {
        if (components.isEmpty()) return itemId
        val sb = StringBuilder(itemId).append('[')
        var first = true
        for ((key, value) in components) {
            if (!first) sb.append(',')
            first = false
            sb.append(key).append('=').append(value)
        }
        return sb.append(']').toString()
    }

    /** One component's value in component syntax; null when the component is off. */
    @JvmStatic
    fun snbt(id: String, value: JsonElement?): String? {
        if (value == null || value.isJsonNull) return null
        // A component without settings ("glider", "intangible_projectile"): the portal stores true.
        if (value.isJsonPrimitive && value.asJsonPrimitive.isBoolean) {
            return if (value.asBoolean) "{}" else null
        }
        return when (id) {
            "minecraft:lodestone_tracker" -> lodestoneTracker(value)
            "minecraft:death_protection" -> deathProtection(value)
            "minecraft:dyed_color" -> color(value)
            "minecraft:custom_model_data" -> customModelData(value)
            "minecraft:potion_contents" -> potionContents(value)
            "minecraft:tool" -> tool(value)
            else -> snbt(value)
        }
    }

    /** The potion's custom_color may be a "#RRGGBB" string. */
    private fun potionContents(value: JsonElement): String {
        if (!value.isJsonObject) return snbt(value)
        val copy = value.asJsonObject.deepCopy()
        val color = copy.get("custom_color")
        if (color != null && color.isJsonPrimitive && color.asJsonPrimitive.isString) {
            val rgb = hex(color.asString)
            if (rgb != null) copy.addProperty("custom_color", rgb) else copy.remove("custom_color")
        }
        return snbt(copy)
    }

    /** A rule the editor added but left without blocks is dropped (it would make the whole tool invalid). */
    private fun tool(value: JsonElement): String {
        if (!value.isJsonObject) return snbt(value)
        val copy = value.asJsonObject.deepCopy()
        val rules = copy.get("rules")
        if (rules != null && rules.isJsonArray) {
            val kept = JsonArray()
            for (rule in rules.asJsonArray) {
                if (!rule.isJsonObject) continue
                val blocks = rule.asJsonObject.get("blocks")
                val empty = blocks == null || blocks.isJsonNull ||
                    (blocks.isJsonPrimitive && blocks.asString.isBlank())
                if (!empty) kept.add(rule)
            }
            copy.add("rules", kept)
        }
        return snbt(copy)
    }

    // ── portal shapes that differ from vanilla's ──────────────────────────────

    /** Portal: {x, y, z, dimension, tracked}. Vanilla: {target: {pos: [I; x, y, z], dimension}, tracked}. */
    private fun lodestoneTracker(value: JsonElement): String {
        if (!value.isJsonObject || !value.asJsonObject.has("x")) return snbt(value)
        val o = value.asJsonObject
        val dimension = if (o.has("dimension") && o.get("dimension").isJsonPrimitive) {
            o.get("dimension").asString
        } else {
            "minecraft:overworld"
        }
        val tracked = !o.has("tracked") || !o.get("tracked").isJsonPrimitive || o.get("tracked").asBoolean
        return "{target:{pos:[I;" + whole(o, "x") + "," + whole(o, "y") + "," + whole(o, "z") + "],dimension:" +
            quote(dimension) + "},tracked:" + tracked + "}"
    }

    private fun whole(o: JsonObject, key: String): Long {
        val e = o.get(key)
        return if (e != null && e.isJsonPrimitive && e.asJsonPrimitive.isNumber) e.asLong else 0
    }

    /** Portal (an old default): {death_effects: {death_effects: […]}}. Vanilla: {death_effects: […]}. */
    private fun deathProtection(value: JsonElement): String {
        if (!value.isJsonObject) return "{}"
        var effects: JsonElement? = value.asJsonObject.get("death_effects")
        if (effects != null && effects.isJsonObject) effects = effects.asJsonObject.get("death_effects")
        return if (effects != null && effects.isJsonArray) "{death_effects:" + snbt(effects) + "}" else "{}"
    }

    /** "#RRGGBB" → the decimal RGB vanilla wants; numbers pass through. */
    private fun color(value: JsonElement): String {
        if (value.isJsonPrimitive && value.asJsonPrimitive.isString) {
            val rgb = hex(value.asString)
            if (rgb != null) return rgb.toString()
        }
        return snbt(value)
    }

    /** custom_model_data's colors may be "#RRGGBB" strings. */
    private fun customModelData(value: JsonElement): String {
        if (!value.isJsonObject) return snbt(value)
        val copy = value.asJsonObject.deepCopy()
        val colors = copy.get("colors")
        if (colors != null && colors.isJsonArray) {
            val rgb = JsonArray()
            for (c in colors.asJsonArray) {
                val parsed = if (c.isJsonPrimitive && c.asJsonPrimitive.isString) hex(c.asString) else null
                rgb.add(if (parsed != null) JsonPrimitive(parsed) else c)
            }
            copy.add("colors", rgb)
        }
        return snbt(copy)
    }

    private fun hex(s: String): Int? {
        val h = s.trim { it <= ' ' }
        if (!h.startsWith("#") || h.length != 7) return null
        return try {
            h.substring(1).toInt(16)
        } catch (e: NumberFormatException) {
            null
        }
    }

    // ── JSON → SNBT ───────────────────────────────────────────────────────────

    /** Any JSON value as SNBT: objects and lists as they are, strings quoted, null members left out. */
    @JvmStatic
    fun snbt(value: JsonElement): String {
        if (value.isJsonObject) {
            val sb = StringBuilder("{")
            var first = true
            for ((key, member) in value.asJsonObject.entrySet()) {
                if (member == null || member.isJsonNull) continue
                if (!first) sb.append(',')
                first = false
                sb.append(quote(key)).append(':').append(snbt(member))
            }
            return sb.append('}').toString()
        }
        if (value.isJsonArray) {
            val sb = StringBuilder("[")
            var first = true
            for (e in value.asJsonArray) {
                if (e == null || e.isJsonNull) continue
                if (!first) sb.append(',')
                first = false
                sb.append(snbt(e))
            }
            return sb.append(']').toString()
        }
        val p = value.asJsonPrimitive
        if (p.isBoolean) return p.asBoolean.toString()
        if (p.isNumber) return number(p.asBigDecimal)
        return quote(p.asString)
    }

    /** Whole numbers as ints (longs get an L), others as plain decimals (never 1.0E-4). */
    private fun number(n: BigDecimal): String {
        val stripped = n.stripTrailingZeros()
        if (stripped.scale() <= 0) {
            val whole = stripped.toLong()
            return if (whole >= Int.MIN_VALUE && whole <= Int.MAX_VALUE) whole.toString() else whole.toString() + "L"
        }
        return stripped.toPlainString()
    }

    private fun quote(s: String): String = "\"" + s.replace("\\", "\\\\").replace("\"", "\\\"") + "\""
}
