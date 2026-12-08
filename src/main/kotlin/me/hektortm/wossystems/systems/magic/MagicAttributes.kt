package me.hektortm.wossystems.systems.magic

import com.google.gson.JsonObject
import com.google.gson.JsonParser

/**
 * Magic attributes a custom item's magic component gives (spec §6.3): max mana +N, mana
 * regen +N per second, cooldowns −N %, spell damage +N %. Bonuses of several items add up.
 */
data class MagicAttributes(val maxMana: Double, val regen: Double, val cooldownPct: Double, val damagePct: Double) {

    operator fun plus(o: MagicAttributes): MagicAttributes =
        MagicAttributes(maxMana + o.maxMana, regen + o.regen, cooldownPct + o.cooldownPct, damagePct + o.damagePct)

    companion object {
        val NONE = MagicAttributes(0.0, 0.0, 0.0, 0.0)

        /**
         * The attributes of an item's magic component (the citem data's `magic`, kept as
         * JSON on the item) for an item in [where] (`main_hand`, `off_hand`, `armor`); NONE
         * when the component's slot is another one or it can't be read.
         */
        fun parse(json: String?, where: String): MagicAttributes {
            if (json.isNullOrBlank()) return NONE
            val o = try {
                JsonParser.parseString(json).takeIf { it.isJsonObject }?.asJsonObject
            } catch (e: RuntimeException) {
                null
            } ?: return NONE
            val slot = str(o, "slot")
            if ("any" != slot && where != slot) return NONE
            return MagicAttributes(num(o, "max_mana"), num(o, "mana_regen"), num(o, "cooldown_reduction"), num(o, "spell_damage"))
        }

        private fun str(o: JsonObject, key: String): String {
            val e = o.get(key)
            return if (e != null && e.isJsonPrimitive) e.asString else "any"
        }

        private fun num(o: JsonObject, key: String): Double {
            val e = o.get(key)
            return if (e != null && e.isJsonPrimitive && e.asJsonPrimitive.isNumber) e.asDouble else 0.0
        }
    }
}
