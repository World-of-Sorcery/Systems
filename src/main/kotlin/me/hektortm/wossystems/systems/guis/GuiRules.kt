package me.hektortm.wossystems.systems.guis

import me.hektortm.wossystems.systems.guis.model.CheckType
import me.hektortm.wossystems.systems.guis.model.GUICheck
import me.hektortm.wossystems.systems.guis.model.GUIItemBehaviour
import me.hektortm.wossystems.systems.guis.model.GUISlotConfig
import org.bukkit.event.inventory.ClickType
import java.nio.charset.StandardCharsets
import java.util.Base64
import java.util.Locale
import java.util.TreeMap
import java.util.function.UnaryOperator

/**
 * The decisions a GUI click needs, without touching the server: which commands
 * a click runs, where a successful click leads, how a fluid GUI lays its items
 * out, and whether the player meets an item's checks, cost and trade.
 */
object GuiRules {

    // ── Click types ─────────────────────────────────────────────────────────────

    /**
     * The commands a click runs: its click type's own list if that has any,
     * otherwise the "any click" (global) list. Left, right, shift + left,
     * shift + right and drop (Q, also with Ctrl) have their own lists; other
     * clicks use the global one.
     */
    @JvmStatic
    fun actionsFor(click: ClickType, config: GUISlotConfig): List<String> {
        val b = config.behaviour
        val specific = when (click) {
            ClickType.LEFT -> config.left_actions
            ClickType.RIGHT -> config.right_actions
            ClickType.SHIFT_LEFT -> b.shiftLeftActions
            ClickType.SHIFT_RIGHT -> b.shiftRightActions
            ClickType.DROP, ClickType.CONTROL_DROP -> b.dropActions
            else -> null
        }
        if (!specific.isNullOrEmpty()) return specific
        return config.global_actions ?: listOf()
    }

    // ── Post-use ────────────────────────────────────────────────────────────────

    /** Where a successful click leads. */
    sealed interface After

    /** Stay: redraw the current page (costs and rules may have changed). */
    class Redraw : After {
        override fun equals(other: Any?): Boolean = other is Redraw
        override fun hashCode(): Int = 0
        override fun toString(): String = "Redraw[]"
    }

    class Close : After {
        override fun equals(other: Any?): Boolean = other is Close
        override fun hashCode(): Int = 0
        override fun toString(): String = "Close[]"
    }

    @JvmRecord
    data class OpenPage(val page: Int) : After

    @JvmRecord
    data class OpenGui(val guiId: String, val page: Int) : After {
        constructor(guiId: String) : this(guiId, 0)
    }

    /**
     * The item's post-use, or the GUI's when the item says "default". Next /
     * previous stay on the last / first page; a bad target (no page number, no
     * GUI id) redraws instead of doing something surprising.
     */
    @JvmStatic
    fun afterClick(itemPostUse: String?, itemTarget: String?, guiPostUse: String?, guiTarget: String?, currentPage: Int, pageCount: Int): After {
        val useGui = itemPostUse == null || itemPostUse.isBlank() || "default" == itemPostUse
        val postUse = if (useGui) guiPostUse else itemPostUse
        val target = if (useGui) guiTarget else itemTarget
        if (postUse == null) return Redraw()
        return when (postUse) {
            "close" -> Close()
            "next" -> if (currentPage + 1 < pageCount) OpenPage(currentPage + 1) else Redraw()
            "previous" -> if (currentPage > 0) OpenPage(currentPage - 1) else Redraw()
            "page" -> pageNumber(target, pageCount)
            "gui" -> if (target == null || target.isBlank()) Redraw() else OpenGui(target)
            else -> Redraw()
        }
    }

    /** A page being turned: a GUI's page sound unless staff chose another. */
    const val PAGE_TURN_SOUND = "minecraft:item.book.page_turn"

    /**
     * The sound a click plays for going to another page of the same GUI: the
     * GUI's page sound. Null if the click leads elsewhere, the GUI has none,
     * or the item has a click sound of its own (that one plays instead).
     */
    @JvmStatic
    fun pageSound(after: After, guiPageSound: String?, itemSound: String?): String? {
        val ownSound = itemSound != null && itemSound.isNotBlank()
        if (after !is OpenPage || ownSound || guiPageSound == null || guiPageSound.isBlank()) return null
        return guiPageSound.trim { it <= ' ' }
    }

