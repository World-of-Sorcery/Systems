package me.hektortm.wossystems.systems.magic

import me.hektortm.wossystems.systems.magic.model.WandSkin
import net.kyori.adventure.text.Component
import net.kyori.adventure.text.format.TextDecoration
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer
import org.bukkit.Bukkit
import org.bukkit.Material
import org.bukkit.NamespacedKey
import org.bukkit.Sound
import org.bukkit.entity.Player
import org.bukkit.event.EventHandler
import org.bukkit.event.Listener
import org.bukkit.event.inventory.InventoryClickEvent
import org.bukkit.event.inventory.InventoryDragEvent
import org.bukkit.inventory.Inventory
import org.bukkit.inventory.InventoryHolder
import org.bukkit.inventory.ItemStack
import kotlin.math.ceil

/**
 * The wand menu (`/wand`, spec §6.1): the default look and every skin, owned ones
 * pickable (owning is the skin's unlockable). The current one is marked.
 */
class WandMenu internal constructor(private val magic: MagicSystem) : Listener {

    /** One open menu; [fromBook]: opened from the spellbook, so picking a skin goes back there. */
    private class Menu(val player: Player, val fromBook: Boolean) : InventoryHolder {
        /** The skin of each slot; "" = the default look. */
        val skins = ArrayList<String>()
        lateinit var inv: Inventory

        override fun getInventory(): Inventory = inv
    }

    /** Opens the menu; [fromBook]: picking a skin returns to the spellbook, Escape just closes (spec 2026-11-11 §3). */
    fun open(p: Player, fromBook: Boolean = false) {
        val current = magic.players.data(p)?.wand?.skin ?: return
        val skins = magic.stores.skins().sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER, WandSkin::displayName))
        val m = Menu(p, fromBook)
        val size = minOf(54, maxOf(9, ceil((skins.size + 1) / 9.0).toInt() * 9))
        m.inv = Bukkit.createInventory(m, size, MagicText.component("wandmenu.title"))
        m.skins.add("")
        m.inv.setItem(0, item(Material.STICK, null, MagicText.text("wandmenu.default"), current.isEmpty(), true))
        for (s in skins) {
            if (m.skins.size >= size) break
            val owned = magic.wands.ownsSkin(p, s)
            m.inv.setItem(m.skins.size, item(Material.BLAZE_ROD, s.itemModel, s.displayName(), s.id == current, owned))
            m.skins.add(s.id)
        }
        p.openInventory(m.inv)
    }

    @EventHandler
    fun onClick(e: InventoryClickEvent) {
        val m = e.view.topInventory.holder as? Menu ?: return
        e.isCancelled = true
        val raw = e.rawSlot
        if (raw < 0 || raw >= m.skins.size) return
        val skin = m.skins[raw]
        val p = m.player
        if (skin.isNotEmpty()) {
            val s = magic.stores.skin(skin)
            if (s == null || !magic.wands.ownsSkin(p, s)) {
                p.playSound(p.location, Sound.BLOCK_NOTE_BLOCK_BASS, 0.6f, 0.8f)
                return
            }
        }
        magic.wands.setSkin(p, skin)
        p.playSound(p.location, Sound.ITEM_ARMOR_EQUIP_GENERIC, 0.6f, 1.2f)
        if (m.fromBook) {
            // Picking a skin goes back to the spellbook (one tick later: not inside a click event);
            // Escape closes as usual (spec 2026-11-11 §3).
            Bukkit.getScheduler().runTask(magic.plugin, Runnable {
                if (p.isOnline) magic.spellbook.open(p)
            })
        } else {
            p.closeInventory()
        }
    }

    @EventHandler
    fun onDrag(e: InventoryDragEvent) {
        if (e.view.topInventory.holder is Menu) e.isCancelled = true
    }

    private companion object {
        fun item(material: Material, model: String?, name: String, current: Boolean, owned: Boolean): ItemStack {
            val item = ItemStack(material)
            val meta = item.itemMeta
            if (!model.isNullOrBlank()) meta.itemModel = NamespacedKey.fromString(if (':' in model) model else "wos:$model")
            meta.displayName(text(name))
            val lore = ArrayList<Component>()
            if (current) lore.add(text(MagicText.text("wandmenu.current")))
            if (!owned) lore.add(text(MagicText.text("wandmenu.locked")))
            meta.lore(lore)
            if (current) meta.setEnchantmentGlintOverride(true)
            item.itemMeta = meta
            return item
        }

        fun text(legacy: String): Component =
            LegacyComponentSerializer.legacySection().deserialize(legacy).decoration(TextDecoration.ITALIC, false)
    }
}
