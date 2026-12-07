package me.hektortm.wossystems.systems.magic

import com.destroystokyo.paper.event.player.PlayerArmorChangeEvent
import me.hektortm.wossystems.systems.citems.Keys
import org.bukkit.Bukkit
import org.bukkit.entity.Player
import org.bukkit.event.EventHandler
import org.bukkit.event.EventPriority
import org.bukkit.event.Listener
import org.bukkit.event.player.PlayerItemHeldEvent
import org.bukkit.event.player.PlayerSwapHandItemsEvent
import org.bukkit.inventory.ItemStack
import org.bukkit.persistence.PersistentDataType
import org.bukkit.plugin.Plugin

/**
 * Mana (magic spec §4): regenerates once a second, follows the magic attributes of the
 * held / worn items (summed on hand and armour changes and every 5 s), and shows in the
 * action bar while the wand is in the main hand, the ring is closed and nothing charges. Every 5 s it also
 * removes wands that aren't their holder's own.
 */
class ManaService internal constructor(private val plugin: Plugin, private val magic: MagicSystem) : Listener {

    private var tick = 0

    internal fun start() {
        plugin.server.scheduler.runTaskTimer(plugin, Runnable { second() }, 20L, 20L)
    }

    private fun second() {
        tick++
        for (p in Bukkit.getOnlinePlayers()) {
            val d = magic.players.data(p) ?: continue
            if (tick % 5 == 0) {
                d.setItemAttributes(attributes(p))
                magic.wands.removeForeign(p)
            }
            d.regenerate(1.0)
            if (magic.wands.holdsWand(p) && !magic.ring.isOpen(p) && !magic.cast.charges().isCharging(p)) showBar(p, d)
        }
    }

    /** The action bar line: the selected spell and the mana. */
    private fun showBar(p: Player, d: MagicData) {
        val sel = d.selected
        val spell = sel?.let { magic.stores.spell(it) }
        val name = spell?.name() ?: MagicText.text("bar.none")
        val left = if (sel == null) 0L else d.cooldownLeft(sel, System.currentTimeMillis())
        val key = if (left > 0) "bar.cooldown" else "bar.mana"
        MagicText.actionBar(p, key, "%spell%", name, "%mana%", MagicRules.manaText(d.mana),
            "%max%", MagicRules.manaText(d.max), "%seconds%", MagicRules.seconds(left))
    }

    private fun recomputeSoon(p: Player) {
        plugin.server.scheduler.runTask(plugin, Runnable {
            val d = magic.players.data(p)
            if (d != null && p.isOnline) d.setItemAttributes(attributes(p))
        })
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    fun onHeld(e: PlayerItemHeldEvent) = recomputeSoon(e.player)

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    fun onSwap(e: PlayerSwapHandItemsEvent) = recomputeSoon(e.player)

    @EventHandler(priority = EventPriority.MONITOR)
    fun onArmor(e: PlayerArmorChangeEvent) = recomputeSoon(e.player)

    companion object {
        /** The magic attributes of everything the player holds and wears. */
        private fun attributes(p: Player): MagicAttributes {
            val inv = p.inventory
            val held = MagicAttributes.parse(component(inv.itemInMainHand), "main_hand") +
                MagicAttributes.parse(component(inv.itemInOffHand), "off_hand")
            return inv.armorContents.fold(held) { a, armor -> a + MagicAttributes.parse(component(armor), "armor") }
        }

        /** The item's magic component (read from its data without copying the item meta). */
        private fun component(item: ItemStack?): String? {
            if (item == null || !item.hasItemMeta()) return null
            return item.persistentDataContainer.get(Keys.MAGIC.get(), PersistentDataType.STRING)
        }
    }
}
