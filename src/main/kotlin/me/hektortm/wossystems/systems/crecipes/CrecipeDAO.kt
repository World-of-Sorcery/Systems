package me.hektortm.wossystems.systems.crecipes

import com.google.gson.JsonElement
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import me.hektortm.wosCore.api.WosApi
import me.hektortm.wossystems.condition.ConditionDAO
import me.hektortm.wossystems.content.ApiSource
import me.hektortm.wossystems.content.ContentRegistry
import me.hektortm.wossystems.content.ContentStore
import me.hektortm.wossystems.content.Json
import me.hektortm.wossystems.systems.crecipes.model.Crecipe
import java.util.logging.Logger

/**
 * Custom recipes: the definitions (slots, result, commands and conditions)
 * come from wos-api (`/v1/content/crecipes/{id}`) and are reloaded one by
 * one when the portal changes them.
 */
class CrecipeDAO(content: ContentRegistry, api: WosApi, private val conditions: ConditionDAO, log: Logger) {
    private val store: ContentStore<Crecipe> =
        content.register(ContentStore("crecipes", "Custom recipe", ApiSource.tree(api, "/v1/content/crecipes", { map(it) }, log)))

    fun getCrecipe(id: String?): Crecipe? = store.get(id)

    /** Every recipe, as loaded (complete or not). */
    fun all(): Collection<Crecipe> = store.all()

    /** Runs `listener` after every load and reload (on the thread that loaded). */
    fun onChange(listener: Runnable) {
        store.onChange { listener.run() }
    }

    // ── tree → model ───────────────────────────────────────────────────────────

    private fun map(tree: JsonObject): Crecipe {
        val id = Json.str(tree, "id")
        val settings = `object`(Json.str(tree, "settings"))
        val recipe = Crecipe(
            id, Json.str(tree, "type", Crecipe.SHAPED), slots(Json.str(tree, "ingredients")),
            Crecipe.Item(Json.str(tree, "result_kind", "citem"), Json.str(tree, "result_id", "").trim { it <= ' ' }),
            maxOf(1, minOf(Json.integer(tree, "result_amount", 1), 64)),
            Json.str(tree, "category", "misc"), Json.str(tree, "matchtype", "all"),
            Json.strings(tree, "commands"), cooking(settings), Json.bool(settings, "keep_base", false),
        )
        conditions.replaceChildren(CONDITION_TYPES, id!!, Json.array(tree, "conditions"))
        return recipe
    }

    companion object {
        private val CONDITION_TYPES = setOf("recipe")

        /** The slots as stored: a JSON list of `{"items": [{"kind", "id"}]}`. Anything else reads as no slots. */
        @JvmStatic
        fun slots(json: String?): List<Crecipe.Slot> {
            val out = ArrayList<Crecipe.Slot>()
            val parsed = parse(json)
            if (parsed == null || !parsed.isJsonArray) return out
            for (el in parsed.asJsonArray) {
                val items = ArrayList<Crecipe.Item>()
                if (el.isJsonObject) {
                    for (item in Json.array(el.asJsonObject, "items")) {
                        if (!item.isJsonObject) continue
                        val itemId = Json.str(item.asJsonObject, "id", "").trim { it <= ' ' }
                        if (itemId.isNotEmpty()) items.add(Crecipe.Item(Json.str(item.asJsonObject, "kind", "item"), itemId))
                    }
                }
                out.add(Crecipe.Slot.of(items))
            }
            return out
        }

        @JvmStatic
        fun cooking(settings: JsonObject): Crecipe.Cooking {
            val stations = Json.array(settings, "stations").filter { it.isJsonPrimitive }.map { it.asString }
            return Crecipe.Cooking(
                stations, maxOf(0.0, number(settings, "experience", 0.0)).toFloat(),
                CrecipeRules.ticks(number(settings, "cook_time", 10.0)),
            )
        }

        private fun number(o: JsonObject, name: String, fallback: Double): Double {
            val e = Json.field(o, name)
            return try {
                if (e != null && e.isJsonPrimitive) e.asDouble else fallback
            } catch (ex: NumberFormatException) {
                fallback
            }
        }

        @JvmStatic
        fun `object`(json: String?): JsonObject {
            val parsed = parse(json)
            return if (parsed != null && parsed.isJsonObject) parsed.asJsonObject else JsonObject()
        }

        private fun parse(json: String?): JsonElement? {
            if (json.isNullOrBlank()) return null
            return try {
                JsonParser.parseString(json)
            } catch (e: Exception) {
                null
            }
        }
    }
}
