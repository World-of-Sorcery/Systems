package me.hektortm.wossystems.systems.mail.model

import com.google.gson.JsonElement
import me.hektortm.wossystems.content.Json

/**
 * How a mail (or a mailbox button) looks: `kind` is material, citem, head (texture or player name) or model
 * (an item model of the resource pack), `id` names it.
 */
@JvmRecord
data class MailIcon(val kind: String, val id: String) {
    companion object {
        /** The icon in a JSON value, or null for null, a missing value or one without an id. */
        @JvmStatic
        fun of(e: JsonElement?): MailIcon? {
            if (e == null || !e.isJsonObject) return null
            val o = e.asJsonObject
            val id = Json.str(o, "id", "")
            return if (id.isBlank()) null else MailIcon(Json.str(o, "kind", "material"), id)
        }
    }
}
