package me.hektortm.wossystems.systems.fishing.model

import com.google.gson.JsonElement
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import me.hektortm.wossystems.content.Json

/** The four per-fish uncaught hint slots; unlock conditions live at `fishing`, `<fishId>:hint:<key>`. */
enum class HintKind(val key: String) {
    RARITY("rarity"),
    LOCATION("location"),
    CONDITIONS("conditions"),
    CUSTOM("custom"),
}

/** One uncaught hint slot on a [FishingItem]: off by default, optionally gated by conditions and/or hand-written. */
data class FishHint(
    val enabled: Boolean = false,
    /** `all` or `one`: how this hint's unlock conditions combine. */
    val matchtype: String = "all",
    /** Optional hand-written text (overrides auto-generated text for rarity/location/conditions, or provides custom hint body). */
    val text: String = "",
)

/** Per-fish uncaught journal hints (all disabled by default). */
data class FishHints(
    val rarity: FishHint = FishHint(),
    val location: FishHint = FishHint(),
    val conditions: FishHint = FishHint(),
    val custom: FishHint = FishHint(),
) {
    operator fun get(kind: HintKind): FishHint = when (kind) {
        HintKind.RARITY -> rarity
        HintKind.LOCATION -> location
        HintKind.CONDITIONS -> conditions
        HintKind.CUSTOM -> custom
    }

    companion object {
        /** Parses `hints` from either a JSON object or a JSON string (matching `content.fishing_item.hints`). */
        fun parse(el: JsonElement?): FishHints {
            val obj = toObject(el) ?: return FishHints()
            return FishHints(
                rarity = parseEntry(obj, HintKind.RARITY.key),
                location = parseEntry(obj, HintKind.LOCATION.key),
                conditions = parseEntry(obj, HintKind.CONDITIONS.key),
                custom = parseEntry(obj, HintKind.CUSTOM.key),
            )
        }

        private fun toObject(el: JsonElement?): JsonObject? {
            if (el == null || el.isJsonNull) return null
            if (el.isJsonObject) return el.asJsonObject
            if (el.isJsonPrimitive && el.asJsonPrimitive.isString) {
                val raw = el.asString.trim()
                if (raw.isEmpty() || raw == "null") return null
                return try {
                    val parsed = JsonParser.parseString(raw)
                    if (parsed.isJsonObject) parsed.asJsonObject else null
                } catch (_: RuntimeException) {
                    null
                }
            }
            return null
        }

        private fun parseEntry(root: JsonObject, key: String): FishHint {
            val el = Json.field(root, key)
            if (el == null || !el.isJsonObject) return FishHint()
            val o = el.asJsonObject
            val enabled = Json.field(o, "enabled")?.let { it.isJsonPrimitive && it.asJsonPrimitive.isBoolean && it.asBoolean } ?: false
            val mt = if (Json.str(o, "matchtype", "").trim().equals("one", ignoreCase = true)) "one" else "all"
            val text = Json.str(o, "text", "").trim()
            return FishHint(enabled, mt, text)
        }
    }
}
