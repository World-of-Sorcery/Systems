package me.hektortm.wossystems.systems.fishing

import me.hektortm.wosCore.Utils
import me.hektortm.wossystems.WoSSystems
import me.hektortm.wossystems.database.DAOHub
import me.hektortm.wossystems.systems.fishing.model.FishingItem
import me.hektortm.wossystems.systems.fishing.model.JournalEntry
import net.kyori.adventure.text.Component
import net.kyori.adventure.text.format.TextDecoration
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer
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
import org.bukkit.plugin.java.JavaPlugin
import java.util.logging.Level

/**
 * The fishing journal (spec "Journal command"): a chest built in code that lists every catch that exists,
 * lowest rarity first, 45 to a page. A catch the player has is shown as its item (with how many they caught
 * and their best size); one they haven't is a grey dye named "???". The bottom row holds the page arrows
 * and "page x/y". Nothing in it can be taken: every click is cancelled.
 */
class JournalMenu(private val hub: DAOHub) : Listener {

    private val plugin: WoSSystems = JavaPlugin.getPlugin(WoSSystems::class.java)

    /** What the open menu remembers: the catches in order and the page shown (the page changes in place). */
    private class Holder(val catches: List<FishingItem>, var page: Int) : InventoryHolder {
        lateinit var inv: Inventory

        override fun getInventory(): Inventory = inv
    }

    /** Opens the journal of `p` on page `page` (counted from 0; a page outside the journal gives the nearest). */
    fun open(p: Player, page: Int = 0) {
        val catches = sorted(hub.fishingDAO.all())
        val holder = Holder(catches, clamp(page, pages(catches.size)))
        val inv = Bukkit.createInventory(holder, SIZE, text(plugin.langManager.getMessage(LANG, "journal.title")))
        holder.inv = inv
        fill(p, holder)
        p.openInventory(inv)
    }

    /** Draws the holder's page into its inventory (the tiles, the arrows and the page number). */
    private fun fill(p: Player, holder: Holder) {
        val inv = holder.inv
        inv.clear()
        val entries = hub.fishingJournal.entries(p.uniqueId)
        val pageCount = pages(holder.catches.size)
        for ((slot, catch) in page(holder.catches, holder.page).withIndex()) {
            inv.setItem(slot, tile(p, catch, entries[catch.id]))
        }
        if (hasPrevious(holder.page)) inv.setItem(PREVIOUS_SLOT, arrow("journal.previous"))
        if (hasNext(holder.page, pageCount)) inv.setItem(NEXT_SLOT, arrow("journal.next"))
        inv.setItem(
            INFO_SLOT,
            named(
                Material.PAPER,
                put(
                    plugin.langManager.getMessage(LANG, "journal.page"),
                    "%page%", (holder.page + 1).toString(), "%pages%", pageCount.toString(),
                ),
            ),
        )
    }

    private fun tile(p: Player, catch: FishingItem, entry: JournalEntry?): ItemStack {
        val rarityLine = put(plugin.langManager.getMessage(LANG, "journal.rarity"), "%rarity%", rarityName(catch))
        if (entry == null || entry.caught <= 0) {
            return named(Material.GRAY_DYE, plugin.langManager.getMessage(LANG, "journal.unknown"), listOf(rarityLine))
        }
        val lines = ArrayList<String>()
        lines.add(put(plugin.langManager.getMessage(LANG, "journal.caught"), "%caught%", entry.caught.toString()))
        entry.bestSize?.let { lines.add(put(plugin.langManager.getMessage(LANG, "journal.best"), "%best%", FishingRules.sizeText(it))) }
        lines.add(rarityLine)

        val base = hub.citemDAO.getCitem(catch.citem)
            ?: return named(Material.PAPER, "§f" + (catch.id ?: ""), lines) // the item is gone: the catch still shows
        val item = plugin.citemManager.personalize(base, p)
        item.amount = 1
        val meta = item.itemMeta ?: return item
        val lore = ArrayList(meta.lore() ?: emptyList())
        for (line in lines) lore.add(text(line))
        meta.lore(lore)
        item.itemMeta = meta
        return item
    }

    private fun rarityName(catch: FishingItem): String = plugin.langManager.getMessage(LANG, "rarity." + catch.rarity.key)

    private fun arrow(key: String): ItemStack = named(Material.ARROW, plugin.langManager.getMessage(LANG, key))

    private fun named(material: Material, name: String, lore: List<String> = emptyList()): ItemStack {
        val item = ItemStack(material)
        val meta = item.itemMeta
        meta.displayName(text(name))
        if (lore.isNotEmpty()) meta.lore(lore.map { text(it) })
        item.itemMeta = meta
        return item
    }

    /** A language-file text as a component: `%colour%` codes and `§` codes read, never italic. */
    private fun text(raw: String): Component =
        LegacyComponentSerializer.legacySection().deserialize(Utils.replaceColorPlaceholders(raw))
            .decoration(TextDecoration.ITALIC, false)

    private fun put(text: String, vararg pairs: String): String {
        var out = text
        for (i in 0 until pairs.size - 1 step 2) out = out.replace(pairs[i], pairs[i + 1])
        return out
    }

    @EventHandler
    fun onClick(event: InventoryClickEvent) {
        val holder = event.inventory.holder as? Holder ?: return
        event.isCancelled = true
        val p = event.whoClicked as? Player ?: return
        if (event.clickedInventory !== event.view.topInventory) return
        val pageCount = pages(holder.catches.size)
        val to = when {
            event.slot == PREVIOUS_SLOT && hasPrevious(holder.page) -> holder.page - 1
            event.slot == NEXT_SLOT && hasNext(holder.page, pageCount) -> holder.page + 1
            else -> return
        }
        try {
            holder.page = to
            fill(p, holder)
        } catch (e: Exception) {
            plugin.logger.log(Level.WARNING, "[Fishing] the journal page of ${p.name} failed", e)
            p.closeInventory()
        }
    }

    @EventHandler
    fun onDrag(event: InventoryDragEvent) {
        if (event.inventory.holder is Holder) event.isCancelled = true
    }

    companion object {
        private const val LANG = "fishing"

        /** Catches on one page: the first five rows of the chest. */
        const val PAGE_SIZE = 45
        private const val SIZE = 54
        private const val PREVIOUS_SLOT = 45
        private const val INFO_SLOT = 49
        private const val NEXT_SLOT = 53

        /** The catches in the journal's order: by rarity (lowest first), then by id. */
        fun sorted(items: Collection<FishingItem>): List<FishingItem> =
            items.sortedWith(compareBy<FishingItem> { it.rarity }.thenBy { it.id ?: "" })

        /** The catches of one page (counted from 0) of the journal order; empty for a page outside it. */
        fun page(items: Collection<FishingItem>, page: Int): List<FishingItem> {
            if (page < 0) return emptyList()
            return sorted(items).drop(page * PAGE_SIZE).take(PAGE_SIZE)
        }

        /** How many pages `count` catches take; an empty journal still has its one page. */
        fun pages(count: Int): Int = maxOf(1, (count + PAGE_SIZE - 1) / PAGE_SIZE)

        fun hasPrevious(page: Int): Boolean = page > 0

        fun hasNext(page: Int, pages: Int): Boolean = page < pages - 1

        /** `page` held inside `0 until pages`. */
        fun clamp(page: Int, pages: Int): Int = page.coerceIn(0, maxOf(0, pages - 1))
    }
}
