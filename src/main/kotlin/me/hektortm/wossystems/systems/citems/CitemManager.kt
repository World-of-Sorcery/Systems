package me.hektortm.wossystems.systems.citems

import com.google.gson.JsonParser
import me.hektortm.wosCore.Utils
import me.hektortm.wossystems.WoSSystems
import me.hektortm.wossystems.database.DAOHub
import me.hektortm.wossystems.placeholder.Placeholders
import me.hektortm.wossystems.systems.fishing.FishSize
import me.hektortm.wossystems.util.Operations
import net.kyori.adventure.text.Component
import org.bukkit.Material
import org.bukkit.Sound
import org.bukkit.command.CommandSender
import org.bukkit.entity.Player
import org.bukkit.inventory.ItemStack
import org.bukkit.inventory.meta.ItemMeta
import org.bukkit.persistence.PersistentDataType

class CitemManager(private val hub: DAOHub) {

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

    /** Whether the item is a custom item that exists (read from its id tag; nothing is copied). */
    fun isCitem(item: ItemStack?): Boolean = hub.citemDAO.citemExists(citemIdOf(item))

    /**
     * The custom item in the player's hand brought up to date: removed when its citem is gone,
     * replaced when the portal saved it since (another update id), its placeholders filled in
     * again otherwise. An item that is no custom item leaves at the first check. A frozen item
     * takes the new text too, with the placeholder values saved on it.
     */
    @Suppress("DEPRECATION") // getDisplayName, as before
    fun updateItem(p: Player) {
        val item = p.inventory.itemInMainHand
        if (item.type == Material.AIR) return
        val itemId = citemIdOf(item) ?: return

        val stored = hub.citemDAO.stored(itemId)

        if (stored == null) {
            p.playSound(p.location, Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 1f, 1f)
            Utils.success(p, "citems", "update.removed", "%item%", item.itemMeta.displayName)
            p.inventory.remove(item)
            return
        }

        if (isUpdateUuidDifferent(item, stored)) {
            p.playSound(p.location, Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 1f, 1f)
            Utils.success(p, "citems", "update.updated", "%item%", item.itemMeta.displayName)

            // Update the item in hand with the new data; a frozen one keeps its saved values
            val fresh = stored.clone()
            fresh.amount = item.amount
            putFrozenValues(fresh, CitemTags.text(item, Keys.FROZEN_VALUES))
            putValues(fresh, CitemTags.text(item, Keys.VALUES))
            // A caught fish keeps its size and the size line (the portal's lore has none)
            FishSize.copy(item, fresh)
            p.inventory.setItemInMainHand(personalize(fresh, p))
        } else if (hasPlaceholders(item)) {
            // Fresh values each time the item is held
            p.inventory.setItemInMainHand(personalize(item, p))
        }
    }