    private fun pageNumber(target: String?, pageCount: Int): After =
        try {
            val page = (target?.trim { it <= ' ' } ?: "").toInt()
            if (page in 0 until pageCount) OpenPage(page) else Redraw()
        } catch (e: NumberFormatException) {
            Redraw()
        }

    // ── Player view ─────────────────────────────────────────────────────────────

    /**
     * Where a click leads in a player view (staff looking at a GUI as another
     * player sees it), where a click only moves around: the first command of
     * the click that opens a GUI for the clicking player (`gui open @p
     * <id>[:page]`, or the viewed player's name instead of `@p`) or closes
     * it (`close_gui`); without one, the post-use. [Redraw] means
     * the click leads nowhere.
     *
     * @param actions    the commands the click would run, placeholders filled in
     * @param playerName the viewed player's name
     * @param postUse    where the click would lead by its post-use
     */
    @JvmStatic
    fun viewMove(actions: List<String?>, playerName: String, postUse: After): After {
        for (action in actions) {
            val move = moveOf(action, playerName)
            if (move != null) return move
        }
        return postUse
    }

    /** The command as a move, or null if it isn't one. */
    private fun moveOf(action: String?, playerName: String): After? {
        if (action == null) return null
        var cmd = action.trim { it <= ' ' }
        if (cmd.length > 1 && cmd.startsWith("\"") && cmd.endsWith("\"")) cmd = cmd.substring(1, cmd.length - 1).trim { it <= ' ' }
        if (cmd.startsWith("/")) cmd = cmd.substring(1)
        if (cmd.startsWith("close_gui")) return Close()

        val parts = cmd.split(WHITESPACE).dropLastWhile { it.isEmpty() }
        if (parts.size < 4 || !parts[0].equals("gui", ignoreCase = true) || !parts[1].equals("open", ignoreCase = true)) return null
        if (parts[2] != "@p" && !parts[2].equals(playerName, ignoreCase = true)) return null
        val target = parts[3].split(":", limit = 2)
        if (target[0].isBlank()) return null
        return OpenGui(target[0], if (target.size > 1) pageOrFirst(target[1]) else 0)
    }

    private val WHITESPACE = Regex("\\s+")

    private fun pageOrFirst(page: String): Int =
        try {
            maxOf(0, page.trim { it <= ' ' }.toInt())
        } catch (e: NumberFormatException) {
            0
        }

    // ── Live refresh ────────────────────────────────────────────────────────────

    private val COOLDOWN_TOKEN = Regex("\\{cooldowns\\.[A-Za-z0-9_]+:[^}]+}")

    /**
     * Whether any of a page's texts shows a cooldown (`{cooldowns.duration:id}`
     * and the like), so the page is redrawn every second while open. Null texts
     * are skipped.
     */
    @JvmStatic
    fun showsCooldown(texts: List<String?>): Boolean = texts.any { it != null && COOLDOWN_TOKEN.containsMatchIn(it) }

    // ── Fluid layout ────────────────────────────────────────────────────────────

    /**
     * Where each shown item goes, as inventory slot → the slot it's configured
     * at. Static: every item at its own slot. Fluid: the shown items, in slot
     * order, fill the inventory from the first slot without gaps (as many as fit).
     */
    @JvmStatic
    fun layout(shownSlots: List<Int>, inventorySize: Int, fluid: Boolean): Map<Int, Int> {
        val out = LinkedHashMap<Int, Int>()
        var next = 0
        for (slot in shownSlots.sorted()) {
            val at = if (fluid) next++ else slot
            if (at in 0 until inventorySize) out[at] = slot
        }
        return out
    }

    // ── Item looks ──────────────────────────────────────────────────────────────

    /**
     * A player head's "textures" value. The portal saves a texture URL
     * (textures.minecraft.net/texture/…), which is wrapped as the game expects;
     * anything else is taken as the base64 value already.
     */
    @JvmStatic
    fun skinTexture(headTexture: String): String {
        val t = headTexture.trim { it <= ' ' }
        if (!t.startsWith("http://") && !t.startsWith("https://")) return t
        val json = "{\"textures\":{\"SKIN\":{\"url\":\"" + t.replace("\"", "") + "\"}}}"
        return Base64.getEncoder().encodeToString(json.toByteArray(StandardCharsets.UTF_8))
    }

