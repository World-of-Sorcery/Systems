package me.hektortm.wossystems.systems.guis

import me.hektortm.wosCore.Utils
import me.hektortm.wossystems.WoSSystems
import me.hektortm.wossystems.action.ActionHandler
import me.hektortm.wossystems.condition.ConditionHandler
import me.hektortm.wossystems.database.DAOHub
import me.hektortm.wossystems.systems.guis.model.BackgroundRule
import me.hektortm.wossystems.systems.guis.model.GUI
import org.bukkit.Bukkit
import org.bukkit.entity.Player
import org.bukkit.event.EventHandler
import org.bukkit.event.Listener
import org.bukkit.event.inventory.InventoryClickEvent
import org.bukkit.event.inventory.InventoryCloseEvent
import org.bukkit.event.inventory.InventoryDragEvent
import org.bukkit.event.player.PlayerQuitEvent
import org.bukkit.inventory.Inventory
import org.bukkit.inventory.InventoryHolder
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.logging.Level
import org.bukkit.plugin.java.JavaPlugin

/**
 * Opens GUIs and keeps what each player has open, so clicks map back to the right item:
 * the GUI, the page, which configured slot each inventory slot shows, its background.
 * The items are drawn by [GuiItems], clicks handled by [GUIClickHandler], and open pages
 * with a cooldown or background rules refreshed by [GuiRefresh].
 */
@Suppress("DEPRECATION") // legacy-text titles, as before
class GUIManager(private val hub: DAOHub) : Listener {

    private val plugin: WoSSystems = JavaPlugin.getPlugin(WoSSystems::class.java)
    private val conditions: ConditionHandler = plugin.conditionHandler
    private val actionHandler: ActionHandler = ActionHandler(hub)
    private val items = GuiItems(hub)
    private val clicks: GUIClickHandler = GUIClickHandler(this, items, hub, actionHandler)
    private val refresh = GuiRefresh(this, items, hub)

    /**
     * What a player has open: the GUI, the page, which configured slot each
     * inventory slot shows, and the inventory itself (to tell it from a newer one).
     * `subject` is whose values it shows: the player themself, or in a
     * player view (`/gui playerview`) the player being looked at.
     */
    @JvmRecord
    data class OpenView(
        val guiId: String?,
        val page: Int,
        val slots: Map<Int, Int>,
        val inventory: Inventory,
        val subject: UUID,
        val background: String?,
        val override: String?,
    ) {
        /** True if `viewer` is looking at this GUI as another player sees it. */
        fun isPlayerView(viewer: Player): Boolean = subject != viewer.uniqueId
    }

    private val views: MutableMap<UUID, OpenView> = ConcurrentHashMap()

    /** "guiId:glyphId" of backgrounds already warned about, with the GUI instance (a reload makes a new one, so it warns again). */
    private val warnedBackgrounds: MutableMap<String, GUI> = ConcurrentHashMap()

    /**
     * Players whose GUI is being replaced by another screen of ours (redraw,
     * another page, the confirm screen): that close isn't a real close.
     */
    private val switching: MutableSet<UUID> = ConcurrentHashMap.newKeySet()

    // ── Opening ─────────────────────────────────────────────────────────────────

    fun openGUI(player: Player, guiId: String?) {
        openGUI(player, guiId, 0)
    }

    /** Opens a GUI (runs its open actions). */
    fun openGUI(player: Player, guiId: String?, pageIndex: Int) {
        val gui = hub.guiDAO.getGUIbyId(guiId)
        if (gui == null || gui.pages.isEmpty()) return
        var inventory = draw(player, player, gui, pageIndex, null)
        if (gui.openActions != null && gui.openActions.isNotEmpty()) {
            actionHandler.executeActions(player, gui.openActions, ActionHandler.SourceType.GUI, guiId, null, "on open")
            // A background action in the open actions set the override before the inventory was open: draw again with it.
            val made = views[player.uniqueId]
            if (made != null && made.inventory === inventory && made.override != null) {
                inventory = draw(player, player, gui, pageIndex, made.override)
            }
        }
        player.openInventory(inventory)
    }

    /**
     * Opens a GUI for `viewer` as `subject` sees it (their
     * placeholders, conditions, prices). Its open and close actions don't run,
     * and clicks only move around (see [GUIClickHandler]).
     */
    fun openView(viewer: Player, subject: Player, guiId: String?, pageIndex: Int) {
        val gui = hub.guiDAO.getGUIbyId(guiId)
        if (gui == null || gui.pages.isEmpty()) return
        showPage(viewer, subject, gui, pageIndex)
    }

