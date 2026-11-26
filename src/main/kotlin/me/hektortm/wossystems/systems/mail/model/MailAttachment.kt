package me.hektortm.wossystems.systems.mail.model

import com.google.gson.JsonObject
import me.hektortm.wossystems.content.Json

/**
 * One item in a mail. `kind`: citem (a custom item id and an amount, built when claimed), material (a vanilla
 * material and an amount) or stack (an exact item: `data` is its serialised bytes in base64, `summary`
 * a plain description for the portal).
 */
@JvmRecord
data class MailAttachment(val kind: String, val id: String, val amount: Int, val data: String?, val summary: Summary?) {

    /** A stack described without Minecraft's format. `citem`: the custom item id, empty for a vanilla item. */
    @JvmRecord
    data class Summary(val material: String, val amount: Int, val name: String, val citem: String)

    fun toJson(): JsonObject {
        val o = JsonObject()
        o.addProperty("kind", kind)
        if (id.isNotEmpty()) o.addProperty("id", id)
        o.addProperty("amount", amount)
        if (data != null) o.addProperty("data", data)
        if (summary != null) {
            val s = JsonObject()
            s.addProperty("material", summary.material)
            s.addProperty("amount", summary.amount)
            s.addProperty("name", summary.name)
            s.addProperty("citem", summary.citem)
            o.add("summary", s)
        }
        return o
    }

    companion object {
        @JvmStatic
        fun stack(data: String, summary: Summary): MailAttachment = MailAttachment("stack", "", summary.amount, data, summary)

        @JvmStatic
        fun of(o: JsonObject): MailAttachment {
            var summary: Summary? = null
            if (o.has("summary") && o.get("summary").isJsonObject) {
                val s = o.getAsJsonObject("summary")
                summary = Summary(Json.str(s, "material", ""), Json.integer(s, "amount", 1), Json.str(s, "name", ""), Json.str(s, "citem", ""))
            }
            return MailAttachment(Json.str(o, "kind", ""), Json.str(o, "id", ""), Json.integer(o, "amount", 1), Json.str(o, "data"), summary)
        }
    }
}
