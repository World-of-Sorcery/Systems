package me.hektortm.wossystems.systems.magic.model

import com.google.gson.JsonObject

/**
 * The central magic settings (`GET /v1/content/magic`, the "settings" object; wos-api
 * fills every default before it stores them, the same defaults are used here for a
 * missing key). Start values apply to a player's first magic data in a realm. The spellbook
 * fields (spec 2026-11-11 §8): the glyph ids of a filled and an empty XP bar segment and the
 * tooltip style of a mastered spell, the background glyph ids of the spellbook and the spell
 * picker; "" = the plain fallback.
 */
@JvmRecord
data class MagicSettings(
    val startMana: Double,
    val startMaxMana: Double,
    val startManaRegen: Double,
    val wandColor: ColorRange,
    val hubEnabled: Boolean,
    val xpBarFull: String,
    val xpBarEmpty: String,
    val masteredTooltip: String,
    val bookBackground: String,
    val pickerBackground: String,
) {

    /** The random wand colour's range: hue 0–360, saturation and brightness 0–100 %. */
    @JvmRecord
    data class ColorRange(val hueMin: Double, val hueMax: Double, val satMin: Double, val satMax: Double, val briMin: Double, val briMax: Double)

    companion object {
        @JvmStatic
        fun defaults(): MagicSettings = parse(JsonObject())

        @JvmStatic
        fun parse(s: JsonObject): MagicSettings {
            val c = if (s.has("wand_color") && s.get("wand_color").isJsonObject) s.getAsJsonObject("wand_color") else JsonObject()
            return MagicSettings(num(s, "start_mana", 100.0), num(s, "start_max_mana", 100.0), num(s, "start_mana_regen", 2.0),
                ColorRange(num(c, "hue_min", 0.0), num(c, "hue_max", 360.0), num(c, "sat_min", 50.0), num(c, "sat_max", 100.0),
                    num(c, "bri_min", 60.0), num(c, "bri_max", 100.0)),
                s.has("hub_enabled") && s.get("hub_enabled").isJsonPrimitive && s.get("hub_enabled").asBoolean,
                str(s, "xp_bar_full"), str(s, "xp_bar_empty"), str(s, "mastered_tooltip"),
                str(s, "book_background"), str(s, "picker_background"))
        }

        private fun str(o: JsonObject, key: String): String {
            val v = o.get(key)
            return if (v != null && v.isJsonPrimitive && v.asJsonPrimitive.isString) v.asString.trim() else ""
        }

        private fun num(o: JsonObject, key: String, fallback: Double): Double {
            val v = o.get(key)
            return if (SpellNode.isNumber(v)) v.asDouble else fallback
        }
    }
}