    /** The item's name and lore as typed (with their placeholders), if it has any; empty otherwise. */
    fun templates(item: ItemStack?): List<String> {
        if (item == null || !item.hasItemMeta()) return listOf()
        val data = item.persistentDataContainer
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
     *
     * A frozen item ([Keys.FROZEN]) given to a player is filled in from the values saved on it
     * ([FrozenValues]); the ones it has none for yet are filled in for `p` and saved. Values an
     * item was given with ([giveValues]) are shown from it too, frozen or not.
     */
    fun <T : ItemStack?> personalize(item: T, p: Player?): T {
        if (item == null || !item.hasItemMeta() || !hasPlaceholders(item)) return item
        val meta = item.itemMeta
        val data = meta.persistentDataContainer
        val font = true == data.get(CitemBuilder.KEY_CUSTOM_FONT, PersistentDataType.BOOLEAN)
        val name = data.get(CitemBuilder.KEY_NAME_TEMPLATE, PersistentDataType.STRING)
        val pages = data.get(CitemBuilder.KEY_LORE_PAGES, PersistentDataType.STRING)
        val page = data.get(CitemBuilder.KEY_LORE_PAGE, PersistentDataType.INTEGER) ?: 0

        withValues(meta, p) { values ->
            if (name != null) meta.displayName(CitemText.text(resolver().fill(name, values), font))
            if (pages != null) meta.lore(lorePage(pages, page, font, values))
        }
        // The lore was rebuilt from the lore page: a caught fish gets its size line back
        if (pages != null) FishSize.addLine(meta)
        item.itemMeta = meta
        return item
    }

    /**
     * One lore page of an item (its pages as stored on it), with placeholders filled in for `p`:
     * from the values saved on `meta` when the item is frozen (new ones are saved there).
     */
    fun lorePage(meta: ItemMeta, pagesJson: String, page: Int, font: Boolean, p: Player?): List<Component> =
        withValues(meta, p) { values -> lorePage(pagesJson, page, font, values) }

    private fun lorePage(pagesJson: String, page: Int, font: Boolean, values: (Placeholders.Token) -> String?): List<Component> {
        val pages = JsonParser.parseString(pagesJson).asJsonArray
        val lines = ArrayList<String?>()
        if (page >= 0 && page < pages.size() && pages.get(page).isJsonArray) {
            for (line in pages.get(page).asJsonArray) {
                lines.add(line.asString)
            }
        }
        return resolver().fillLines(lines, values).map { CitemText.text(it, font) }
    }

    /**
     * Runs `use` with how the item's tokens are read for `p`: from the values saved on `meta`
     * where it has them ([FrozenValues]), else live. For a frozen item and a player, values read
     * live are written back there. `{citem.value|max:…}` always read the item's own value
     * numbers ([CitemValues]), never saved ones.
     */
    private fun <R> withValues(meta: ItemMeta, p: Player?, use: ((Placeholders.Token) -> String?) -> R): R {
        val data = meta.persistentDataContainer
        // {citem.value|max:…} and {size} read this copy's own PDC data, before (never through) saved values
        val numbers = CitemValues.readNumbers(data.get(Keys.VALUES.get(), PersistentDataType.STRING))
        val defs = valueDefs(data.get(Keys.ID.get(), PersistentDataType.STRING))
        val fishSize = FishSize.get(meta)
        val own = { other: (Placeholders.Token) -> String? -> FishSize.lookup(fishSize, CitemValues.lookup(numbers, defs, other)) }
        val frozen = p != null && true == data.get(Keys.FROZEN.get(), PersistentDataType.BOOLEAN)
        val saved = FrozenValues.read(data.get(Keys.FROZEN_VALUES.get(), PersistentDataType.STRING))
        if (!frozen) return use(own(if (saved.isEmpty()) resolver().lookup(p) else FrozenValues.lookupSaved(saved, resolver().lookup(p))))
        val before = saved.size
        val result = use(own(FrozenValues.lookup(saved, resolver().lookup(p))))
        if (saved.size != before) data.set(Keys.FROZEN_VALUES.get(), PersistentDataType.STRING, FrozenValues.write(saved))
        return result
    }

    /**
     * Saves on `item` the values `given` has for the tokens of its name and lore (a leaderboard
     * reward's place and time, from the ended board): from then on they are shown instead of live
     * ones, whoever holds the item, as a frozen item's are. Call before [personalize].
     */
    fun giveValues(item: ItemStack, given: (Placeholders.Token) -> String?) {
        val templates = templates(item)
        if (templates.isEmpty()) return
        val meta = item.itemMeta
        val data = meta.persistentDataContainer
        val saved = FrozenValues.read(data.get(Keys.FROZEN_VALUES.get(), PersistentDataType.STRING))
        val before = HashMap(saved)
        FrozenValues.give(saved, templates, given)
        if (saved == before) return
        data.set(Keys.FROZEN_VALUES.get(), PersistentDataType.STRING, FrozenValues.write(saved))
        item.itemMeta = meta
    }

    /**
     * Puts saved placeholder values (as stored, see [FrozenValues]) on `to`: a frozen item's,
     * onto the item that replaces it (its portal update, or the copy picked up from its display).
     */
    fun putFrozenValues(to: ItemStack, values: String?) {
        if (values == null) return
        val meta = to.itemMeta ?: return
        meta.persistentDataContainer.set(Keys.FROZEN_VALUES.get(), PersistentDataType.STRING, values)
        to.itemMeta = meta
    }

    /** Puts a copy's value numbers (as stored, see [CitemValues]) on `to`: the item that replaces it. */
    fun putValues(to: ItemStack, values: String?) {
        if (values == null) return
        val meta = to.itemMeta ?: return
        meta.persistentDataContainer.set(Keys.VALUES.get(), PersistentDataType.STRING, values)
        to.itemMeta = meta
    }

    /** The citem's value settings by name (as now in the portal). */
    fun valueDefs(id: String?): Map<String, CitemValues.Def> = hub.citemDAO.valueDefs(id)

    /** The item's number for the value `name`; null when it is no custom item or its citem has no such value. */
    fun valueOf(item: ItemStack?, name: String): Long? {
        val def = valueDefs(citemIdOf(item ?: return null) ?: return null)[name] ?: return null
        return CitemValues.current(CitemValues.readNumbers(CitemTags.text(item, Keys.VALUES)), def)
    }

    /** Every stack of the custom item `id` the player carries: storage, hotbar, armour and off-hand. */
    fun copies(p: Player, id: String): List<ItemStack> =
        p.inventory.contents.filter { id == citemIdOf(it) }.map { it!! }

    /**
     * Changes the value `name` on every copy of the custom item `id` the player carries (a stack
     * counts once) and fills in each changed copy's text again. Returns the stacks changed; 0 when
     * the citem has no such value or the player carries none.
     */
    fun changeValue(p: Player, id: String, name: String, op: Operations, amount: Long): Int {
        val defs = valueDefs(id)
        val def = defs[name] ?: return 0
        val inventory = p.inventory
        val contents = inventory.contents
        var changed = 0
        for (slot in contents.indices) {
            val stack = contents[slot]
            if (id != citemIdOf(stack)) continue
            val meta = stack!!.itemMeta
            val data = meta.persistentDataContainer
            val numbers = CitemValues.readNumbers(data.get(Keys.VALUES.get(), PersistentDataType.STRING))
            numbers[name] = CitemValues.change(CitemValues.current(numbers, def), op, amount, def)
            // Kept alike for equal numbers (order, no start values), so such copies still stack
            val kept = CitemValues.normalize(numbers, defs)
            if (kept.isEmpty()) {
                data.remove(Keys.VALUES.get())
            } else {
                data.set(Keys.VALUES.get(), PersistentDataType.STRING, CitemValues.writeNumbers(kept))
            }
            stack.itemMeta = meta
            inventory.setItem(slot, personalize(stack, p))
            changed++
        }
        return changed
    }

    /**
     * Removes up to `amount` of the custom item `id`, taking only stacks that meet every
     * one of `rules` (in slot order), and returns how many were removed. A copy that misses one is
     * never taken.
     */
    fun removeCitemWhere(p: Player, id: String, amount: Int, rules: List<CitemValues.Rule>): Int {
        val inventory = p.inventory
        val contents = inventory.contents
        var left = amount
        for (slot in contents.indices) {
            if (left <= 0) break
            val stack = contents[slot]
            if (id != citemIdOf(stack)) continue
            if (!CitemValues.meetsAll(rules) { name -> valueOf(stack, name) }) continue
            val take = minOf(left, stack!!.amount)
            stack.amount = stack.amount - take
            inventory.setItem(slot, if (stack.amount <= 0) null else stack)
            left -= take
        }
        return amount - left
    }

    private fun resolver() = WoSSystems.getInstance().placeholderResolver

    fun isUpdateUuidDifferent(item1: ItemStack, item2: ItemStack): Boolean =
        CitemTags.text(item1, Keys.UUUID) != CitemTags.text(item2, Keys.UUUID)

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

    companion object {
        /** Whether the item's name or lore has placeholders to fill in. */
        private fun hasPlaceholders(item: ItemStack): Boolean {
            val data = item.persistentDataContainer
            val pages = data.get(CitemBuilder.KEY_LORE_PAGES, PersistentDataType.STRING)
            return data.has(CitemBuilder.KEY_NAME_TEMPLATE, PersistentDataType.STRING) ||
                (pages != null && pages.indexOf('{') >= 0)
        }

        /** The citem id stored on an item, or `null` if it isn't a citem. */
        fun citemIdOf(item: ItemStack?): String? = CitemTags.text(item, Keys.ID)
    }
}
