package me.hektortm.wossystems.content

import com.google.gson.JsonArray
import com.google.gson.JsonElement
import com.google.gson.JsonObject
import com.google.gson.JsonParser

/** Null-safe field access for wos-api JSON (missing and JSON null are both "absent"). */
object Json {

    @JvmStatic
    fun field(o: JsonObject, name: String): JsonElement? {
        val e = o.get(name)
        return if (e == null || e.isJsonNull) null else e
    }

    /** String value; arrays/objects are returned as their JSON text (like a MySQL JSON column). */
    @JvmStatic
    fun str(o: JsonObject, name: String): String? {
        val e = field(o, name) ?: return null
        return if (e.isJsonPrimitive) e.asString else e.toString()
    }

    /**
     * [str], or `fallback` when absent. Generic so the result is non-null exactly when the
     * fallback is (Java sees `String str(JsonObject, String, String)`).
     */
    @JvmStatic
    @Suppress("UNCHECKED_CAST")
    fun <S : String?> str(o: JsonObject, name: String, fallback: S): S = (str(o, name) ?: fallback) as S

    @JvmStatic
    fun integer(o: JsonObject, name: String, fallback: Int): Int = field(o, name)?.asInt ?: fallback

    @JvmStatic
    fun lng(o: JsonObject, name: String, fallback: Long): Long = field(o, name)?.asLong ?: fallback

    @JvmStatic
    fun bool(o: JsonObject, name: String, fallback: Boolean): Boolean {
        val e = field(o, name) ?: return fallback
        if (e.asJsonPrimitive.isBoolean) return e.asBoolean
        return e.asInt != 0
    }

    /**
     * A list of strings from a JSON array — or, tolerantly, from a string that
     * itself contains a JSON array (legacy text columns).
     */
    @JvmStatic
    fun strings(o: JsonObject, name: String): MutableList<String> {
        val out = ArrayList<String>()
        var e = field(o, name) ?: return out
        if (e.isJsonPrimitive) {
            val s = e.asString.trim { it <= ' ' }
            if (s.isEmpty()) return out
            try {
                e = JsonParser.parseString(s)
            } catch (ex: Exception) {
                out.add(s)
                return out
            }
            if (!e.isJsonArray) {
                out.add(s)
                return out
            }
        }
        if (!e.isJsonArray) return out
        for (item in e.asJsonArray) {
            if (!item.isJsonNull) out.add(if (item.isJsonPrimitive) item.asString else item.toString())
        }
        return out
    }

    @JvmStatic
    fun array(o: JsonObject, name: String): JsonArray {
        val e = field(o, name)
        return if (e != null && e.isJsonArray) e.asJsonArray else JsonArray()
    }

    @JvmStatic
    fun `object`(o: JsonObject, name: String): JsonObject {
        val e = field(o, name)
        return if (e != null && e.isJsonObject) e.asJsonObject else JsonObject()
    }
}
