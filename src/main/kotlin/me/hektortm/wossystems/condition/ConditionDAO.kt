package me.hektortm.wossystems.condition

import com.google.gson.JsonArray
import com.google.gson.JsonObject
import me.hektortm.wosCore.api.ApiException
import me.hektortm.wosCore.api.WosApi
import me.hektortm.wossystems.content.ContentRegistry
import me.hektortm.wossystems.content.ContentStore
import me.hektortm.wossystems.content.Json
import java.util.Optional

/**
 * Conditions attached to content children (interaction actions/particles/holograms,
 * GUI slot configs, dialog answers, recipes), indexed by `"<type>:<type_id>"`.
 *
 * Checked on every tick for every active entity, so lookups are pure map reads.
 * All conditions are loaded at startup; afterwards the interaction, GUI and dialog
 * stores replace their own children's conditions whenever they reload (their API
 * trees embed them), and wos-api invalidates the parent on every condition edit.
 */
class ConditionDAO(registry: ContentRegistry, api: WosApi) {
    private val store: ContentStore<List<Condition>> = registry.register(
        ContentStore(
            "conditions", "Condition",
            object : ContentStore.Source<List<Condition>> {
                @Throws(ApiException::class)
                override fun loadAll(): Map<String, List<Condition>> = group(api.getJson("/v1/content/conditions").asJsonArray)

                @Throws(ApiException::class)
                override fun loadOne(id: String): Optional<List<Condition>> {
                    val parts = id.split(":", limit = 2) // "<type>:<type_id>"
                    if (parts.size < 2) return Optional.empty()
                    val list = group(api.getJson("/v1/content/conditions/" + parts[0] + "/" + parts[1]).asJsonArray)
                        .getOrDefault(id, listOf())
                    return if (list.isEmpty()) Optional.empty() else Optional.of(list)
                }
            },
        ),
    )

    /** Conditions for one child; empty if none. */
    fun getConditions(type: ConditionType, id: String?): List<Condition> = store.get(type.type + ":" + id) ?: listOf()

    /**
     * Replaces the conditions of every child of `parentId` for the given
     * condition types with those embedded in a freshly loaded parent tree.
     */
    fun replaceChildren(types: Set<String>, parentId: String, conditions: JsonArray) {
        store.replaceMatching({ key ->
            val colon = key.indexOf(':')
            colon > 0 && types.contains(key.substring(0, colon)) && key.substring(colon + 1).startsWith("$parentId:")
        }, group(conditions))
    }

    companion object {
        /** Groups API condition rows by "<type>:<type_id>". */
        @JvmStatic
        fun group(rows: JsonArray): Map<String, List<Condition>> {
            val out = HashMap<String, MutableList<Condition>>()
            for (el in rows) {
                val c = el.asJsonObject
                out.getOrPut(Json.str(c, "type") + ":" + Json.str(c, "type_id")) { ArrayList() }.add(toCondition(c))
            }
            return out
        }

        @JvmStatic
        fun toCondition(c: JsonObject): Condition = Condition(Json.str(c, "condition_key"), Json.str(c, "value"), Json.str(c, "parameter"))
    }
}
