package me.hektortm.wossystems.systems.magic.model

import com.google.gson.JsonObject
import me.hektortm.wossystems.content.Json

/**
 * A wand skin (`GET /v1/content/wandskins`): replaces the wand's item model; with
 * `tint` the player's wand colour is applied. Owning it is the unlockable it names
 * (none: every wand owner may pick it).
 */
@JvmRecord
data class WandSkin(val id: String, val name: String, val itemModel: String, val tint: Boolean, val unlockable: String?) {

    /** The name players see; the id when it has none. */
    fun displayName(): String = name.ifBlank { id }

    companion object {
        @JvmStatic
        fun parse(o: JsonObject): WandSkin {
            val unlockable = Json.str(o, "unlockable")
            return WandSkin(Json.str(o, "id", ""), Json.str(o, "name", ""), Json.str(o, "item_model", ""),
                Json.bool(o, "tint", true), if (unlockable.isNullOrBlank()) null else unlockable)
        }
    }
}
