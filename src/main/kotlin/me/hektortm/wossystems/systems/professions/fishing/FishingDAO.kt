package me.hektortm.wossystems.systems.professions.fishing

import me.hektortm.wosCore.api.WosApi
import me.hektortm.wossystems.content.ApiSource
import me.hektortm.wossystems.content.ContentRegistry
import me.hektortm.wossystems.content.ContentStore
import me.hektortm.wossystems.content.Json
import me.hektortm.wossystems.systems.professions.fishing.model.FishingItem
import java.util.concurrent.ThreadLocalRandom
import java.util.logging.Logger

/**
 * Fishing loot definitions (`/v1/content/fishing`). A catch is picked
 * entirely from memory — the legacy DAO queried MySQL on every cast.
 */
class FishingDAO(registry: ContentRegistry, api: WosApi, log: Logger) {
    private val store: ContentStore<FishingItem> = registry.register(
        ContentStore(
            "fishing", "Fish",
            ApiSource.flat(
                api, "/v1/content/fishing", "id",
                { j ->
                    FishingItem(
                        Json.str(j, "id"),
                        Json.str(j, "citem_id"),
                        Json.str(j, "catch_interaction"),
                        parseRegions(Json.str(j, "regions")),
                        Json.str(j, "rarity"),
                    )
                },
                log,
            ),
        ),
    )

    /**
     * A random item of `rarity` that may be caught in `region`. Items
     * with no regions are eligible everywhere. `null` if none qualify.
     */
    fun getRandomItemByRarityAndRegion(rarity: String, region: String?): FishingItem? {
        val eligible = ArrayList<FishingItem>()
        for (item in store.all()) {
            if (!rarity.equals(item.rarity, ignoreCase = true)) continue
            val regions = item.regions
            if (regions.isEmpty() || regions.contains(region)) eligible.add(item)
        }
        return if (eligible.isEmpty()) null else eligible[ThreadLocalRandom.current().nextInt(eligible.size)]
    }

    private companion object {
        /** "a, b" / "\"a\",\"b\"" → [a, b]; blank → []. */
        fun parseRegions(raw: String?): List<String> {
            val out = ArrayList<String>()
            if (raw.isNullOrBlank()) return out
            for (r in raw.replace("\"", "").split(",")) {
                if (!r.isBlank()) out.add(r.trim())
            }
            return out
        }
    }
}
