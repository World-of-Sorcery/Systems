package me.hektortm.wossystems.systems.guis

import me.hektortm.wossystems.WoSSystems
import me.hektortm.wossystems.database.DAOHub
import me.hektortm.wossystems.systems.guis.model.GUI
import me.hektortm.wossystems.systems.guis.model.GUIPage
import org.bukkit.Bukkit
import org.bukkit.entity.Player
import org.bukkit.plugin.java.JavaPlugin

/**
 * The once-a-second refresh of open GUIs: a page that shows a cooldown placeholder is
 * redrawn in place (only the items that changed), and a GUI with background rules gets
 * its background worked out again (the title changes only when the choice does). Every
 * other open GUI is left alone.
 */
@Suppress("DEPRECATION") // legacy-text titles, as before
class GuiRefresh(private val guis: GUIManager, private val items: GuiItems, private val hub: DAOHub) {

    private val plugin: WoSSystems = JavaPlugin.getPlugin(WoSSystems::class.java)

    /** Which pages show a cooldown; forgotten when the GUIs or the custom items reload. */
    val cooldownPages = CooldownPages { id -> plugin.citemManager.templates(hub.citemDAO.getCitem(id)) }

    init {
        hub.guiDAO.onChange { cooldownPages.clear() }
        hub.citemDAO.onChange { cooldownPages.clear() }
    }

    fun start() {
        Bukkit.getScheduler().runTaskTimer(plugin, Runnable { refresh() }, 20L, 20L)
    }

    private fun refresh() {
        guis.openViews().forEach { (viewerId, view) ->
            val viewer = Bukkit.getPlayer(viewerId)
            // Not while another screen (the confirm screen) is in front of it.
            if (viewer == null || viewer.openInventory.topInventory !== view.inventory) return@forEach
            val subject = Bukkit.getPlayer(view.subject)
            val gui = hub.guiDAO.getGUIbyId(view.guiId)
            if (subject == null || gui == null || view.page >= gui.pages.size) return@forEach
            val page = gui.pages[view.page]
            if (cooldownPages.shows(page)) redrawInPlace(viewer, subject, gui, page, view)
            else if (gui.backgroundRules.isNotEmpty()) refreshBackground(viewer, subject, gui, view)
        }
    }

    /**
     * Draws the page again into the inventory the viewer has open (no reopen,
     * no open / close actions); only items that changed are set.
     */
    private fun redrawInPlace(viewer: Player, subject: Player, gui: GUI, page: GUIPage, view: GUIManager.OpenView) {
        val inventory = view.inventory
        val drawn = items.pageItems(subject, page, plugin.debugMode.isOn(viewer))
        val layout = GuiRules.layout(ArrayList(drawn.keys), inventory.size, gui.isFluid)
        for (at in 0 until inventory.size) {
            val slot = layout[at]
            val item = if (slot == null) null else drawn[slot]
            if (inventory.getItem(at) != item) inventory.setItem(at, item)
        }
        val background = guis.backgroundFor(subject, gui, view.override)
        if (background != view.background) {
            viewer.openInventory.title = guis.titleWith(gui, background, subject, plugin.debugMode.isOn(viewer))
        }
        guis.record(viewer, view.copy(slots = layout, background = background))
    }

    /** Works out the background again and changes the title only if the choice changed; items are not touched. */
    private fun refreshBackground(viewer: Player, subject: Player, gui: GUI, view: GUIManager.OpenView) {
        val background = guis.backgroundFor(subject, gui, view.override)
        if (background == view.background) return
        viewer.openInventory.title = guis.titleWith(gui, background, subject, plugin.debugMode.isOn(viewer))
        guis.record(viewer, view.copy(background = background))
    }
}
