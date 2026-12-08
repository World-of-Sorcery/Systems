package me.hektortm.wossystems.systems.quests

import me.hektortm.wosCore.Utils
import me.hektortm.wossystems.condition.Condition
import me.hektortm.wossystems.systems.quests.model.QuestDef
import me.hektortm.wossystems.text.ColorText
import net.kyori.adventure.text.Component
import net.kyori.adventure.text.format.NamedTextColor
import net.kyori.adventure.text.format.TextDecoration
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer
import org.bukkit.Bukkit
import org.bukkit.Material
import org.bukkit.entity.Player
import org.bukkit.event.EventHandler
import org.bukkit.event.Listener
import org.bukkit.event.inventory.InventoryClickEvent
import org.bukkit.event.inventory.InventoryDragEvent
import org.bukkit.inventory.Inventory
import org.bukkit.inventory.InventoryHolder
import org.bukkit.inventory.ItemStack
import java.util.Locale

/**
 * The recipe menu (spec §4.8): clicking something that runs an interaction
 * that sequences name as "starts at", while no sequence runs, opens a chest of
 * those sequences. One that can start is clicked to start at that very block
 * (it becomes the anchor); one that can't shows what it needs.
 */
class RecipeMenu internal constructor(private val e: QuestEngine) : Listener {

    /** What the menu remembers: where it was opened and which sequence each slot holds. */
    private class Holder(val anchor: String?, val ids: List<String>) : InventoryHolder {
        lateinit var inv: Inventory

        override fun getInventory(): Inventory = inv
    }

    /** The sequences that start at an interaction and are listed in its menu. */
    private fun sequencesAt(interactionId: String): List<QuestDef> =
        e.published()
            .filter { it.sequence && it.inMenu() && interactionId == it.startsAt() }
            .sortedBy { sortKey(e.title(it.id)) }

    /** Opens the menu; false when no sequence starts at this interaction (it then runs as usual). */
    internal fun open(p: Player, interactionId: String, anchor: String?): Boolean {
        val list = sequencesAt(interactionId)
        if (list.isEmpty()) return false
        val holder = Holder(anchor, list.map { it.id })
        val size = minOf(54, maxOf(9, ((list.size + 8) / 9) * 9))
        val inv = Bukkit.createInventory(holder, size, Component.text(QuestRules.pretty(interactionId), NamedTextColor.DARK_GRAY))
        holder.inv = inv
        var i = 0
        while (i < list.size && i < size) {
            inv.setItem(i, icon(p, list[i]))
            i++
        }
        p.openInventory(inv)
        return true
    }

    private fun icon(p: Player, d: QuestDef): ItemStack {
        val ok = e.startConditionsPass(p, d)
        var item: ItemStack? = null
        if (ok && d.menuIcon().isNotEmpty()) item = e.hub.citemDAO.getCitem(d.menuIcon())
        if (item == null) item = ItemStack(if (ok) Material.PAPER else Material.GRAY_DYE)
        item = item.clone()
        item.amount = 1
        val meta = item.itemMeta
        meta.displayName(itemName(e.title(d.id), ok))
        val lore = ArrayList<Component>()
        if (ok) {
            lore.add(Component.text("Click to start", NamedTextColor.GREEN).decoration(TextDecoration.ITALIC, false))
        } else {
            lore.add(Component.text("Needs:", NamedTextColor.RED).decoration(TextDecoration.ITALIC, false))
            for (c in d.startConditions()) {
                if (e.plugin.conditionHandler.evaluate(p, c, null)) continue
                lore.add(Component.text(" " + describe(c), NamedTextColor.GRAY).decoration(TextDecoration.ITALIC, false))
            }
        }
        meta.lore(lore)
        item.itemMeta = meta
        return item
    }

    @EventHandler
    fun onClick(event: InventoryClickEvent) {
        val holder = event.inventory.holder as? Holder ?: return
        event.isCancelled = true
        val p = event.whoClicked as? Player ?: return
        if (event.clickedInventory !== event.view.topInventory) return
        val slot = event.slot
        if (slot < 0 || slot >= holder.ids.size) return
        val id = holder.ids[slot]
        p.closeInventory()
        val result = e.start(p, id, holder.anchor)
        if (result != QuestEngine.Start.STARTED) {
            Utils.error(p, "quests", "error.start." + result.name.lowercase(Locale.ROOT), "%quest%", e.title(id))
        }
    }

    @EventHandler
    fun onDrag(event: InventoryDragEvent) {
        if (event.inventory.holder is Holder) event.isCancelled = true
    }

    companion object {
        /** "has_citem raw_fish 2" → "raw fish ×2". */
        fun describe(c: Condition): String {
            val what = QuestRules.pretty(c.value)
            val n = if (c.parameter.isNullOrBlank()) "" else " ×" + c.parameter
            val key = c.name ?: ""
            if (key.startsWith("has_citem") || key.startsWith("has_currency")) return what + n
            return QuestRules.pretty(key) + " " + what + n
        }

        /**
         * A sequence's item name: its title with its colour codes (`&b`, `<#RRGGBB>` … as
         * [ColorText] reads them); text without a code of its own is gold when the sequence
         * can start, grey when not. Never italic (an item name is by default).
         */
        fun itemName(title: String, canStart: Boolean): Component =
            Component.text("", if (canStart) NamedTextColor.GOLD else NamedTextColor.GRAY)
                .append(ColorText.component(title))
                .decoration(TextDecoration.ITALIC, false)

        /** Sequences sort by the title as players read it, not by its colour codes. */
        fun sortKey(title: String): String =
            PlainTextComponentSerializer.plainText().serialize(ColorText.component(title)).lowercase(Locale.ROOT)
    }
}
