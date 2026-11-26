package me.hektortm.wossystems.systems.guis

import me.hektortm.wosCore.Utils
import me.hektortm.wossystems.WoSSystems
import me.hektortm.wossystems.action.ActionHandler
import me.hektortm.wossystems.database.DAOHub
import me.hektortm.wossystems.systems.debug.DebugFormat
import me.hektortm.wossystems.systems.guis.model.GUI
import me.hektortm.wossystems.systems.guis.model.GUIItemBehaviour
import me.hektortm.wossystems.systems.guis.model.GUISlotConfig
import me.hektortm.wossystems.systems.quests.QuestHooks
import me.hektortm.wossystems.util.Operations
import org.bukkit.Bukkit
import org.bukkit.Material
import org.bukkit.entity.Player
import org.bukkit.event.inventory.ClickType
import org.bukkit.inventory.Inventory
import org.bukkit.inventory.InventoryHolder
import org.bukkit.inventory.ItemStack

/**
 * What a click on a GUI item does, in order:
 *  1. nothing if the item isn't clickable;
 *  2. while its cooldown runs: its cooldown commands (else the GUI's, else a message) instead;
 *  3. checks, cost and the trade's "take" must all be met, else a message;
 *  4. with confirm: a yes / no screen first (and everything is checked again on yes);
 *  5. charge the cost, do the trade, start the cooldown, play the sound, run the
 *     click type's commands;
 *  6. then the post-use: redraw, close, another page or another GUI.
 */
class GUIClickHandler(private val guis: GUIManager, private val hub: DAOHub, private val actionHandler: ActionHandler) {

    private val plugin: WoSSystems = WoSSystems.getPlugin(WoSSystems::class.java)

    /** The confirm screen: which item was clicked, with which click, on which page of which GUI. */
    @JvmRecord
    data class ConfirmHolder(val guiId: String?, val page: Int, val slotId: Int, val click: ClickType) : InventoryHolder {
        override fun getInventory(): Inventory = Bukkit.createInventory(null, 9) // never used: the holder only identifies the screen
    }

    // ── Clicks ──────────────────────────────────────────────────────────────────

    fun onClick(player: Player, clicked: Inventory, rawSlot: Int, click: ClickType) {
        val view = guis.viewOf(player)
        if (view == null || view.inventory !== clicked || rawSlot < 0 || rawSlot >= clicked.size) return
        val slotId = view.slots[rawSlot] ?: return
        if (view.isPlayerView(player)) {
            onViewClick(player, view, slotId, click)
            return
        }

        val gui = hub.guiDAO.getGUIbyId(view.guiId)
        val config = if (gui == null) null else configAt(player, gui, view.page, slotId)
        if (config == null || !config.behaviour.clickable) return
        if (blocked(player, gui!!, config)) return
        QuestHooks.report(player, "gui", "slot_clicked", mapOf(
            "gui" to view.guiId, "page" to view.page.toString(), "slot" to slotId.toString()))

        if (config.isConfirm) openConfirm(player, gui, view.page, slotId, click, config)
        else succeed(player, gui, view.page, config, click, clicked)
    }

    /**
     * A click in a player view: nothing is charged, traded or run. It only
     * moves the viewer where the click would lead the viewed player (another
     * page, another GUI, closing), still showing that player's values.
     */
    private fun onViewClick(viewer: Player, view: GUIManager.OpenView, slotId: Int, click: ClickType) {
        val subject = Bukkit.getPlayer(view.subject)
        val gui = hub.guiDAO.getGUIbyId(view.guiId)
        val config = if (subject == null || gui == null) null else configAt(subject, gui, view.page, slotId)
        if (config == null || !config.behaviour.clickable) return

        val b = config.behaviour
        val actions = ArrayList<String?>(GuiRules.actionsFor(click, config))
        actions.replaceAll { action -> plugin.placeholderResolver.resolvePlaceholders(action, subject) }
        val move = GuiRules.viewMove(actions, subject!!.name,
            GuiRules.afterClick(b.postUse, b.postUseTarget, gui!!.postUse, gui.postUseTarget, view.page, gui.pages.size))

        if (move is GuiRules.Close) {
            viewer.closeInventory()
        } else if (move is GuiRules.OpenPage) {
            guis.showPage(viewer, subject, gui, move.page)
            playPageTurn(viewer, gui, config, move)
        } else if (move is GuiRules.OpenGui) {
            guis.openView(viewer, subject, move.guiId, move.page)
        }
    }

    /** The GUI's page sound, if this click earns it (see [GuiRules.pageSound]). */
    private fun playPageTurn(player: Player, gui: GUI, config: GUISlotConfig, after: GuiRules.After) {
        val sound = GuiRules.pageSound(after, gui.pageSound, config.sound)
        if (sound != null) player.playSound(player.location, sound, 1f, 1f)
    }