    /** Shows another page of the GUI, or redraws it: no open / close actions. */
    fun showPage(player: Player, gui: GUI, pageIndex: Int) {
        showPage(player, player, gui, pageIndex)
    }

    fun showPage(viewer: Player, subject: Player, gui: GUI, pageIndex: Int) {
        // The background the action chose stays while the player moves between pages of the same GUI.
        val before = views[viewer.uniqueId]
        val override = if (before != null && before.guiId == gui.guiId) before.override else null
        val inventory = draw(viewer, subject, gui, pageIndex, override)
        switchTo(viewer) { viewer.openInventory(inventory) }
    }

    /** Runs `open` (which replaces the player's GUI screen) without it counting as a close. */
    fun switchTo(player: Player, open: Runnable) {
        switching.add(player.uniqueId)
        try {
            open.run()
        } finally {
            switching.remove(player.uniqueId)
        }
    }

    /** Builds the page's inventory with `player`'s values and records it as the viewer's open view. */
    private fun draw(viewer: Player, player: Player, gui: GUI, pageIndex: Int, override: String?): Inventory {
        val pages = gui.pages
        val page = maxOf(0, minOf(pageIndex, pages.size - 1))
        val raw = plugin.debugMode.isOn(viewer) // debug mode: texts as written
        val background = backgroundFor(player, gui, override)
        val holder = GUIHolder(gui.guiId)
        val inventory = Bukkit.createInventory(holder, gui.size * 9, titleWith(gui, background, player, raw))
        holder.attach(inventory)

        val drawn = items.pageItems(player, pages[page], raw)
        val layout = GuiRules.layout(ArrayList(drawn.keys), inventory.size, gui.isFluid)
        layout.forEach { (at, slot) -> inventory.setItem(at, drawn[slot]) }

        views[viewer.uniqueId] = OpenView(gui.guiId, page, layout, inventory, player.uniqueId, background, override)
        return inventory
    }

    // ── Open views ──────────────────────────────────────────────────────────────

    /**
     * Starts the once-a-second refresh of open GUI pages that show a cooldown
     * placeholder, so the countdown runs without reopening.
     */
    fun startRefresh() {
        refresh.start()
    }

    fun viewOf(player: Player): OpenView? = views[player.uniqueId]

    /** Every open view by viewer (for the refresh). */
    internal fun openViews(): Map<UUID, OpenView> = views

    /** Records what the viewer has open now (after the refresh redrew it). */
    internal fun record(viewer: Player, view: OpenView) {
        views[viewer.uniqueId] = view
    }

    // ── Backgrounds ─────────────────────────────────────────────────────────────

    /**
     * Sets the background of the GUI the player has open, from the `background` action:
     * `default` goes back to the GUI's own (and its rules), a glyph id forces that one.
     * A glyph that is not a background for this GUI's row count is ignored and logged.
     */
    fun setBackground(player: Player, glyphIdOrDefault: String) {
        val view = views[player.uniqueId] ?: return
        val gui = hub.guiDAO.getGUIbyId(view.guiId) ?: return
        val wanted = glyphIdOrDefault.trim { it <= ' ' }
        var override: String? = null
        if (!wanted.equals("default", ignoreCase = true)) {
            val g = hub.glyphDAO.get(wanted)
            if (!GuiBackground.fits(g, gui.size)) {
                plugin.writeLog("GUIManager", Level.WARNING, "GUI " + gui.guiId + ": background action ignored, '" + wanted +
                    "' is not a background glyph for " + gui.size + " rows")
                return
            }
            override = wanted
        }
        val next = view.copy(override = override)
        views[player.uniqueId] = next
        // Only while this GUI is the screen in front: else the next draw uses the override.
        if (player.openInventory.topInventory !== view.inventory) return
        val subject = Bukkit.getPlayer(view.subject) ?: return
        val background = backgroundFor(subject, gui, override)
        if (background != view.background) {
            player.openInventory.title = titleWith(gui, background, subject, plugin.debugMode.isOn(player))
            views[player.uniqueId] = next.copy(background = background)
        }
    }

