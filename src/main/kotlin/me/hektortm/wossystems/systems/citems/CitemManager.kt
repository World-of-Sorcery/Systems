package me.hektortm.wossystems.systems.citems

import com.google.gson.JsonParser
import me.hektortm.wosCore.LangManager
import me.hektortm.wosCore.Utils
import me.hektortm.wosCore.WoSCore
import me.hektortm.wosCore.logging.LogManager
import me.hektortm.wossystems.WoSSystems
import me.hektortm.wossystems.database.DAOHub
import net.kyori.adventure.text.Component
import org.bukkit.Material
import org.bukkit.Sound
import org.bukkit.command.CommandSender
import org.bukkit.entity.Player
import org.bukkit.inventory.ItemStack
import org.bukkit.persistence.PersistentDataType
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter

class CitemManager(private val hub: DAOHub) {

    @Suppress("unused") // as before
    private val log = LogManager(LangManager(WoSCore.getPlugin(WoSCore::class.java)), WoSCore.getPlugin(WoSCore::class.java))

    fun giveCitem(s: CommandSender?, t: Player?, id: String?, amount: Int) {
        if (t == null) {
            Utils.error(s, "general", "error.online")
            return
        }

        val itemToGive = hub.citemDAO.getCitem(id)

        if (itemToGive == null) {
            Utils.error(s, "citems", "error.not-found")
            return
        }

        itemToGive.amount = amount
        // What doesn't fit goes to the mail (it used to be lost); the delivery reports citem.obtained.
        WoSSystems.getInstance().itemDelivery.give(t, personalize(itemToGive, t), "Custom item: $id")
        t.playSound(t.location, Sound.ENTITY_ITEM_PICKUP, 1f, 1f)
        Utils.success(s, "citems", "given", "%amount%", amount.toString(), "%id%", id, "%player%", t.name)
    }

    fun isCitem(item: ItemStack?): Boolean {
        if (item == null || !item.hasItemMeta()) return false

        val meta = item.itemMeta ?: return false

        val data = meta.persistentDataContainer
        val itemId = data.get(Keys.ID.get(), PersistentDataType.STRING) // Retrieve the ID

        return hub.citemDAO.getCitem(itemId) != null
    }

    @Suppress("DEPRECATION") // getDisplayName, as before
    fun updateItem(p: Player) {
        val item = p.inventory.itemInMainHand
        val amount = item.amount
        if (item.type == Material.AIR) return

        val meta = item.itemMeta ?: return

        val data = meta.persistentDataContainer
        val itemId = data.get(Keys.ID.get(), PersistentDataType.STRING) ?: return

        val dbItem = hub.citemDAO.getCitem(itemId)

        if (dbItem == null) {
            p.playSound(p.location, Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 1f, 1f)
            Utils.success(p, "citems", "update.removed", "%item%", meta.displayName)
            p.inventory.remove(item)
            return
        }

        if (isUpdateUuidDifferent(item, dbItem)) {
            p.playSound(p.location, Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 1f, 1f)
            Utils.success(p, "citems", "update.updated", "%item%", meta.displayName)

            // Update the item in hand with the new data
            dbItem.amount = amount
            p.inventory.setItemInMainHand(personalize(dbItem, p))
        } else if (hasPlaceholders(item)) {
            // Fresh values each time the item is held
            p.inventory.setItemInMainHand(personalize(item, p))
        }
    }

    /** The item's name and lore as typed (with their placeholders), if it has any; empty otherwise. */
    fun templates(item: ItemStack?): List<String> {
        if (item == null || !item.hasItemMeta()) return listOf()
        val data = item.itemMeta.persistentDataContainer
        val out = ArrayList<String>()
        val name = data.get(CitemBuilder.KEY_NAME_TEMPLATE, PersistentDataType.STRING)
        val pages = data.get(CitemBuilder.KEY_LORE_PAGES, PersistentDataType.STRING)
        if (name != null) out.add(name)
        if (pages != null) out.add(pages)
        return out
    }

    /**
     * The item with the placeholders of its name and lore filled in for
     * `p` (changed in place). An item without placeholders is left as it is.
     * Without a player only the placeholders that need none are filled in
     * (`{text:…}`, `{glyph:…}`, constants …); player ones stay as written.
     * Every stack a player sees or gets should pass through here: the cached item
     * from `CitemDAO.getCitem` still shows its placeholders as typed.
     */
    fun <T : ItemStack?> personalize(item: T, p: Player?): T {
        if (item == null || !item.hasItemMeta() || !hasPlaceholders(item)) return item
        val meta = item.itemMeta
        val data = meta.persistentDataContainer
        val font = true == data.get(CitemBuilder.KEY_CUSTOM_FONT, PersistentDataType.BOOLEAN)

        val name = data.get(CitemBuilder.KEY_NAME_TEMPLATE, PersistentDataType.STRING)
        if (name != null) {
            val resolved = WoSSystems.getInstance().placeholderResolver.resolvePlaceholders(name, p)
            meta.displayName(CitemBuilder.text(resolved, font))
        }
        val pages = data.get(CitemBuilder.KEY_LORE_PAGES, PersistentDataType.STRING)
        if (pages != null) {
            val page = data.get(CitemBuilder.KEY_LORE_PAGE, PersistentDataType.INTEGER)
            meta.lore(lorePage(pages, page ?: 0, font, p))
        }
        item.itemMeta = meta
        return item
    }