    fun onConfirmClick(player: Player, confirm: ConfirmHolder, rawSlot: Int) {
        if (rawSlot != CONFIRM_YES && rawSlot != CONFIRM_NO) return
        val gui = hub.guiDAO.getGUIbyId(confirm.guiId)
        if (gui == null) {
            player.closeInventory()
            return
        }
        val config = configAt(player, gui, confirm.page, confirm.slotId)
        // "No", or the item changed / is no longer usable while the screen was open: back to the GUI.
        if (rawSlot == CONFIRM_NO || config == null || !config.behaviour.clickable || blocked(player, gui, config)) {
            guis.showPage(player, gui, confirm.page)
            return
        }
        succeed(player, gui, confirm.page, config, confirm.click, player.openInventory.topInventory)
    }

    /** The config the player sees at a slot of a page (its conditions decide which), or null. */
    private fun configAt(player: Player, gui: GUI, page: Int, slotId: Int): GUISlotConfig? {
        val pages = gui.pages
        if (page < 0 || page >= pages.size) return null
        for (slot in pages[page].slots) {
            if (slot.slot_id != slotId) continue
            if (!slot.isActive) return null
            val config = guis.resolveConfig(player, slot)
            return if (config != null && config.isVisible) config else null
        }
        return null
    }

    // ── Cooldown and requirements ───────────────────────────────────────────────

    /** True (after telling the player) if the item is on cooldown or its requirements aren't met. */
    private fun blocked(player: Player, gui: GUI, config: GUISlotConfig): Boolean {
        val b = config.behaviour
        if (b.cooldownId != null && hub.cooldownDAO.isCooldownActive(player, b.cooldownId)) {
            debug(player, gui, config, "stopped: cooldown " + b.cooldownId + " is running")
            onCooldown(player, gui, config)
            return true
        }
        val unmet = GuiRules.firstUnmet(config.checks, b, playerState(player))
        if (unmet != null) {
            debug(player, gui, config, "stopped: needs " + unmet.needed + " " + (if (unmet.id == null) "free slots" else unmet.kind + " " + unmet.id))
            when (unmet.kind) {
                "inventory" -> Utils.error(player, "guis", "error.inventory", "%amount%", unmet.needed.toString())
                // By its name, as in the price lines of the lore (its id if it has none).
                "citem" -> Utils.error(player, "guis", "error.citem", "%amount%", unmet.needed.toString(),
                    "%id%", guis.citemName(unmet.id!!, player))
                else -> Utils.error(player, "guis", "error.currency", "%amount%", unmet.needed.toString(), "%id%", guis.currencyName(unmet.id!!))
            }
            return true
        }
        return false
    }

    /** The item's cooldown commands, else the GUI's, else a message with the time left. */
    private fun onCooldown(player: Player, gui: GUI, config: GUISlotConfig) {
        val own = config.behaviour.cooldownActions
        val actions = if (own.isEmpty()) gui.cooldownActions else own
        if (actions != null && actions.isNotEmpty()) {
            actionHandler.executeActions(player, actions, ActionHandler.SourceType.GUI, gui.guiId, null, where(config) + " · on cooldown")
            return
        }
        val left = hub.cooldownDAO.getRemainingSeconds(player, config.behaviour.cooldownId)
        Utils.error(player, "guis", "error.cooldown", "%time%", left?.toString() ?: "0")
    }

    /** Tells a player in debug mode something about a click on this item. */
    private fun debug(player: Player, gui: GUI, config: GUISlotConfig, what: String) {
        plugin.debugMode.tell(player, DebugFormat.header("gui", gui.guiId, where(config), what))
    }

    fun playerState(player: Player): GuiRules.PlayerState = object : GuiRules.PlayerState {
        override fun freeSlots(): Int {
            var free = 0
            for (item in player.inventory.storageContents) {
                if (item == null || item.type == Material.AIR) free++
            }
            return free
        }

        override fun citemCount(citemId: String): Int = plugin.citemManager.countCitem(player, citemId)

        override fun balance(currency: String): Long = plugin.ecoManager.getCurrencyBalance(player.uniqueId, currency)
    }

    // ── Confirm screen ──────────────────────────────────────────────────────────

