package me.hektortm.wossystems.systems.magic

import me.hektortm.wossystems.WoSSystems
import me.hektortm.wossystems.database.DAOHub
import me.hektortm.wossystems.systems.citems.Keys
import me.hektortm.wossystems.systems.magic.model.WandSkin
import org.bukkit.Color
import org.bukkit.NamespacedKey
import org.bukkit.entity.Player
import org.bukkit.inventory.ItemStack
import org.bukkit.persistence.PersistentDataType
import java.util.Locale
import java.util.Random

/**
 * The wand (magic spec §6): one per player, drawn from their wand record. The item is the
 * citem marked `wand`, personalised, with the owned skin's model and the colour as
 * `custom_model_data` colour 0 (tint source `minecraft:custom_model_data`),
 * marked with its owner and made undroppable / unstashable (the existing listeners keep
 * it in the inventory; [WandListener] does the rest).
 */
class WandService internal constructor(private val plugin: WoSSystems, private val hub: DAOHub, private val magic: MagicSystem) {

    private val random = Random()

    /** Whether the item is a given wand (any owner). */
    fun isWand(item: ItemStack?): Boolean = owner(item) != null

    /** Whether the item is this player's own wand. */
    fun isOwnWand(item: ItemStack?, p: Player): Boolean = p.uniqueId.toString() == owner(item)

    /** A wand citem item without an owner (handed out by /cgive …): not a valid wand. */
    fun isUnboundWandCitem(item: ItemStack?): Boolean {
        if (item == null || !item.hasItemMeta()) return false
        val pdc = item.persistentDataContainer
        return pdc.has(Keys.WAND.get(), PersistentDataType.BOOLEAN) && !pdc.has(Keys.WAND_OWNER.get(), PersistentDataType.STRING)
    }

    fun ownsSkin(p: Player, skin: WandSkin): Boolean {
        val u = skin.unlockable ?: return true
        return hub.unlockableDAO.getPlayerUnlockable(p, u) || hub.unlockableDAO.getPlayerTempUnlockable(p, u)
    }

    /** The wand item for the player's record; null without a record or without a wand citem. */
    fun build(p: Player): ItemStack? {
        val w = magic.players.data(p)?.wand ?: return null
        val citemId = hub.citemDAO.wandId() ?: return null
        val base = hub.citemDAO.getCitem(citemId) ?: return null
        val item = plugin.citemManager.personalize(base.clone(), p)
        val meta = item.itemMeta
        val skin = if (w.skin.isEmpty()) null else magic.stores.skin(w.skin)
        val owned = skin != null && ownsSkin(p, skin)
        WandRules.model(skin, owned, meta.itemModel?.toString())?.let { meta.itemModel = NamespacedKey.fromString(it) }
        if (WandRules.tinted(skin, owned)) {
            val cmd = meta.customModelDataComponent
            cmd.colors = listOf(Color.fromRGB(WandRules.rgb(w.color)))
            meta.setCustomModelDataComponent(cmd)
        }
        val pdc = meta.persistentDataContainer
        pdc.set(Keys.WAND_OWNER.get(), PersistentDataType.STRING, p.uniqueId.toString())
        pdc.set(Keys.UNDROPPABLE.get(), PersistentDataType.BOOLEAN, true)
        pdc.set(Keys.UNSTASHABLE.get(), PersistentDataType.BOOLEAN, true)
        item.itemMeta = meta
        return item
    }

    /**
     * `wand give`: creates the player's wand record (a random colour from the
     * settings' range) when there is none, then gives the item. False when there is no
     * wand citem in the portal or the player's data isn't loaded.
     */
    fun give(p: Player): Boolean {
        val d = magic.players.data(p) ?: return false
        if (d.wand == null) {
            d.wand = MagicData.Wand(MagicRules.wandColor(magic.stores.settings.wandColor, random), "")
            magic.players.flush(p.uniqueId)
        }
        return restore(p)
    }

    /** Takes every wand item out of the inventory and gives the one drawn from the record. */
    fun restore(p: Player): Boolean {
        val item = build(p) ?: return false
        val inv = p.inventory
        val slot = removeWands(p)
        if (slot >= 0 && inv.getItem(slot) == null) inv.setItem(slot, item)
        else if (inv.addItem(item).isNotEmpty()) p.world.dropItem(p.location, item) // full: it can't be dropped again by hand
        return true
    }

    /** Sets the wand's skin ("" = the default look) and redraws it; false without a wand record. */
    fun setSkin(p: Player, skin: String): Boolean {
        val d = magic.players.data(p) ?: return false
        val w = d.wand ?: return false
        d.wand = w.copy(skin = skin)
        magic.players.flush(p.uniqueId)
        refresh(p)
        return true
    }

    /** Sets the wand's colour (`#RRGGBB`, or `random` from the settings' range) and redraws it. */
    fun setColor(p: Player, color: String): Boolean {
        val d = magic.players.data(p) ?: return false
        val w = d.wand ?: return false
        val hex = if ("random".equals(color, ignoreCase = true)) {
            MagicRules.wandColor(magic.stores.settings.wandColor, random)
        } else {
            color.uppercase(Locale.ROOT)
        }
        if (!WandRules.isColor(hex)) return false
        d.wand = w.copy(color = hex)
        magic.players.flush(p.uniqueId)
        refresh(p)
        return true
    }

    /** Redraws the wands in the inventory after the record changed (colour, skin, item edited). */
    fun refresh(p: Player) {
        if (magic.players.data(p)?.wand == null) return
        val inv = p.inventory
        for (i in 0 until inv.size) {
            if (isOwnWand(inv.getItem(i), p)) build(p)?.let { inv.setItem(i, it) }
        }
    }

    /** Removes every wand item (and unbound wand citem) from the inventory; the first slot one was in, or -1. */
    fun removeWands(p: Player): Int {
        val inv = p.inventory
        var first = -1
        for (i in 0 until inv.size) {
            val it = inv.getItem(i)
            if (isWand(it) || isUnboundWandCitem(it)) {
                if (first < 0) first = i
                inv.setItem(i, null)
            }
        }
        return first
    }

    /** Removes wands that aren't the holder's own (spec §6.1); true when one was found. */
    fun removeForeign(p: Player): Boolean {
        val inv = p.inventory
        var found = false
        for (i in 0 until inv.size) {
            val it = inv.getItem(i)
            if ((isWand(it) && !isOwnWand(it, p)) || isUnboundWandCitem(it)) {
                inv.setItem(i, null)
                found = true
            }
        }
        return found
    }

    /** Whether the player holds their own wand in the main hand. */
    fun holdsWand(p: Player): Boolean = isOwnWand(p.inventory.itemInMainHand, p)

    private companion object {
        /** The owner stamp (read from the item's data without copying the item meta: this runs for every slot every 5 s). */
        fun owner(item: ItemStack?): String? {
            if (item == null || !item.hasItemMeta()) return null
            return item.persistentDataContainer.get(Keys.WAND_OWNER.get(), PersistentDataType.STRING)
        }
    }
}
