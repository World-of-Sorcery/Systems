package me.hektortm.wossystems.systems.citems

import com.google.gson.JsonObject
import org.bukkit.inventory.ItemStack
import org.bukkit.inventory.meta.ItemMeta
import org.bukkit.persistence.PersistentDataType

/**
 * A custom item's tags ([Keys], kept in its persistent data): written once when the item is
 * built ([apply]), read on every click, drop, wear and inventory move ([isSet], [text]).
 *
 * Reads go through Paper's read-only view of the item's data, so a check on an item that is
 * no custom item (or has no tag) costs no copy of its `ItemMeta`.
 */
object CitemTags {

    /** Whether the boolean tag `key` is set to true on the item. */
    fun isSet(item: ItemStack?, key: Keys): Boolean =
        item != null && item.hasItemMeta() && true == item.persistentDataContainer.get(key.get(), PersistentDataType.BOOLEAN)

    /** The text tag `key` of the item, or null. */
    fun text(item: ItemStack?, key: Keys): String? =
        if (item == null || !item.hasItemMeta()) null else item.persistentDataContainer.get(key.get(), PersistentDataType.STRING)

    /**
     * Writes the tags of the citem `id` from its data: the id, the update id, the wand flag and
     * magic component, the flags (placeable, bright, unstashable, unplaceable, unwearable, frozen,
     * undroppable, unusable) and the click / placed interactions.
     */
    fun apply(meta: ItemMeta, id: String, data: JsonObject) {
        val pdc = meta.persistentDataContainer
        pdc.set(Keys.ID.get(), PersistentDataType.STRING, id)

        // An item that was only created (never saved from its editor) has no update id yet.
        pdc.set(Keys.UUUID.get(), PersistentDataType.STRING, data.stringOr("update_uuid", "").trim { it <= ' ' })
        // Magic: the wand flag and the magic component, kept on the item for the engine.
        if (CitemRules.isWand(data)) pdc.set(Keys.WAND.get(), PersistentDataType.BOOLEAN, true)
        val magic = CitemRules.magicComponent(data)
        if (magic != null) pdc.set(Keys.MAGIC.get(), PersistentDataType.STRING, magic)
        // Values: their settings, read from the cached item (CitemDAO.valueDefs); the numbers are per copy.
        val values = CitemValues.defs(data)
        if (values.isNotEmpty()) pdc.set(Keys.VALUE_DEFS.get(), PersistentDataType.STRING, CitemValues.writeDefs(values))

        if (data.has("flags") && data.get("flags").isJsonObject) {
            val flags = data.getAsJsonObject("flags")
            val placeable = if (flags.has("placeable") && !flags.get("placeable").isJsonNull) {
                CitemRules.placeable(flags.get("placeable").asString)
            } else {
                CitemRules.PLACE_NONE
            }
            pdc.set(Keys.PLACEABLE.get(), PersistentDataType.INTEGER, placeable)

            for ((flag, key) in listOf(
                "unstashable" to Keys.UNSTASHABLE, "unplaceable" to Keys.UNPLACEABLE,
                "unwearable" to Keys.UNWEARABLE, "frozen" to Keys.FROZEN, "bright" to Keys.BRIGHT,
            )) {
                if (flags.boolOr(flag, false)) pdc.set(key.get(), PersistentDataType.BOOLEAN, true)
            }
            // These two are written as given, also when false.
            for ((flag, key) in listOf("undroppable" to Keys.UNDROPPABLE, "unusable" to Keys.UNUSABLE)) {
                if (flags.has(flag) && !flags.get(flag).isJsonNull) {
                    pdc.set(key.get(), PersistentDataType.BOOLEAN, flags.get(flag).asBoolean)
                }
            }
        }

        // ── Click interactions ────────────────────────────────────────────────
        for ((field, key) in listOf("action-left" to Keys.LEFT_ACTION, "action-right" to Keys.RIGHT_ACTION, "action-placed" to Keys.PLACED_ACTION)) {
            if (data.has(field) && !data.get(field).isJsonNull) {
                pdc.set(key.get(), PersistentDataType.STRING, data.get(field).asString)
            }
        }
    }
}
