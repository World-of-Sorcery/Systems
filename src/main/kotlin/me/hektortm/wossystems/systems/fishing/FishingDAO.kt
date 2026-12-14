package me.hektortm.wossystems.systems.fishing

import com.google.gson.JsonElement
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import me.hektortm.wosCore.api.ApiException
import me.hektortm.wosCore.api.WosApi
import me.hektortm.wossystems.condition.Condition
import me.hektortm.wossystems.condition.ConditionDAO
import me.hektortm.wossystems.condition.ConditionType
import me.hektortm.wossystems.content.ApiSource
import me.hektortm.wossystems.content.ContentRegistry
import me.hektortm.wossystems.content.ContentStore
import me.hektortm.wossystems.content.Json
import me.hektortm.wossystems.systems.fishing.model.FishHints
import me.hektortm.wossystems.systems.fishing.model.FishingItem
import me.hektortm.wossystems.systems.fishing.model.FishingSettings
import me.hektortm.wossystems.systems.fishing.model.HintKind
import me.hektortm.wossystems.systems.fishing.model.Rarity
import java.util.Optional
import java.util.logging.Logger

/**
 * Fishing: the catches (`/v1/content/fishing/{id}`, a tree with the catch's conditions, reloaded one by one) and
 * the one settings entry (`/v1/content/fishing-settings`, reloaded on the key `fishing_settings`). A cast is
 * decided entirely from memory.
 */
class FishingDAO(registry: ContentRegistry, api: WosApi, private val conditions: ConditionDAO, log: Logger) {
    private val store: ContentStore<FishingItem> = registry.register(
        ContentStore("fishing", "Fish", ApiSource.tree(api, "/v1/content/fishing", { map(it) }, log)),
    )

    private val settingsStore: ContentStore<FishingSettings> =
        registry.register(ContentStore("fishing_settings", "Fishing settings", SettingsSource(api)))

    /** Every catch, as loaded. */
    fun all(): Collection<FishingItem> = store.all()

    fun get(id: String?): FishingItem? = store.get(id)

    /** The settings; the defaults until they are loaded (or when the API has no row). */
    fun settings(): FishingSettings = settingsStore.get(SETTINGS_ID) ?: FishingSettings.defaults()

    /** The catch's conditions (empty for none). */
    fun conditions(id: String): List<Condition> = conditions.getConditions(ConditionType.FISHING, "$id:$CONDITION_SUFFIX")

    /** Unlock conditions for one uncaught journal hint on this catch (empty = always unlocked when enabled). */
    fun hintConditions(id: String, kind: HintKind): List<Condition> =
        conditions.getConditions(ConditionType.FISHING, "$id:hint:${kind.key}")

    /** Runs `listener` after every load and reload of the catches (on the thread that loaded). */
    fun onChange(listener: Runnable) {
        store.onChange { listener.run() }
    }

    private fun map(tree: JsonObject): FishingItem {
        val item = mapItem(tree)
        conditions.replaceChildren(CONDITION_TYPES, item.id!!, Json.array(tree, "conditions"))
        return item
    }

    private class SettingsSource(private val api: WosApi) : ContentStore.Source<FishingSettings> {
        override fun loadAll(): Map<String, FishingSettings> {
            val settings = try {
                val json = api.getJson("/v1/content/fishing-settings")
                if (json != null && json.isJsonObject) Json.`object`(json.asJsonObject, "settings") else JsonObject()
            } catch (e: ApiException) {
                if (!e.isNotFound) throw e
                JsonObject() // no row: the defaults
            }
            return mapOf(SETTINGS_ID to FishingSettings.parse(settings))
        }

        override fun loadOne(id: String): Optional<FishingSettings> = Optional.ofNullable(loadAll()[SETTINGS_ID])
    }

    companion object {
        /** The id the settings are cached under (also what the API's invalidation sends). */
        const val SETTINGS_ID = "fishing_settings"

        private const val CONDITION_SUFFIX = "catch"
        private val CONDITION_TYPES = setOf("fishing")

        /**
         * One catch from the API's tree. `commands` is a TEXT column holding a JSON list; `"null"`, a plain word or an
         * object read as no commands. A weight below 1 is raised to 1; a size range counts only when both ends are
         * set and `0 < min <= max`.
         */
        fun mapItem(tree: JsonObject): FishingItem {
            val sizeMin = number(tree, "size_min")
            val sizeMax = number(tree, "size_max")
            val sized = sizeMin != null && sizeMax != null && sizeMin > 0 && sizeMax >= sizeMin
            val amountMin = maxOf(1, Json.integer(tree, "amount_min", 1))
            return FishingItem(
                Json.str(tree, "id"),
                Json.str(tree, "citem_id", "").trim(),
                Rarity.of(Json.str(tree, "rarity")),
                maxOf(1, Json.integer(tree, "weight", 1)),
                amountMin,
                maxOf(amountMin, Json.integer(tree, "amount_max", amountMin)),
                list(tree, "regions").map { it.trim() }.filter { it.isNotEmpty() },
                Json.str(tree, "matchtype", "all").trim().ifEmpty { "all" },
                list(tree, "commands"),
                if (sized) sizeMin else null,
                if (sized) sizeMax else null,
                maxOf(0, Json.integer(tree, "xp", 0)),
                maxOf(0, Json.integer(tree, "min_level", 0)),
                Json.str(tree, "category", "").trim().lowercase(),
                FishHints.parse(Json.field(tree, "hints")),
            )
        }

        private fun number(o: JsonObject, name: String): Double? {
            val e = Json.field(o, name)
            return try {
                if (e != null && e.isJsonPrimitive) e.asDouble else null
            } catch (ex: NumberFormatException) {
                null
            }
        }

        /** A list of strings from a JSON array, or from a text that holds one; anything else is empty. */
        private fun list(o: JsonObject, name: String): List<String> {
            var e: JsonElement = Json.field(o, name) ?: return emptyList()
            if (e.isJsonPrimitive) {
                val text = e.asString.trim()
                if (text.isEmpty()) return emptyList()
                e = try {
                    JsonParser.parseString(text)
                } catch (ex: Exception) {
                    return emptyList()
                }
            }
            if (!e.isJsonArray) return emptyList()
            return e.asJsonArray.filter { it.isJsonPrimitive }.map { it.asString }
        }
    }
}