    private val PLAYER_NAME = Regex("[A-Za-z0-9_]{1,16}")

    /** What a player head shows: a skin texture, or the skin of the player with that name. */
    sealed interface HeadSkin

    /** A "textures" value (see [skinTexture]). */
    @JvmRecord
    data class Texture(val value: String) : HeadSkin

    /** A player's name: their current skin. */
    @JvmRecord
    data class Owner(val name: String) : HeadSkin

    /**
     * A head value (placeholders already filled in) as a skin: a texture URL or
     * base64 value, or a Minecraft name (1-16 letters, digits or _, e.g. from
     * {player_name}); null if blank.
     */
    @JvmStatic
    fun headSkin(head: String?): HeadSkin? {
        if (head == null || head.isBlank()) return null
        val t = head.trim { it <= ' ' }
        if (PLAYER_NAME.matches(t)) return Owner(t)
        return Texture(skinTexture(t))
    }

    /**
     * The texts of the price lines: the cost when the player can pay it and
     * when not (%amount%, %currency%), the line above a trade's price, and one
     * price entry the player has and doesn't have (%entry%, e.g. "3× bass");
     * the line above what a trade gives, and one entry of that (%entry%).
     */
    @JvmRecord
    data class PriceFormats(
        val cost: String,
        val costUnmet: String,
        val priceHeader: String,
        val entryMet: String,
        val entryUnmet: String,
        val rewardHeader: String,
        val rewardEntry: String,
    )

    /** "3× Fresh Bass" for a custom item, "20 Gold" for a currency, each by its name. */
    private fun entryText(e: GUIItemBehaviour.Entry, citemName: UnaryOperator<String>, currencyName: UnaryOperator<String>): String =
        if (e.isCitem()) e.amount.toString() + "× " + citemName.apply(e.id) else e.amount.toString() + " " + currencyName.apply(e.id)

    /**
     * The lore with the price lines the item shows, after a blank line: the
     * cost, the trade's price as a header and one line per thing taken, and
     * what the trade gives, likewise. Each price line says whether the player
     * has it. A currency or item charged more than once (the cost and the
     * trade) counts as had only if they have the total. `citemName`
     * and `currencyName` give the name a custom item and a currency are
     * listed by, from their id.
     */
    @JvmStatic
    fun loreWithPrice(
        lore: List<String>,
        b: GUIItemBehaviour,
        formats: PriceFormats,
        player: PlayerState,
        citemName: UnaryOperator<String>,
        currencyName: UnaryOperator<String>,
    ): List<String> {
        val charges = charges(b)
        val lines = ArrayList<String>()
        if (b.showCost && b.hasCost()) {
            val met = player.balance(b.costCurrency!!) >= charges["currency:" + b.costCurrency]!!
            lines.add((if (met) formats.cost else formats.costUnmet)
                .replace("%amount%", b.costAmount.toString()).replace("%currency%", currencyName.apply(b.costCurrency)))
        }
        if (b.trade.show && b.trade.take.isNotEmpty()) {
            lines.add(formats.priceHeader)
            for (e in b.trade.take) {
                val needed = charges[(if (e.isCitem()) "citem:" else "currency:") + e.id]!!
                val have = if (e.isCitem()) player.citemCount(e.id).toLong() else player.balance(e.id)
                lines.add((if (have >= needed) formats.entryMet else formats.entryUnmet).replace("%entry%", entryText(e, citemName, currencyName)))
            }
        }
        if (b.trade.showGive && b.trade.give.isNotEmpty()) {
            lines.add(formats.rewardHeader)
            for (e in b.trade.give) {
                lines.add(formats.rewardEntry.replace("%entry%", entryText(e, citemName, currencyName)))
            }
        }
        if (lines.isEmpty()) return lore
        val out = ArrayList(lore)
        if (out.isNotEmpty()) out.add("")
        out.addAll(lines)
        return out
    }

