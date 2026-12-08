package me.hektortm.wossystems.systems.citems

import com.google.gson.JsonObject

// Reading a citem's data (portal JSON) with defaults, for the builder and its parts.

/** The member as text; `def` when it is missing or null. */
internal fun JsonObject.stringOr(key: String, def: String): String =
    if (has(key) && !get(key).isJsonNull) get(key).asString else def

/** The member as a number; `def` when it is missing or no primitive. */
internal fun JsonObject.intOr(key: String, def: Int): Int =
    if (has(key) && get(key).isJsonPrimitive) get(key).asInt else def

internal fun JsonObject.floatOr(key: String, def: Float): Float =
    if (has(key) && get(key).isJsonPrimitive) get(key).asFloat else def

/** The member as a boolean; `def` when it is missing or no primitive. */
internal fun JsonObject.boolOr(key: String, def: Boolean): Boolean =
    if (has(key) && get(key).isJsonPrimitive) get(key).asBoolean else def
