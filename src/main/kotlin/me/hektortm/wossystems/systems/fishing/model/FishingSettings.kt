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
    /** The journal's categories in order; none = the journal lists every catch at once. */
    val categories: List<FishingCategory> = emptyList(),
    /** How `/fishing journal` is laid out and styled. */
    val journal: JournalAppearance = JournalAppearance(),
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
                categories = sanitizeParents(
                    Json.array(s, "categories").filter { it.isJsonObject }
                        .mapNotNull { category(it.asJsonObject) }.distinctBy { it.id },
                ),
                journal = JournalAppearance.parse(Json.field(s, "journal")?.takeIf { it.isJsonObject }?.asJsonObject),
            )
        }

        /** One category; null without an id or a name. */
        private fun category(o: JsonObject): FishingCategory? {
            val id = Json.str(o, "id", "").trim().lowercase()
            val name = Json.str(o, "name", "").trim()
            if (id.isEmpty() || name.isEmpty()) return null
            return FishingCategory(
                id,
                name,
                iconKind = if (Json.str(o, "icon_kind", "").trim().equals("citem", ignoreCase = true)) "citem" else "material",
                icon = Json.str(o, "icon", "").trim(),
                description = Json.str(o, "description", ""),
                parentId = Json.str(o, "parent_id", "").trim().lowercase(),
            )
        }

        /** Drops missing, self-referencing or cyclic parent links so no category can ever become unreachable. */
        private fun sanitizeParents(categories: List<FishingCategory>): List<FishingCategory> {
            val byId = categories.associateBy { it.id }
            return categories.map { cat ->
                if (cat.parentId.isEmpty() || cat.parentId == cat.id || cat.parentId !in byId) {
                    if (cat.parentId.isEmpty()) cat else cat.copy(parentId = "")
                } else {
                    val visited = HashSet<String>().apply { add(cat.id) }
                    var cur: String? = cat.parentId
                    var cyclic = false
                    while (!cur.isNullOrEmpty()) {
                        if (!visited.add(cur)) {
                            cyclic = true
                            break
                        }
                        cur = byId[cur]?.parentId
                    }
                    if (cyclic) cat.copy(parentId = "") else cat
                }
            }
        }
    }
}