    /** A custom-item look's lore: the item's, the config's, or both (the item's first). */
    @JvmStatic
    fun citemLore(itemLore: List<String>, configLore: List<String>, mode: String?): List<String> =
        when (mode ?: "citem") {
            "config" -> ArrayList(configLore)
            "both" -> ArrayList(itemLore).also { it.addAll(configLore) }
            else -> ArrayList(itemLore)
        }

    /** A custom-item look's name: the item's, unless it's set not to be and the config has one. */
    @JvmStatic
    fun citemName(itemName: String?, configName: String?, useItemName: Boolean): String? =
        if (useItemName || configName == null || configName.isBlank()) itemName else configName

    // ── Requirements ────────────────────────────────────────────────────────────

    /** What the requirements look at: the clicking player's inventory and balances. */
    interface PlayerState {
        fun freeSlots(): Int

        /** How many of this custom item the player carries. */
        fun citemCount(citemId: String): Int

        fun balance(currency: String): Long
    }

    /** The first requirement not met: kind "inventory", "citem" or "currency", what, and how much is needed. */
    @JvmRecord
    data class Unmet(val kind: String, val id: String?, val needed: Long)

    /**
     * The first requirement the player doesn't meet, or null. Checks ("has at
     * least") come first; then what the click would charge: the cost plus
     * everything the trade takes, added up per currency and per item.
     */
    @JvmStatic
    fun firstUnmet(checks: List<GUICheck>, b: GUIItemBehaviour, player: PlayerState): Unmet? {
        for (check in checks) {
            val unmet = when (check.type) {
                CheckType.INVENTORY -> if (player.freeSlots() >= check.amount) null else Unmet("inventory", null, check.amount.toLong())
                CheckType.CITEM -> if (player.citemCount(check.identifier!!) >= check.amount) null else Unmet("citem", check.identifier, check.amount.toLong())
                CheckType.CURRENCY -> if (player.balance(check.identifier!!) >= check.amount) null else Unmet("currency", check.identifier, check.amount.toLong())
            }
            if (unmet != null) return unmet
        }
        for ((k, v) in charges(b)) {
            val key = k.split(":", limit = 2)
            val citem = "citem" == key[0]
            val have = if (citem) player.citemCount(key[1]).toLong() else player.balance(key[1])
            if (have < v) return Unmet(key[0], key[1], v)
        }
        return null
    }

    /** Everything a click takes, summed: "currency:gold" → 45, "citem:bass" → 3. */
    @JvmStatic
    fun charges(b: GUIItemBehaviour): Map<String, Long> {
        val out = TreeMap<String, Long>()
        if (b.hasCost()) out.merge("currency:" + b.costCurrency, b.costAmount.toLong(), Long::plus)
        for (e in b.trade.take) {
            out.merge((if (e.isCitem()) "citem:" else "currency:") + e.id, e.amount.toLong(), Long::plus)
        }
        return out
    }

    /** A tooltip value that hides the item's tooltip instead of styling it. */
    @JvmStatic
    fun hidesTooltip(tooltip: String?): Boolean =
        tooltip != null && (tooltip.equals("hide", ignoreCase = true) || tooltip.equals("hidden", ignoreCase = true))

    private val KEY_NAMESPACE = Regex("[a-z0-9_.-]+")
    private val KEY_PATH = Regex("[a-z0-9_./-]+")

    /** A resource key: namespace and path. */
    @JvmRecord
    data class Key(val namespace: String, val path: String)

    /**
     * A model / tooltip value as a resource key: `"ns:path"` as written,
     * a bare `"path"` in `defaultNamespace`; null if blank or not a
     * valid key (e.g. a placeholder that was left unfilled).
     */
    @JvmStatic
    fun resourceKey(raw: String?, defaultNamespace: String): Key? {
        if (raw == null || raw.isBlank()) return null
        val value = raw.trim { it <= ' ' }.lowercase(Locale.ROOT)
        val colon = value.indexOf(':')
        val namespace = if (colon < 0) defaultNamespace else value.substring(0, colon)
        val path = if (colon < 0) value else value.substring(colon + 1)
        if (!KEY_NAMESPACE.matches(namespace) || !KEY_PATH.matches(path)) return null
        return Key(namespace, path)
    }
}
