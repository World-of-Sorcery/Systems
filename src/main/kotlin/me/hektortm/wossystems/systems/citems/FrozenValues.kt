package me.hektortm.wossystems.systems.citems

import com.google.gson.JsonObject
import com.google.gson.JsonParser
import com.google.gson.JsonParseException
import me.hektortm.wossystems.placeholder.Placeholders

/**
 * The saved placeholder values of a frozen custom item ([Keys.FROZEN]): each token of its name
 * and lore (`stats.amount:test` → `17`) as it read when a player got the item. The name and
 * lore stay stored as typed, so a portal edit still reaches the item; its tokens are then
 * filled in from these values instead of live ones.
 *
 * A token without a saved value (one the edit added) is filled in live, for whoever holds the
 * item then, and saved from then on. Layout tokens (glyphs, shifts, glyph-sheet text) are never
 * saved: they are part of the look, not a value. Pure: the live values come from the caller.
 *
 * An item that isn't frozen can carry saved values too: the ones it was given with ([give], a
 * leaderboard reward's place and time). They are shown the same way; other tokens stay live.
 */
object FrozenValues {

    private val LAYOUT = setOf("glyph", "shift", "text")

    /** The saved values as stored on the item; empty when there are none or they don't parse. */
    fun read(json: String?): MutableMap<String, String> {
        val out = LinkedHashMap<String, String>()
        if (json.isNullOrBlank()) return out
        val obj = try {
            JsonParser.parseString(json)
        } catch (e: JsonParseException) {
            return out
        }
        if (!obj.isJsonObject) return out
        for ((token, value) in obj.asJsonObject.entrySet()) {
            if (value.isJsonPrimitive) out[token] = value.asString
        }
        return out
    }

    /** The values as stored on the item. */
    fun write(values: Map<String, String>): String {
        val obj = JsonObject()
        for ((token, value) in values) obj.addProperty(token, value)
        return obj.toString()
    }

    /**
     * A token's value: the saved one, else the live one (added to `saved` when the token is a
     * value, not layout, and the live lookup knows it).
     */
    fun lookup(saved: MutableMap<String, String>, live: (Placeholders.Token) -> String?): (Placeholders.Token) -> String? =
        { token ->
            if (token.namespace in LAYOUT) {
                live(token)
            } else {
                saved[token.raw] ?: live(token)?.also { saved[token.raw] = it }
            }
        }

    /** A token's value: the saved one, else the live one; nothing is added (an item that isn't frozen). */
    fun lookupSaved(saved: Map<String, String>, live: (Placeholders.Token) -> String?): (Placeholders.Token) -> String? =
        { token -> if (token.namespace in LAYOUT) live(token) else saved[token.raw] ?: live(token) }

    /**
     * Saves in `saved` the values `given` has for the value tokens of `templates` (an item's name
     * and lore as typed), replacing what was saved for them. Tokens `given` doesn't know are left.
     */
    fun give(saved: MutableMap<String, String>, templates: List<String>, given: (Placeholders.Token) -> String?) {
        for (template in templates) {
            Placeholders.replace(template) { token ->
                if (token.namespace !in LAYOUT) given(token)?.let { saved[token.raw] = it }
                null
            }
        }
    }
}
