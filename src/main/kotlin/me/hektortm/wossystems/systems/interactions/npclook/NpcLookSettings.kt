package me.hektortm.wossystems.systems.interactions.npclook

import com.google.gson.JsonElement
import com.google.gson.JsonObject
import com.google.gson.JsonParser

/** Where a `player` look's skin comes from. */
sealed interface SkinRef {
    /** A Skin Library skin (its current picture, signed by the API). */
    data class Library(val id: Long) : SkinRef

    /** That Minecraft account's current skin (looked up from Mojang). */
    data class PlayerName(val name: String) : SkinRef
}

/**
 * How a bound NPC looks to one player, read from an NPC look row's settings JSON.
 * Every field is optional: null (or an empty map) means "keep what the player would
 * otherwise see". Reading never fails: a field of the wrong kind or outside its list
 * of values counts as unset. No server types, so it can be unit-tested.
 */
data class NpcLookSettings(
    val type: String? = null,
    val skin: SkinRef? = null,
    val name: String? = null,
    val nameVisible: Boolean? = null,
    val glow: Boolean? = null,
    val glowColor: String? = null,
    /** Slot (see [SLOTS]) → `<material>` or `citem:<id>`. */
    val equipment: Map<String, String> = emptyMap(),
    val scale: Double? = null,
    val pose: String? = null,
    val onFire: Boolean? = null,
    val invisible: Boolean? = null,
    val baby: Boolean? = null,
    /** Type-specific looks (see [VARIANTS]) → value. */
    val variant: Map<String, String> = emptyMap(),
) {
    companion object {
        val SLOTS = setOf("mainhand", "offhand", "head", "chest", "legs", "feet")
        val POSES = setOf("standing", "crouching", "sleeping", "swimming")
        val GLOW_COLORS = setOf(
            "black", "dark_blue", "dark_green", "dark_aqua", "dark_red", "dark_purple", "gold", "gray",
            "dark_gray", "blue", "green", "aqua", "red", "light_purple", "yellow", "white",
        )
        val VARIANTS = setOf("villager_type", "profession", "sheep_color", "horse_color")

        /** The `scale` attribute's range in 1.21.8. */
        const val MIN_SCALE = 0.0625
        const val MAX_SCALE = 16.0

        fun parse(json: String?): NpcLookSettings {
            val o = jsonObject(json) ?: return NpcLookSettings()
            return NpcLookSettings(
                type = text(o, "type")?.lowercase(),
                skin = skin(o.get("skin")),
                name = text(o, "name"),
                nameVisible = bool(o, "name_visible"),
                glow = bool(o, "glow"),
                glowColor = text(o, "glow_color")?.lowercase()?.takeIf { it in GLOW_COLORS },
                equipment = strings(o.get("equipment")).filterKeys { it in SLOTS },
                scale = number(o, "scale")?.coerceIn(MIN_SCALE, MAX_SCALE),
                pose = text(o, "pose")?.lowercase()?.takeIf { it in POSES },
                onFire = bool(o, "on_fire"),
                invisible = bool(o, "invisible"),
                baby = bool(o, "baby"),
                variant = strings(o.get("variant")).filterKeys { it in VARIANTS }.mapValues { it.value.lowercase() },
            )
        }

        private fun jsonObject(json: String?): JsonObject? {
            if (json.isNullOrBlank()) return null
            return try {
                JsonParser.parseString(json).takeIf { it.isJsonObject }?.asJsonObject
            } catch (e: RuntimeException) {
                null
            }
        }

        private fun primitive(o: JsonObject, key: String): JsonElement? =
            o.get(key)?.takeIf { it.isJsonPrimitive }

        /** A JSON string, trimmed; blank is unset. */
        private fun text(o: JsonObject, key: String): String? {
            val p = primitive(o, key)?.asJsonPrimitive ?: return null
            return if (p.isString) p.asString.trim().ifEmpty { null } else null
        }

        private fun bool(o: JsonObject, key: String): Boolean? {
            val p = primitive(o, key)?.asJsonPrimitive ?: return null
            return if (p.isBoolean) p.asBoolean else null
        }

        private fun number(o: JsonObject, key: String): Double? {
            val p = primitive(o, key)?.asJsonPrimitive ?: return null
            return if (p.isNumber) p.asDouble.takeIf { it.isFinite() } else null
        }

        /** A JSON object of non-blank strings (trimmed); anything else is empty. */
        private fun strings(e: JsonElement?): Map<String, String> {
            if (e == null || !e.isJsonObject) return emptyMap()
            val out = LinkedHashMap<String, String>()
            for ((k, v) in e.asJsonObject.entrySet()) {
                if (v.isJsonPrimitive && v.asJsonPrimitive.isString) {
                    val s = v.asString.trim()
                    if (s.isNotEmpty()) out[k.lowercase()] = s
                }
            }
            return out
        }

        private fun skin(e: JsonElement?): SkinRef? {
            if (e == null || !e.isJsonObject) return null
            val o = e.asJsonObject
            val lib = number(o, "library")
            if (lib != null && lib >= 1 && lib == Math.floor(lib)) return SkinRef.Library(lib.toLong())
            val player = text(o, "player") ?: return null
            return SkinRef.PlayerName(player)
        }
    }
}
