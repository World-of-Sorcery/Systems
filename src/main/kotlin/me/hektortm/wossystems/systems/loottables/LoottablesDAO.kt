package me.hektortm.wossystems.systems.loottables

import com.google.gson.JsonObject
import me.hektortm.wosCore.api.WosApi
import me.hektortm.wossystems.content.ApiSource
import me.hektortm.wossystems.content.ContentRegistry
import me.hektortm.wossystems.content.ContentStore
import me.hektortm.wossystems.content.Json
import me.hektortm.wossystems.systems.loottables.model.Loottable
import me.hektortm.wossystems.systems.loottables.model.LoottableItem
import me.hektortm.wossystems.systems.loottables.model.LoottableItemType
import java.util.Locale
import java.util.logging.Logger

/**
 * Loot tables and their weighted items (`/v1/content/loottables/{id}`).
 * An item resolves to a GUI, interaction, dialog, citem, or command.
 */
class LoottablesDAO(registry: ContentRegistry, api: WosApi, log: Logger) {
    private val store: ContentStore<Loottable> =
        registry.register(ContentStore("loottables", "Loottable", ApiSource.tree(api, "/v1/content/loottables", { map(it) }, log)))

    /** Number of items awarded per roll; 0 if the table is unknown. */
    fun getAmount(id: String?): Int = store.get(id)?.amount ?: 0

    /** Display name (falls back to the id); `null` if the table is unknown. */
    fun getName(id: String?): String? = store.get(id)?.name

    /** The loot table with its items, or `null` if unknown or empty (legacy contract). */
    fun getLoottable(id: String?): Loottable? {
        val lt = store.get(id)
        return if (lt == null || lt.items.isEmpty()) null else lt
    }

    private companion object {
        fun map(j: JsonObject): Loottable {
            val id = Json.str(j, "id")
            val items = Json.array(j, "items").map { el ->
                val it = el.asJsonObject
                val type = parseItemType(Json.str(it, "type"))
                    ?: throw IllegalArgumentException("invalid loot item type '" + Json.str(it, "type") + "'")
                LoottableItem(Json.integer(it, "weight", 0), type, Json.str(it, "value"), Json.integer(it, "parameter", 0))
            }
            val name = Json.str(j, "name")
            return Loottable(id, Json.integer(j, "amount", 0), name ?: id, items)
        }

        fun parseItemType(itemType: String?): LoottableItemType? =
            when (itemType?.trim { it <= ' ' }?.lowercase(Locale.ROOT)) {
                "gui" -> LoottableItemType.GUI
                "interaction" -> LoottableItemType.INTERACTION
                "dialog" -> LoottableItemType.DIALOG
                "citem" -> LoottableItemType.CITEM
                "command" -> LoottableItemType.COMMAND
                "message" -> LoottableItemType.MESSAGE
                "drop" -> LoottableItemType.DROP
                else -> null
            }
    }
}
