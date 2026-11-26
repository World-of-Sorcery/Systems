package me.hektortm.wossystems.systems.cscreens

import com.google.gson.JsonArray
import com.google.gson.JsonObject
import me.hektortm.wosCore.api.WosApi
import me.hektortm.wossystems.condition.ConditionDAO
import me.hektortm.wossystems.content.ApiSource
import me.hektortm.wossystems.content.ContentRegistry
import me.hektortm.wossystems.content.ContentStore
import me.hektortm.wossystems.content.Json
import me.hektortm.wossystems.systems.cscreens.model.Cscreen
import java.util.logging.Logger

/**
 * Custom screens: the definitions (settings, body, inputs, buttons and their
 * conditions) come from wos-api (`/v1/content/cscreens/{id}`) and are
 * reloaded one by one when the portal changes them.
 */
class CscreenDAO(content: ContentRegistry, api: WosApi, private val conditions: ConditionDAO, log: Logger) {
    private val store: ContentStore<Cscreen> =
        content.register(ContentStore("cscreens", "Custom screen", ApiSource.tree(api, "/v1/content/cscreens", { map(it) }, log)))

    fun getCscreen(id: String?): Cscreen? = store.get(id)

    fun exists(id: String?): Boolean = store.exists(id)

    // ── tree → model ───────────────────────────────────────────────────────────

    private fun map(tree: JsonObject): Cscreen {
        val id = Json.str(tree, "id")
        val childConditions = JsonArray()
        val screen = Cscreen(
            id, Json.str(tree, "title", ""), Json.str(tree, "type", "notice"),
            CscreenSettings.screen(Json.str(tree, "settings")),
            elements(tree, "body", { CscreenSettings.body(it) }, childConditions),
            elements(tree, "inputs", { CscreenSettings.input(it) }, childConditions),
            elements(tree, "buttons", { CscreenSettings.button(it) }, childConditions),
        )
        conditions.replaceChildren(CONDITION_TYPES, id!!, childConditions)
        return screen
    }

    private companion object {
        val CONDITION_TYPES = setOf("cscreen", "cscreen_click")

        fun <T> elements(tree: JsonObject, list: String, settings: (String?) -> T, conditions: JsonArray): List<Cscreen.Element<T>> =
            Json.array(tree, list).map { el ->
                val e = el.asJsonObject
                conditions.addAll(Json.array(e, "conditions"))
                conditions.addAll(Json.array(e, "click_conditions")) // buttons only
                Cscreen.Element(Json.integer(e, "element_id", 0), Json.str(e, "matchtype", "all"), settings(Json.str(e, "settings")))
            }
    }
}
