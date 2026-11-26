package me.hektortm.wossystems.systems.mail

import me.hektortm.wossystems.systems.mail.model.Mail
import me.hektortm.wossystems.systems.mail.model.MailIcon
import net.kyori.adventure.text.Component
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
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.UUID
import java.util.function.Function

/**
 * The mailbox chest: one item per mail, newest first, over pages, plus the buttons of the settings (previous, next,
 * claim all, delete read, close). Every click in it is cancelled; a mail opens its letter.
 *
 * @param lang         a key of lang/mail.yml → its text
 * @param placeholders fills in placeholders and glyph tokens of the title (no player)
 */
class MailboxGui(
    private val service: MailService,
    private val items: MailItems,
    private val lang: Function<String, String>,
    private val placeholders: Function<String, String>,
) : Listener {

    /** Whose mailbox is open, which page, which mail and button sits in which slot. */
    class Holder(
        @JvmField val owner: UUID,
        @JvmField val ownerName: String,
        @JvmField val readOnly: Boolean,
        @JvmField val page: Int,
        @JvmField val mails: List<Mail>,
        @JvmField val mailAt: Map<Int, Int>,
        @JvmField val buttonAt: Map<Int, String>,
    ) : InventoryHolder {
        lateinit var inv: Inventory

        override fun getInventory(): Inventory = inv
    }

    fun open(viewer: Player, owner: UUID, ownerName: String, readOnly: Boolean, page: Int, mails: List<Mail>, s: MailSettings) {
        val box = s.box
        val last = pages(box, mails.size) - 1
        val p = maxOf(0, minOf(page, last))
        val mailAt = slotsFor(box, p, mails.size)
        val buttonAt = HashMap<Int, String>()
        for ((name, button) in box.buttons) {
            if (showsButton(name, p, last, readOnly)) buttonAt[button.slot] = name
        }
        val holder = Holder(owner, ownerName, readOnly, p, mails, mailAt, buttonAt)
        val title = if (box.background.isBlank()) box.title else "{glyph:" + box.background + "}" + box.title
        val inv = Bukkit.createInventory(holder, box.rows * 9, MailItems.text(placeholders.apply(title)))
        holder.inv = inv
        val filler = items.icon(box.filler)
        if (filler != null) {
            filler.editMeta { it.displayName(Component.empty()) }
            for (i in 0 until inv.size) inv.setItem(i, filler)
        }
        mailAt.forEach { (slot, index) -> inv.setItem(slot, mailItem(mails[index], s)) }
        buttonAt.forEach { (slot, name) -> inv.setItem(slot, button(box.buttons.getValue(name), name)) }
        viewer.openInventory(inv)
    }

    private fun button(b: MailSettings.Button, name: String): ItemStack {
        val item = items.icon(b.item) ?: ItemStack(BUTTON_ITEMS.getOrDefault(name, Material.PAPER))
        item.editMeta { it.displayName(MailItems.text(b.label)) }
        return item
    }

    private fun mailItem(m: Mail, s: MailSettings): ItemStack {
        val status = MailRules.status(m)
        val opened = m.claimed() || m.read()
        val icon = if (opened) m.iconOpened ?: s.letter.openedIcon ?: m.icon else m.icon ?: s.letter.unreadIcon
        val item = items.icon(icon) ?: ItemStack(if (opened) Material.MAP else Material.PAPER)
        val colours = s.box.colours
        val lore = ArrayList<Component>()
        lore.add(MailItems.text(colours["sender"] + lang.apply("box.from").replace("%sender%", MailRules.senderLine(m, lang.apply("box.server")))))
        lore.add(MailItems.text(colours["date"] + lang.apply("box.received").replace("%date%", date(m, s))))
        if (m.attachments.isNotEmpty()) {
            lore.add(MailItems.text("&7" + lang.apply("box.items").replace("%count%", m.attachments.size.toString())))
        }
        lore.add(MailItems.text(colours[status] + lang.apply("box.status.$status")))
        lore.add(MailItems.text("&8" + lang.apply("box.hint.open")))
        val name = colours[status] + m.subject
        item.editMeta { meta ->
            meta.displayName(MailItems.text(name))
            meta.lore(lore)
        }
        return item
    }

    @EventHandler
    fun onClick(e: InventoryClickEvent) {
        val holder = e.view.topInventory.holder as? Holder ?: return
        e.isCancelled = true
        val viewer = e.whoClicked as? Player ?: return
        if (e.clickedInventory !== e.view.topInventory) return
        val slot = e.rawSlot
        val index = holder.mailAt[slot]
        if (index != null) {
            service.openLetter(viewer, holder, holder.mails[index])
            return
        }
        val button = holder.buttonAt[slot]
        if (button != null) service.button(viewer, holder, button)
    }

    @EventHandler
    fun onDrag(e: InventoryDragEvent) {
        if (e.view.topInventory.holder is Holder) e.isCancelled = true
    }

    companion object {
        private val BUTTON_ITEMS = mapOf(
            "prev" to Material.ARROW, "next" to Material.ARROW, "claim_all" to Material.HOPPER,
            "delete_read" to Material.LAVA_BUCKET, "close" to Material.BARRIER,
        )

        /** Slot → index into the mail list (newest first) for one page. */
        @JvmStatic
        fun slotsFor(box: MailSettings.Box, page: Int, count: Int): Map<Int, Int> {
            val out = LinkedHashMap<Int, Int>()
            val slots = box.mailSlots
            val start = page * slots.size
            var i = 0
            while (i < slots.size && start + i < count) {
                out[slots[i]] = start + i
                i++
            }
            return out
        }

        /** How many pages the mail takes (at least one, so an empty mailbox still opens). */
        @JvmStatic
        fun pages(box: MailSettings.Box, count: Int): Int {
            val per = maxOf(1, box.mailSlots.size)
            return maxOf(1, (count + per - 1) / per)
        }

        private fun showsButton(name: String, page: Int, last: Int, readOnly: Boolean): Boolean =
            when (name) {
                "prev" -> page > 0
                "next" -> page < last
                "claim_all", "delete_read" -> !readOnly
                else -> true
            }

        /** When it was received, in the settings' timezone and format. */
        @JvmStatic
        fun date(m: Mail, s: MailSettings): String =
            try {
                DateTimeFormatter.ofPattern(s.general.dateFormat).withZone(ZoneId.of(s.general.timezone)).format(m.createdAt)
            } catch (e: RuntimeException) {
                DateTimeFormatter.ofPattern("dd.MM.yyyy HH:mm").withZone(ZoneId.of("Europe/Berlin")).format(m.createdAt)
            }
    }
}