    @Suppress("DEPRECATION") // createInventory with a String title, as before
    private fun openConfirm(player: Player, gui: GUI, page: Int, slotId: Int, click: ClickType, config: GUISlotConfig) {
        val title = Utils.parseColorCodeString(plugin.langManager.getMessage("guis", "confirm.title"))
        val screen = Bukkit.createInventory(ConfirmHolder(gui.guiId, page, slotId, click), 27, title)
        screen.setItem(CONFIRM_YES, button(Material.LIME_WOOL, "confirm.true"))
        screen.setItem(CONFIRM_ITEM, guis.buildItem(config, player))
        screen.setItem(CONFIRM_NO, button(Material.RED_WOOL, "confirm.false"))
        guis.switchTo(player) { player.openInventory(screen) }
    }

    @Suppress("DEPRECATION") // setDisplayName, as before
    private fun button(material: Material, langKey: String): ItemStack {
        val item = ItemStack(material)
        val meta = item.itemMeta
        if (meta != null) {
            meta.setDisplayName(Utils.parseColorCodeString(plugin.langManager.getMessage("guis", langKey)))
            item.itemMeta = meta
        }
        return item
    }

    // ── Success ─────────────────────────────────────────────────────────────────

    /**
     * Charges, trades, starts the cooldown, plays the sound, runs the commands,
     * then (next tick) applies the post-use, unless a command already moved the
     * player to another screen (`screen` is what they had open when clicking).
     */
    private fun succeed(player: Player, gui: GUI, page: Int, config: GUISlotConfig, click: ClickType, screen: Inventory) {
        val b = config.behaviour
        charge(player, gui, b)
        give(player, gui, b)
        startCooldown(player, b)

        if (config.sound != null && config.sound.isNotBlank()) {
            player.playSound(player.location, config.sound, 1f, 1f)
        }
        val actions = GuiRules.actionsFor(click, config)
        if (actions.isNotEmpty()) {
            actionHandler.executeActions(player, actions, ActionHandler.SourceType.GUI, gui.guiId, null, where(config) + " · " + click)
        } else {
            debug(player, gui, config, "$click · no commands")
        }

        val after = GuiRules.afterClick(b.postUse, b.postUseTarget, gui.postUse, gui.postUseTarget, page, gui.pages.size)
        plugin.debugMode.tell(player, DebugFormat.note("then: " + describe(after)))
        Bukkit.getScheduler().runTask(plugin, Runnable {
            if (player.openInventory.topInventory !== screen) return@Runnable
            if (after is GuiRules.Close) {
                player.closeInventory()
            } else if (after is GuiRules.OpenPage) {
                guis.showPage(player, gui, after.page)
                playPageTurn(player, gui, config, after)
            } else if (after is GuiRules.OpenGui) {
                guis.openGUI(player, after.guiId)
            } else {
                guis.showPage(player, gui, page) // Redraw
            }
        })
    }

    /** Takes the cost and everything the trade takes (checked just before). */
    private fun charge(player: Player, gui: GUI, b: GUIItemBehaviour) {
        for ((k, v) in GuiRules.charges(b)) {
            val key = k.split(":", limit = 2)
            if ("citem" == key[0]) {
                plugin.citemManager.takeCitem(player, key[1], v.toInt())
            } else {
                plugin.ecoManager.modifyCurrency(player.uniqueId, key[1], v, Operations.TAKE, "gui", gui.guiId)
            }
        }
    }

    /** Gives what the trade gives. */
    private fun give(player: Player, gui: GUI, b: GUIItemBehaviour) {
        for (e in b.trade.give) {
            if (e.isCitem()) {
                plugin.citemManager.addCitem(player, e.id, e.amount)
            } else {
                plugin.ecoManager.modifyCurrency(player.uniqueId, e.id, e.amount.toLong(), Operations.GIVE, "gui", gui.guiId)
            }
        }
    }

    /** Starts the item's cooldown and runs the cooldown's start interaction, as the cooldown action does. */
    private fun startCooldown(player: Player, b: GUIItemBehaviour) {
        if (b.cooldownId == null) return
        hub.cooldownDAO.giveCooldown(player, b.cooldownId)
        val cooldown = hub.cooldownDAO.getCooldown(b.cooldownId)
        val start = cooldown?.start_interaction
        if (start != null && start.isNotBlank()) plugin.interactionManager.triggerInteraction(start, player, null)
    }

    companion object {
        private const val CONFIRM_YES = 11
        private const val CONFIRM_ITEM = 13
        private const val CONFIRM_NO = 15

        /** "slot 13 · config 2": which item of the GUI this is, for debug mode. */
        private fun where(config: GUISlotConfig): String =
            DebugFormat.guiItem(config.slot_id, config.config_id).substring(2) // without its colour

        private fun describe(after: GuiRules.After): String = when (after) {
            is GuiRules.Close -> "close"
            is GuiRules.OpenPage -> "page " + after.page
            is GuiRules.OpenGui -> "gui " + after.guiId
            else -> "redraw"
        }
    }
}
