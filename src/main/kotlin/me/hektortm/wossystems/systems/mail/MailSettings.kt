package me.hektortm.wossystems.systems.mail

import com.google.gson.JsonObject
import com.google.gson.JsonParser
import me.hektortm.wossystems.content.Json
import me.hektortm.wossystems.systems.mail.model.MailIcon

/**
 * The mailbox's look, from the settings JSON the portal's Appearance page saves (`GET /v1/content/mail`).
 * Reading never fails: anything missing or unreadable gets its default; rows are kept to 3–6 and slots outside the
 * chest are dropped. The portal's `modules/mail/settings.ts` reads and writes the same keys.
 */
@JvmRecord
data class MailSettings(val box: Box, val letter: Letter, val general: General) {

    /** A button of the mailbox: where, how it looks (null: the default item), its name. */
    @JvmRecord
    data class Button(val slot: Int, val item: MailIcon?, val label: String)

    /**
     * The mailbox chest. `mailSlots`: where mails show, in order (newest first); `buttons`: prev, next,
     * claim_all, delete_read, close; `background`: a resource pack glyph id, empty for none.
     */
    @JvmRecord
    data class Box(
        val title: String,
        val rows: Int,
        val mailSlots: List<Int>,
        val filler: MailIcon?,
        val buttons: Map<String, Button>,
        val background: String,
        val colours: Map<String, String>,
    )

    /** The letter (a dialog): which lines show, button names, the default icons of mail without its own. */
    @JvmRecord
    data class Letter(
        val showSender: Boolean,
        val showDate: Boolean,
        val showItems: Boolean,
        val labels: Map<String, String>,
        val unreadIcon: MailIcon?,
        val openedIcon: MailIcon?,
    )

    @JvmRecord
    data class General(val timezone: String, val dateFormat: String)

    companion object {
        @JvmField
        val BUTTONS = arrayOf("prev", "claim_all", "close", "delete_read", "next")

        /** Where each button sits in the last row by default (0 = its first slot). */
        private val BUTTON_OFFSETS = intArrayOf(0, 3, 4, 5, 8)
        private val BUTTON_LABELS = mapOf(
            "prev" to "Previous page", "next" to "Next page", "claim_all" to "Claim all", "delete_read" to "Delete read mail", "close" to "Close",
        )
        private val COLOURS = mapOf(
            "unclaimed" to "&a", "claimed" to "&7", "new" to "&e", "read" to "&7", "sender" to "&f", "date" to "&7",
        )
        private val LABELS = mapOf("claim" to "Claim", "delete" to "Delete", "back" to "Back")

        @JvmStatic
        fun parse(json: String?): MailSettings {
            val root = `object`(json)
            return MailSettings(box(Json.`object`(root, "box")), letter(Json.`object`(root, "letter")), general(Json.`object`(root, "general")))
        }

        private fun `object`(json: String?): JsonObject {
            if (json.isNullOrBlank()) return JsonObject()
            return try {
                val e = JsonParser.parseString(json)
                if (e.isJsonObject) e.asJsonObject else JsonObject()
            } catch (e: RuntimeException) {
                JsonObject()
            }
        }

        private fun integer(o: JsonObject, name: String, fallback: Int): Int =
            try {
                Json.integer(o, name, fallback)
            } catch (e: RuntimeException) {
                fallback
            }

        private fun box(o: JsonObject): Box {
            val rows = maxOf(3, minOf(6, integer(o, "rows", 6)))
            val size = rows * 9
            val lastRow = (rows - 1) * 9
            val slots = ArrayList<Int>()
            if (o.has("mail_slots") && o.get("mail_slots").isJsonArray) {
                for (e in o.getAsJsonArray("mail_slots")) {
                    val slot = if (e.isJsonPrimitive && e.asJsonPrimitive.isNumber) e.asInt else -1
                    if (slot in 0 until size && !slots.contains(slot)) slots.add(slot)
                }
            } else {
                for (i in 0 until lastRow) slots.add(i)
            }
            val given = Json.`object`(o, "buttons")
            val buttons = LinkedHashMap<String, Button>()
            for ((i, name) in BUTTONS.withIndex()) {
                val b = Json.`object`(given, name)
                val slot = integer(b, "slot", lastRow + BUTTON_OFFSETS[i])
                if (slot < 0 || slot >= size) continue
                buttons[name] = Button(slot, MailIcon.of(Json.field(b, "item")), Json.str(b, "label", BUTTON_LABELS.getValue(name)))
            }
            return Box(
                Json.str(o, "title", "Mailbox"), rows, java.util.List.copyOf(slots), MailIcon.of(Json.field(o, "filler")), buttons,
                Json.str(o, "background", ""), withDefaults(Json.`object`(o, "colours"), COLOURS),
            )
        }

        private fun withDefaults(given: JsonObject, defaults: Map<String, String>): Map<String, String> {
            val out = LinkedHashMap(defaults)
            for (key in defaults.keys) {
                val v = Json.str(given, key)
                if (!v.isNullOrBlank()) out[key] = v
            }
            return out
        }

        private fun letter(o: JsonObject): Letter =
            Letter(
                bool(o, "show_sender"), bool(o, "show_date"), bool(o, "show_items"),
                withDefaults(Json.`object`(o, "labels"), LABELS),
                MailIcon.of(Json.field(o, "unread_icon")), MailIcon.of(Json.field(o, "opened_icon")),
            )

        private fun bool(o: JsonObject, name: String): Boolean =
            try {
                Json.bool(o, name, true)
            } catch (e: RuntimeException) {
                true
            }

        private fun general(o: JsonObject): General {
            val tz = Json.str(o, "timezone", "")
            val format = Json.str(o, "date_format", "")
            return General(tz.ifBlank { "Europe/Berlin" }, format.ifBlank { "dd.MM.yyyy HH:mm" })
        }
    }
}
