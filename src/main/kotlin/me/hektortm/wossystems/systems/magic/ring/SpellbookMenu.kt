package me.hektortm.wossystems.systems.magic.ring

import me.hektortm.wossystems.systems.magic.MagicData
import me.hektortm.wossystems.systems.magic.MagicRules
import me.hektortm.wossystems.systems.magic.MagicSystem
import me.hektortm.wossystems.systems.magic.MagicText
import me.hektortm.wossystems.systems.magic.ring.SpellbookItems.addLore
import me.hektortm.wossystems.systems.magic.ring.SpellbookItems.later
import me.hektortm.wossystems.systems.magic.ring.SpellbookItems.named
import org.bukkit.Bukkit
import org.bukkit.Material
import org.bukkit.Sound
import org.bukkit.entity.Player
import org.bukkit.event.EventHandler
import org.bukkit.event.Listener
import org.bukkit.event.inventory.InventoryClickEvent
import org.bukkit.event.inventory.InventoryDragEvent
import org.bukkit.inventory.Inventory
import org.bukkit.inventory.InventoryHolder

/**
 * The spellbook (spec 2026-11-11 §3): one ring page's eight slots around the player's wand
 * (slots in [SpellbookLayout]), the wand skins above the wand and an arrow to the other
 * page. Clicking a ring slot opens the [SpellPicker] for it. Opened by `/spells`
 * or sneak + right-click with the wand. Nothing can be taken out.
 */
class SpellbookMenu(private val magic: MagicSystem) : Listener {

    private class Book(val player: Player, val page: Int) : InventoryHolder {
        lateinit var inv: Inventory

        override fun getInventory(): Inventory = inv
    }

    /** Opens the spellbook on ring page [page] (0 or 1; other values wrap). */
    fun open(p: Player, page: Int = 0) {
        val d = magic.players.data(p) ?: return
        val pg = Math.floorMod(page, MagicRules.PAGES)
        val b = Book(p, pg)
        b.inv = Bukkit.createInventory(
            b, 54,
            SpellbookItems.withBackground(magic, magic.stores.settings.bookBackground, MagicText.component("book.title", "%page%", (pg + 1).toString())),
        )
        draw(b, d)
        p.openInventory(b.inv)
    }

    private fun draw(b: Book, d: MagicData) {
        val p = b.player
        val wandSlot = SpellbookItems.wandSlot(magic, p)
        val loadout = d.loadout()
        for (pos in 0 until MagicRules.SLOTS) {
            val id = loadout[SpellbookLayout.loadoutIndex(b.page, pos)]
            val key = if (wandSlot < 0) null else MagicRules.keyOf(pos, wandSlot).toString()
            val item = if (id.isNotEmpty() && d.knows(id) && magic.stores.spell(id) != null) {
                SpellbookItems.spellIcon(magic, p, id).also {
                    addLore(it, if (key == null) MagicText.text("book.click") else MagicText.text("book.key", "%key%", key))
                }
            } else {
                named(Material.LIGHT_GRAY_DYE, MagicText.text("book.empty"),
                    if (key == null) MagicText.text("book.click_empty") else MagicText.text("book.key_empty", "%key%", key))
            }
            b.inv.setItem(SpellbookLayout.RING_SLOTS[pos], item)
        }
        if (d.wand != null) {
            magic.wands.build(p)?.let { b.inv.setItem(SpellbookLayout.WAND, SpellbookItems.displayOnly(it)) }
            b.inv.setItem(SpellbookLayout.SKIN, named(Material.PAINTING, MagicText.text("book.skins")))
        }
        b.inv.setItem(SpellbookLayout.PAGE_ARROW, named(Material.ARROW, MagicText.text(if (b.page == 0) "book.page_next" else "book.page_prev")))
    }

    @EventHandler
    fun onClick(e: InventoryClickEvent) {
        val b = e.view.topInventory.holder as? Book ?: return
        e.isCancelled = true
        val raw = e.rawSlot
        if (raw < 0 || raw >= b.inv.size) return
        val p = b.player
        val pos = SpellbookLayout.posOfSlot(raw)
        if (pos >= 0) {
            p.playSound(p.location, Sound.UI_BUTTON_CLICK, 0.5f, 1.2f)
            later(p) { magic.picker.open(p, b.page, pos, 0) }
        } else if (raw == SpellbookLayout.SKIN && b.inv.getItem(SpellbookLayout.SKIN) != null) {
            later(p) { magic.wandMenu.open(p, true) }
        } else if (raw == SpellbookLayout.PAGE_ARROW) {
            p.playSound(p.location, Sound.ITEM_BOOK_PAGE_TURN, 0.6f, 1.3f)
            later(p) { open(p, b.page + 1) }
        }
    }

    @EventHandler
    fun onDrag(e: InventoryDragEvent) {
        if (e.view.topInventory.holder is Book) e.isCancelled = true
    }
}
