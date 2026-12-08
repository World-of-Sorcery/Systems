package me.hektortm.wossystems.systems.magic.ring

import io.papermc.paper.dialog.Dialog
import io.papermc.paper.registry.data.dialog.ActionButton
import io.papermc.paper.registry.data.dialog.DialogBase
import io.papermc.paper.registry.data.dialog.action.DialogAction
import io.papermc.paper.registry.data.dialog.input.DialogInput
import io.papermc.paper.registry.data.dialog.type.DialogType
import me.hektortm.wossystems.systems.magic.MagicRules
import me.hektortm.wossystems.systems.magic.MagicSystem
import me.hektortm.wossystems.systems.magic.MagicText
import me.hektortm.wossystems.systems.magic.ring.SpellbookItems.later
import me.hektortm.wossystems.systems.magic.ring.SpellbookItems.named
import net.kyori.adventure.text.event.ClickCallback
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
 * The spell picker (spec 2026-11-11 §4): opened by clicking a ring slot in the spellbook; the
 * learned spells, 45 a page. Picking one puts it on that slot (and takes it off any other);
 * the bottom row has Back, Clear this slot and the page arrows. Nothing can be taken out.
 */
class SpellPicker(private val magic: MagicSystem) : Listener {

    /** One open picker: ring [page] and [pos] it fills, the picker page shown, and the search ("" = none). */
    private class Picker(
        val player: Player,
        val page: Int,
        val pos: Int,
        val pickerPage: Int,
        val pages: Int,
        val shown: List<String>,
        val query: String,
    ) : InventoryHolder {
        lateinit var inv: Inventory

        override fun getInventory(): Inventory = inv
    }

    /** Opens the picker for ring position [pos] (0–7) of ring page [page], on picker page [pickerPage], showing only the spells whose name holds [query] ("" = all). */
    fun open(p: Player, page: Int, pos: Int, pickerPage: Int, query: String = "") {
        val d = magic.players.data(p) ?: return
        if (pos < 0 || pos >= MagicRules.SLOTS) return
        val learned = d.spells().filter { magic.stores.spell(it) != null } // a deleted spell can't be cast
        val q = query.trim()
        val known = SpellbookLayout.search(learned, { id -> magic.stores.spell(id)?.let { SpellTooltip.plainName(it.name()) } }, q)
        val pages = SpellbookLayout.pickerPages(known.size)
        val pp = pickerPage.coerceIn(0, pages - 1)
        val shown = SpellbookLayout.pickerSlice(known, pp).toList()
        val wandSlot = SpellbookItems.wandSlot(magic, p)
        val title = if (wandSlot < 0) {
            MagicText.component("picker.title_slot", "%page%", (page + 1).toString(), "%slot%", (pos + 1).toString())
        } else {
            MagicText.component("picker.title", "%key%", MagicRules.keyOf(pos, wandSlot).toString())
        }
        val h = Picker(p, page, pos, pp, pages, shown, q)
        h.inv = Bukkit.createInventory(h, 54, SpellbookItems.withBackground(magic, magic.stores.settings.pickerBackground, title))

        val loadout = d.loadout()
        val index = SpellbookLayout.loadoutIndex(page, pos)
        for ((i, id) in shown.withIndex()) {
            val item = SpellbookItems.spellIcon(magic, p, id)
            val at = loadout.indexOf(id)
            if (at >= 0 && at != index) {
                val atPos = at % MagicRules.SLOTS
                SpellbookItems.addLore(
                    item,
                    if (wandSlot < 0) {
                        MagicText.text("picker.bound_slot", "%page%", (at / MagicRules.SLOTS + 1).toString(), "%slot%", (atPos + 1).toString())
                    } else {
                        MagicText.text("picker.bound", "%key%", MagicRules.keyOf(atPos, wandSlot).toString())
                    },
                )
            }
            h.inv.setItem(i, item)
        }
        h.inv.setItem(SpellbookLayout.BACK, named(Material.OAK_DOOR, MagicText.text("picker.back")))
        h.inv.setItem(SpellbookLayout.CLEAR, named(Material.BARRIER, MagicText.text("picker.clear")))
        if (pp > 0) h.inv.setItem(SpellbookLayout.PREV, named(Material.ARROW, MagicText.text("picker.prev")))
        if (pp < pages - 1) h.inv.setItem(SpellbookLayout.NEXT, named(Material.ARROW, MagicText.text("picker.next")))
        h.inv.setItem(
            SpellbookLayout.SEARCH,
            if (q.isEmpty()) {
                named(Material.SPYGLASS, MagicText.text("picker.search"), MagicText.text("picker.search_hint"))
            } else {
                named(
                    Material.SPYGLASS, MagicText.text("picker.search"),
                    MagicText.text(if (known.isEmpty()) "picker.search_none" else "picker.search_current", "%query%", q),
                    MagicText.text("picker.search_hint"), MagicText.text("picker.search_clear"),
                )
            },
        )
        p.openInventory(h.inv)
    }