    /** The glyph id of the background to draw now (override, first passing rule, the GUI's own), or null for none. */
    internal fun backgroundFor(subject: Player, gui: GUI, override: String?): String? {
        val id = GuiBackground.choose(override, gui.backgroundRules, { rule -> rulePasses(subject, rule) }, gui.background) ?: return null
        val g = hub.glyphDAO.get(id)
        if (GuiBackground.fits(g, gui.size)) return id
        if (warnedBackgrounds.put(gui.guiId + ":" + id, gui) !== gui) {
            plugin.writeLog("GUIManager", Level.WARNING, "GUI " + gui.guiId + ": background '" + id +
                "' is unknown or not a " + gui.size + "-row background, drawing none")
        }
        return null
    }

    /** A rule's conditions like a slot config's: "one" is any of them, else all. */
    private fun rulePasses(subject: Player, rule: BackgroundRule): Boolean {
        val conds = rule.conditions
        if (conds.isEmpty()) return true
        if ("one".equals(rule.matchtype, ignoreCase = true)) return conds.any { conditions.evaluate(subject, it, null) }
        return conditions.checkConditions(subject, conds, null)
    }

    /** The title (with `subject`'s values; as written in debug mode) with the background's prefix in front, or just the title. */
    internal fun titleWith(gui: GUI, backgroundId: String?, subject: Player, asWritten: Boolean): String {
        val title = items.line(gui.title, subject, asWritten)
        val g = if (backgroundId == null) null else hub.glyphDAO.get(backgroundId)
        val prefix = if (g == null) null else GuiBackground.titlePrefix(g)
        return if (prefix == null) title else Utils.parseColorCodeString(prefix) + title
    }

    // ── Events ──────────────────────────────────────────────────────────────────

    @EventHandler
    fun onInventoryClick(event: InventoryClickEvent) {
        val holder = event.inventory.holder
        if (!isGuiScreen(holder)) return
        val player = event.whoClicked as? Player ?: return
        event.isCancelled = true
        if (holder is GUIClickHandler.ConfirmHolder) clicks.onConfirmClick(player, holder, event.rawSlot)
        else clicks.onClick(player, event.inventory, event.rawSlot, event.click)
    }

    /** Nothing can be dragged into a GUI or its confirm screen. */
    @EventHandler
    fun onInventoryDrag(event: InventoryDragEvent) {
        if (isGuiScreen(event.inventory.holder)) event.isCancelled = true
    }

    @EventHandler
    fun onInventoryClose(event: InventoryCloseEvent) {
        val player = event.player as? Player ?: return
        val holder = event.inventory.holder
        val guiId = when (holder) {
            is GUIHolder -> holder.guiId
            is GUIClickHandler.ConfirmHolder -> holder.guiId
            else -> return
        }
        if (switching.contains(player.uniqueId)) return

        // Only forget the view this close is about (a newer GUI may already be open).
        val view = views[player.uniqueId]
        if (view != null && (view.inventory === event.inventory || holder is GUIClickHandler.ConfirmHolder)) {
            views.remove(player.uniqueId)
            if (view.isPlayerView(player)) return // only looked at: no close actions
        }

        val gui = hub.guiDAO.getGUIbyId(guiId)
        if (gui != null && gui.closeActions != null && gui.closeActions.isNotEmpty()) {
            actionHandler.executeActions(player, gui.closeActions, ActionHandler.SourceType.GUI, gui.guiId, null, "on close")
        }
    }

    /** A player view closes when the player being looked at leaves: their values are gone. */
    @EventHandler
    fun onQuit(event: PlayerQuitEvent) {
        val gone = event.player
        views.forEach { (viewerId, view) ->
            val viewer = Bukkit.getPlayer(viewerId)
            if (viewer == null || viewer == gone || view.subject != gone.uniqueId) return@forEach
            viewer.closeInventory()
            Utils.info(viewer, "guis", "view.left", "%player%", gone.name)
        }
    }

    /** Marks an inventory as one of our GUIs (by holder, never by title). */
    class GUIHolder(val guiId: String?) : InventoryHolder {
        private var inv: Inventory? = null

        /** The GUI's inventory, set right after it is made with this holder. */
        fun attach(inventory: Inventory) {
            inv = inventory
        }

        override fun getInventory(): Inventory = inv ?: Bukkit.createInventory(null, 9)
    }

    companion object {
        /** Whether an inventory with this holder is one of our screens: a GUI or its confirm screen (not judged by its title). */
        @JvmStatic
        fun isGuiScreen(holder: InventoryHolder?): Boolean = holder is GUIHolder || holder is GUIClickHandler.ConfirmHolder
    }
}
