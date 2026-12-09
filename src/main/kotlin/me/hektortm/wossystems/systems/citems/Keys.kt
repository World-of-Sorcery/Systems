package me.hektortm.wossystems.systems.citems

import me.hektortm.wossystems.WoSSystems
import org.bukkit.NamespacedKey
import org.bukkit.plugin.java.JavaPlugin

enum class Keys(private val keyName: String) {

    ID("id"),
    UNUSABLE("unusable"),
    UNPLACEABLE("unplaceable"),
    UNDROPPABLE("undroppable"),
    UNWEARABLE("unwearable"),
    UNSTASHABLE("unstashable"),
    /** The frozen flag: the values of the item's placeholders are saved on it when a player gets it. */
    FROZEN("frozen"),
    /** A frozen item's saved placeholder values (JSON: token → value, see [FrozenValues]). */
    FROZEN_VALUES("frozen_values"),
    /** A copy's own numbers of its citem's values (JSON: name → number, see [CitemValues]); none until one changes. */
    VALUES("values"),
    /** The citem's value settings as set up in the portal (JSON array, see [CitemValues.writeDefs]). */
    VALUE_DEFS("value_defs"),
    LEFT_ACTION("action-left"),
    PLACED_ACTION("action-placed"),
    RIGHT_ACTION("action-right"),
    PLACEABLE("placeable"),
    /** Placed as a decoration, it is lit at full light (15) instead of the light where it stands (request #23). */
    BRIGHT("bright"),
    UUUID("update_uuid"),
    /** The citem marked as the wand (magic spec §6.2). */
    WAND("wand"),
    /** A given wand's owner (UUID text); a wand held by anyone else is removed. */
    WAND_OWNER("wand_owner"),
    /** A custom item's magic component (JSON: slot and attributes, spec §6.3). */
    MAGIC("magic");

    private var key: NamespacedKey? = null

    fun get(): NamespacedKey {
        if (key == null) {
            key = NamespacedKey(JavaPlugin.getPlugin(WoSSystems::class.java), keyName)
        }
        return key!!
    }
}
