package me.hektortm.wossystems.systems.fishing.model

import com.google.gson.JsonObject
import me.hektortm.wossystems.content.Json

/** The singleton fishing settings (`/v1/content/fishing-settings`). */
data class FishingSettings(
    /** What an empty pool does: `message` or `vanilla`. */
    val nothing: String = "message",
    val vanillaXp: Boolean = false,
    val catchStat: String = "",
    val xpStat: String = "",
    val levels: List<Int> = listOf(100, 200, 350, 550, 800),
    /** Catches of this rarity or above are announced; `null` = never. */
    val announceFrom: Rarity? = Rarity.LEGENDARY,
    /** The rod citem value that holds its luck. */
    val luckKey: String = "fishing_luck",
) {
    /** Fishing levels are on when an XP stat is named. */
    val levelsOn: Boolean get() = xpStat.isNotBlank()

    companion object {
        fun defaults(): FishingSettings = FishingSettings()

        /**
         * The API's `settings` object; a missing key takes its default. A blank `announce_from` means
         * never; an unknown one keeps the default (it must not announce everything). An empty
         * `levels` list stays empty (max level 1); entries that are no positive whole number are dropped.
         */
        fun parse(s: JsonObject): FishingSettings {
            val d = FishingSettings()
            val announce = Json.str(s, "announce_from")?.trim()
            val levels = if (Json.field(s, "levels") == null) {
                d.levels
            } else {
                Json.array(s, "levels").mapNotNull { e ->
                    val n = if (e.isJsonPrimitive && e.asJsonPrimitive.isNumber) e.asDouble else null
                    if (n != null && n >= 1 && n == Math.floor(n)) n.toInt() else null
                }
            }
            return FishingSettings(
                nothing = if (Json.str(s, "nothing")?.trim().equals("vanilla", ignoreCase = true)) "vanilla" else "message",
                vanillaXp = Json.field(s, "vanilla_xp")?.let { it.isJsonPrimitive && it.asBoolean } ?: d.vanillaXp,
                catchStat = Json.str(s, "catch_stat", "").trim(),
                xpStat = Json.str(s, "xp_stat", "").trim(),
                levels = levels,
                announceFrom = when {
                    announce == null -> d.announceFrom
                    announce.isEmpty() -> null
                    else -> Rarity.entries.firstOrNull { it.name.equals(announce, ignoreCase = true) } ?: d.announceFrom
                },
                luckKey = Json.str(s, "luck_key", d.luckKey).trim().ifEmpty { d.luckKey },
            )
        }
    }
}