    /** One lore page of an item (its pages as stored on it), with placeholders filled in for `p`. */
    fun lorePage(pagesJson: String, page: Int, font: Boolean, p: Player?): List<Component> {
        val pages = JsonParser.parseString(pagesJson).asJsonArray
        val lines = ArrayList<String?>()
        if (page >= 0 && page < pages.size() && pages.get(page).isJsonArray) {
            for (line in pages.get(page).asJsonArray) {
                lines.add(line.asString)
            }
        }
        val lore = ArrayList<Component>()
        for (line in WoSSystems.getInstance().placeholderResolver.resolveLines(lines, p)) {
            lore.add(CitemBuilder.text(line, font))
        }
        return lore
    }

    fun isUpdateUuidDifferent(item1: ItemStack, item2: ItemStack): Boolean {
        val updateUUID1 = item1.itemMeta.persistentDataContainer.get(Keys.UUUID.get(), PersistentDataType.STRING)
        val updateUUID2 = item2.itemMeta.persistentDataContainer.get(Keys.UUUID.get(), PersistentDataType.STRING)

        return updateUUID1 != updateUUID2
    }

    /** The id of the custom item in the player's main hand, or `null` if they hold none. */
    fun heldCitemId(p: Player): String? = citemIdOf(p.inventory.itemInMainHand)

    /** How many of the custom item `id` the player carries (matched by its id tag). */
    fun countCitem(p: Player, id: String): Int {
        var found = 0
        for (item in p.inventory.storageContents) {
            if (id == citemIdOf(item)) found += item!!.amount
        }
        return found
    }

    /**
     * Takes `amount` of the custom item `id` (matched by its id tag).
     * Takes nothing and returns false if the player has fewer.
     */
    fun takeCitem(p: Player, id: String, amount: Int): Boolean {
        if (countCitem(p, id) < amount) return false
        val contents = p.inventory.storageContents
        var left = amount
        var i = 0
        while (i < contents.size && left > 0) {
            val item = contents[i]
            if (id != citemIdOf(item)) {
                i++
                continue
            }
            val take = minOf(left, item!!.amount)
            item.amount = item.amount - take
            if (item.amount <= 0) contents[i] = null
            left -= take
            i++
        }
        p.inventory.storageContents = contents
        return true
    }

    /**
     * Removes up to `amount` of the custom item `id` (matched by its
     * id tag, so whatever lore page or placeholder values a stack shows) and
     * returns how many were removed: fewer if the player has fewer.
     */
    fun removeCitem(p: Player, id: String, amount: Int): Int {
        val taken = minOf(amount, countCitem(p, id))
        if (taken <= 0) return 0
        takeCitem(p, id, taken)
        return taken
    }

    /**
     * Gives `amount` of the custom item `id` without messages; what
     * doesn't fit goes to the player's mailbox. False if the item doesn't exist.
     */
    fun addCitem(p: Player, id: String, amount: Int): Boolean {
        val item = hub.citemDAO.getCitem(id) ?: return false
        item.amount = amount
        WoSSystems.getInstance().itemDelivery.give(p, personalize(item, p), "Custom item: $id")
        return true
    }

    fun hasCitemAmount(p: Player, id: String?, amount: Int): Boolean {
        if (!hub.citemDAO.citemExists(id)) return false

        var found = 0

        for (item in p.inventory.contents) {
            if (item == null) continue

            // By id: an item on another lore page, or with its placeholders filled in, still counts
            if (id == citemIdOf(item)) {
                found += item.amount
                if (found >= amount) {
                    return true
                }
            }
        }

        return false
    }

    @Suppress("unused") // as before
    private fun parseTime(): String {
        val now = LocalDateTime.now()
        val formatter = DateTimeFormatter.ofPattern("dd-MM-yyyy")
        return now.format(formatter)
    }

    companion object {
        /** Whether the item's name or lore has placeholders to fill in. */
        private fun hasPlaceholders(item: ItemStack): Boolean {
            val data = item.itemMeta.persistentDataContainer
            val pages = data.get(CitemBuilder.KEY_LORE_PAGES, PersistentDataType.STRING)
            return data.has(CitemBuilder.KEY_NAME_TEMPLATE, PersistentDataType.STRING) ||
                (pages != null && pages.indexOf('{') >= 0)
        }

        /** The citem id stored on an item, or `null` if it isn't a citem. */
        @JvmStatic
        fun citemIdOf(item: ItemStack?): String? {
            if (item == null || !item.hasItemMeta()) return null
            val meta = item.itemMeta ?: return null
            return meta.persistentDataContainer.get(Keys.ID.get(), PersistentDataType.STRING)
        }
    }
}