    @EventHandler
    fun onClick(e: InventoryClickEvent) {
        val h = e.view.topInventory.holder as? Picker ?: return
        e.isCancelled = true
        val raw = e.rawSlot
        if (raw < 0 || raw >= h.inv.size) return
        val p = h.player
        val d = magic.players.data(p) ?: return
        val index = SpellbookLayout.loadoutIndex(h.page, h.pos)
        when {
            raw < h.shown.size -> {
                val id = h.shown[raw]
                val before = d.loadout()
                if (id != before[index]) {
                    val after = before.clone()
                    SpellbookLayout.assign(after, index, id)
                    for (i in after.indices) {
                        if (after[i] != before[i]) d.setSlot(i, after[i])
                    }
                    magic.players.flush(p.uniqueId)
                    p.playSound(p.location, Sound.ITEM_BOOK_PAGE_TURN, 0.6f, 1.3f)
                }
                back(h)
            }
            raw == SpellbookLayout.BACK -> back(h)
            raw == SpellbookLayout.CLEAR -> {
                d.setSlot(index, "")
                magic.players.flush(p.uniqueId)
                p.playSound(p.location, Sound.ITEM_BOOK_PAGE_TURN, 0.6f, 1.0f)
                back(h)
            }
            raw == SpellbookLayout.PREV && h.pickerPage > 0 -> later(p) { open(p, h.page, h.pos, h.pickerPage - 1, h.query) }
            raw == SpellbookLayout.NEXT && h.pickerPage < h.pages - 1 -> later(p) { open(p, h.page, h.pos, h.pickerPage + 1, h.query) }
            raw == SpellbookLayout.SEARCH -> {
                if (e.click.isRightClick && h.query.isNotEmpty()) {
                    later(p) { open(p, h.page, h.pos, 0, "") }
                } else {
                    later(p) {
                        p.closeInventory()
                        p.showDialog(searchDialog(h))
                    }
                }
            }
        }
    }

    /** "Search spells": one name field; Search shows the matches, Cancel goes back to the picker as it was. */
    private fun searchDialog(h: Picker): Dialog {
        val p = h.player
        val search = ActionButton.builder(MagicText.component("picker.search_button"))
            .action(
                DialogAction.customClick({ response, _ ->
                    val q = response.getText("query")
                    later(p) { open(p, h.page, h.pos, 0, q ?: "") }
                }, ONCE),
            )
            .build()
        val cancel = ActionButton.builder(MagicText.component("picker.search_cancel"))
            .action(DialogAction.customClick({ _, _ -> later(p) { open(p, h.page, h.pos, h.pickerPage, h.query) } }, ONCE))
            .build()
        return Dialog.create { factory ->
            factory.empty()
                .base(
                    DialogBase.builder(MagicText.component("picker.search_title"))
                        .canCloseWithEscape(true)
                        .inputs(
                            listOf(
                                DialogInput.text("query", MagicText.component("picker.search_label"))
                                    .initial(h.query).maxLength(SpellbookLayout.SEARCH_MAX).width(240).build(),
                            ),
                        )
                        .build(),
                )
                .type(DialogType.confirmation(search, cancel))
        }
    }

    @EventHandler
    fun onDrag(e: InventoryDragEvent) {
        if (e.view.topInventory.holder is Picker) e.isCancelled = true
    }

    private fun back(h: Picker) {
        later(h.player) { magic.spellbook.open(h.player, h.page) }
    }

    private companion object {
        /** A dialog button works once (a second click on a stale dialog does nothing). */
        val ONCE: ClickCallback.Options = ClickCallback.Options.builder().uses(1).build()
    }
}
