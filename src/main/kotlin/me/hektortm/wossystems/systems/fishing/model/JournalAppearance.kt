package me.hektortm.wossystems.systems.fishing.model

import com.google.gson.JsonElement
import com.google.gson.JsonObject
import me.hektortm.wossystems.content.Json

/** One item in the journal GUI (filler, button, empty tile). */
data class JournalIcon(
    /** `material` (Minecraft material name) or `citem` (custom item id). */
    val kind: String = "material",
    val id: String = "",
)

/** One button or header tile in the journal chest. `slot == -1` hides it. */
data class JournalButton(
    val slot: Int,
    val item: JournalIcon? = null,
    val label: String = "",
)

/**
 * How `/fishing journal` looks and lays out its slots, from `settings.journal`.
 * Matches `api/internal/content/fishing_settings.go` and `AdminPortal/src/modules/fishing/journal.ts`.
 */
data class JournalAppearance(
    val title: String = "",
    val categoryTitle: String = "",
    val rows: Int = 6,
    val contentSlots: List<Int> = defaultContentSlots(6),
    val background: String = "",
    val categoryBackground: String = "",
    val filler: JournalIcon? = null,
    val emptyItem: JournalIcon? = null,
    val unknownItem: JournalIcon? = null,
    val unknownLabel: String = "",
    val buttons: Map<String, JournalButton> = defaultButtons(6),
    val centerSmallLists: Boolean = true,
    val showSummary: Boolean = true,
    val loreDividers: Boolean = true,
    val showUncaught: Boolean = true,
) {
    fun button(name: String): JournalButton? = buttons[name]

    companion object {
        val BUTTON_KEYS = listOf("summary", "prev", "home", "back", "page", "close", "next")

        fun defaultContentSlots(rows: Int): List<Int> {
            val clamped = rows.coerceIn(3, 6)
            return (9 until (clamped - 1) * 9).toList()
        }

        fun defaultButtons(rows: Int): Map<String, JournalButton> {
            val clamped = rows.coerceIn(3, 6)
            val last = (clamped - 1) * 9
            return linkedMapOf(
                "summary" to JournalButton(4),
                "prev" to JournalButton(last + 0),
                "home" to JournalButton(last + 2),
                "back" to JournalButton(last + 3),
                "page" to JournalButton(last + 4),
                "close" to JournalButton(last + 6),
                "next" to JournalButton(last + 8),
            )
        }

        fun parse(o: JsonObject?): JournalAppearance {
            if (o == null) return JournalAppearance()
            val rows = intOf(o, "rows", 6).coerceIn(3, 6)
            val size = rows * 9
            val rawSlots = Json.field(o, "content_slots")
            val contentSlots = if (rawSlots != null && rawSlots.isJsonArray) {
                rawSlots.asJsonArray.mapNotNull { e ->
                    if (e.isJsonPrimitive && e.asJsonPrimitive.isNumber) e.asInt.takeIf { it in 0 until size } else null
                }.distinct().ifEmpty { defaultContentSlots(rows) }
            } else {
                defaultContentSlots(rows)
            }
            val defaults = defaultButtons(rows)
            val rawButtons = Json.field(o, "buttons")?.takeIf { it.isJsonObject }?.asJsonObject
            val buttons = LinkedHashMap<String, JournalButton>(BUTTON_KEYS.size)
            for (key in BUTTON_KEYS) {
                val def = defaults.getValue(key)
                val b = rawButtons?.let { Json.field(it, key) }?.takeIf { it.isJsonObject }?.asJsonObject
                if (b == null) {
                    buttons[key] = def
                } else {
                    val slot = intOf(b, "slot", def.slot)
                    val safeSlot = if (slot == -1 || slot in 0 until size) slot else def.slot
                    buttons[key] = JournalButton(safeSlot, iconOf(Json.field(b, "item")), Json.str(b, "label", "").trim())
                }
            }
            return JournalAppearance(
                title = Json.str(o, "title", "").trim(),
                categoryTitle = Json.str(o, "category_title", "").trim(),
                rows = rows,
                contentSlots = contentSlots,
                background = Json.str(o, "background", "").trim(),
                categoryBackground = Json.str(o, "category_background", "").trim(),
                filler = iconOf(Json.field(o, "filler")),
                emptyItem = iconOf(Json.field(o, "empty_item")),
                unknownItem = iconOf(Json.field(o, "unknown_item")),
                unknownLabel = Json.str(o, "unknown_label", "").trim(),
                buttons = buttons,
                centerSmallLists = boolOf(o, "center_small_lists", true),
                showSummary = boolOf(o, "show_summary", true),
                loreDividers = boolOf(o, "lore_dividers", true),
                showUncaught = boolOf(o, "show_uncaught", true),
            )
        }

        private fun iconOf(el: JsonElement?): JournalIcon? {
            if (el == null || !el.isJsonObject) return null
            val o = el.asJsonObject
            val id = Json.str(o, "id", "").trim()
            if (id.isEmpty()) return null
            val kind = if (Json.str(o, "kind", "").trim().equals("citem", ignoreCase = true)) "citem" else "material"
            return JournalIcon(kind, id)
        }

        private fun intOf(o: JsonObject, name: String, fallback: Int): Int =
            try {
                Json.integer(o, name, fallback)
            } catch (_: RuntimeException) {
                fallback
            }

        private fun boolOf(o: JsonObject, name: String, fallback: Boolean): Boolean =
            Json.field(o, name)?.let { if (it.isJsonPrimitive && it.asJsonPrimitive.isBoolean) it.asBoolean else null } ?: fallback
    }
}
