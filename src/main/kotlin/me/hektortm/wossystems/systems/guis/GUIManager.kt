package me.hektortm.wossystems.systems.guis

import com.destroystokyo.paper.profile.ProfileProperty
import com.google.gson.JsonParser
import io.papermc.paper.datacomponent.DataComponentTypes
import io.papermc.paper.datacomponent.item.DyedItemColor
import me.hektortm.wosCore.Utils
import me.hektortm.wossystems.WoSSystems
import me.hektortm.wossystems.action.ActionHandler
import me.hektortm.wossystems.condition.ConditionHandler
import me.hektortm.wossystems.database.DAOHub
import me.hektortm.wossystems.systems.debug.DebugFormat
import me.hektortm.wossystems.systems.guis.model.BackgroundRule
import me.hektortm.wossystems.systems.guis.model.GUI
import me.hektortm.wossystems.systems.guis.model.GUIItemBehaviour
import me.hektortm.wossystems.systems.guis.model.GUIPage
import me.hektortm.wossystems.systems.guis.model.GUISlot
import me.hektortm.wossystems.systems.guis.model.GUISlotConfig
import me.hektortm.wossystems.util.Parsers
import org.bukkit.Bukkit
import org.bukkit.ChatColor
import org.bukkit.Material
import org.bukkit.NamespacedKey
import org.bukkit.enchantments.Enchantment
import org.bukkit.entity.Player
import org.bukkit.event.EventHandler
import org.bukkit.event.Listener
import org.bukkit.event.inventory.InventoryClickEvent
import org.bukkit.event.inventory.InventoryCloseEvent
import org.bukkit.event.inventory.InventoryDragEvent
import org.bukkit.event.player.PlayerQuitEvent
import org.bukkit.inventory.Inventory
import org.bukkit.inventory.InventoryHolder
import org.bukkit.inventory.ItemFlag
import org.bukkit.inventory.ItemStack
import org.bukkit.inventory.meta.ItemMeta
import org.bukkit.inventory.meta.SkullMeta
import java.nio.charset.StandardCharsets
import java.util.Locale
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.logging.Level

/**
 * Opens GUIs and draws them: each page's items (static at their slots, or fluid
 * in order without gaps), and keeps what each player has open so clicks map back
 * to the right item. Clicks themselves are handled by [GUIClickHandler].
 */
@Suppress("DEPRECATION") // legacy-text titles, names and lore, as before
class GUIManager(private val hub: DAOHub) : Listener {

    private val plugin: WoSSystems = WoSSystems.getPlugin(WoSSystems::class.java)
    private val conditions: ConditionHandler = plugin.conditionHandler
    private val actionHandler: ActionHandler = ActionHandler(hub)
    private val clicks: GUIClickHandler = GUIClickHandler(this, hub, actionHandler)
    private val heads = HeadProfiles(plugin)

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
        val inventory = Bukkit.createInventory(holder, gui.size * 9, titleWith(gui, background, Text(player, raw)))
        holder.attach(inventory)

        val items = pageItems(player, pages[page], raw)
        val layout = GuiRules.layout(ArrayList(items.keys), inventory.size, gui.isFluid)
        layout.forEach { (at, slot) -> inventory.setItem(at, items[slot]) }

        views[viewer.uniqueId] = OpenView(gui.guiId, page, layout, inventory, player.uniqueId, background, override)
        return inventory
    }

    /** The items a page shows to `player`, by the slot they're configured at. */
    private fun pageItems(player: Player, page: GUIPage, raw: Boolean): Map<Int, ItemStack> {
        val items = HashMap<Int, ItemStack>()
        for (slot in page.slots) {
            if (!slot.isActive) continue
            val config = resolveConfig(player, slot)
            if (config == null || !config.isVisible) continue
            items[slot.slot_id] = buildItem(config, player, raw)
        }
        return items
    }

    // ── Live refresh ────────────────────────────────────────────────────────────

    /**
     * Starts the once-a-second refresh of open GUI pages that show a cooldown
     * placeholder, so the countdown runs without reopening.
     */
    fun startRefresh() {
        Bukkit.getScheduler().runTaskTimer(plugin, Runnable { refreshCooldownPages() }, 20L, 20L)
    }

    private fun refreshCooldownPages() {
        views.forEach { (viewerId, view) ->
            val viewer = Bukkit.getPlayer(viewerId)
            // Not while another screen (the confirm screen) is in front of it.
            if (viewer == null || viewer.openInventory.topInventory !== view.inventory) return@forEach
            val subject = Bukkit.getPlayer(view.subject)
            val gui = hub.guiDAO.getGUIbyId(view.guiId)
            if (subject == null || gui == null || view.page >= gui.pages.size) return@forEach
            val page = gui.pages[view.page]
            // A GUI with background rules is checked every second too (the title only changes when the choice does);
            // without a cooldown on the page only the background is worked out, the items stay as they are.
            if (GuiRules.showsCooldown(pageTexts(page))) redrawInPlace(viewer, subject, gui, page, view)
            else if (gui.backgroundRules.isNotEmpty()) refreshBackground(viewer, subject, gui, view)
        }
    }

    /**
     * Every text of a page that is drawn with placeholders: each config's name
     * and lore, and the name and lore of a custom item used as the look.
     */
    private fun pageTexts(page: GUIPage): List<String?> {
        val texts = ArrayList<String?>()
        for (slot in page.slots) {
            for (config in slot.configs) {
                texts.add(config.display_name)
                texts.add(config.lore)
                val citemId = config.behaviour.citemId
                if (citemId != null) texts.addAll(plugin.citemManager.templates(hub.citemDAO.getCitem(citemId)))
            }
        }
        return texts
    }

    /**
     * Draws the page again into the inventory the viewer has open (no reopen,
     * no open / close actions); only items that changed are set.
     */
    private fun redrawInPlace(viewer: Player, subject: Player, gui: GUI, page: GUIPage, view: OpenView) {
        val inventory = view.inventory
        val items = pageItems(subject, page, plugin.debugMode.isOn(viewer))
        val layout = GuiRules.layout(ArrayList(items.keys), inventory.size, gui.isFluid)
        for (at in 0 until inventory.size) {
            val slot = layout[at]
            val item = if (slot == null) null else items[slot]
            if (inventory.getItem(at) != item) inventory.setItem(at, item)
        }
        val background = backgroundFor(subject, gui, view.override)
        if (background != view.background) {
            viewer.openInventory.title = titleWith(gui, background, Text(subject, plugin.debugMode.isOn(viewer)))
        }
        views[viewer.uniqueId] = OpenView(view.guiId, view.page, layout, inventory, view.subject, background, view.override)
    }

    /** Works out the background again and changes the title only if the choice changed; items are not touched. */
    private fun refreshBackground(viewer: Player, subject: Player, gui: GUI, view: OpenView) {
        val background = backgroundFor(subject, gui, view.override)
        if (background == view.background) return
        viewer.openInventory.title = titleWith(gui, background, Text(subject, plugin.debugMode.isOn(viewer)))
        views[viewer.uniqueId] = OpenView(view.guiId, view.page, view.slots, view.inventory, view.subject, background, view.override)
    }

    // ── Backgrounds ─────────────────────────────────────────────────────────────

    /**
     * Sets the background of the GUI the player has open, from the `background` action:
     * `default` goes back to the GUI's own (and its rules), a glyph id forces that one.
     * A glyph that is not a background for this GUI's row count is ignored and logged.
     */
    fun setBackground(player: Player, glyphIdOrDefault: String) {
        val view = views[player.uniqueId]
        val gui = if (view == null) null else hub.guiDAO.getGUIbyId(view.guiId)
        if (gui == null) return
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
        val next = OpenView(view!!.guiId, view.page, view.slots, view.inventory, view.subject, view.background, override)
        views[player.uniqueId] = next
        // Only while this GUI is the screen in front: else the next draw uses the override.
        if (player.openInventory.topInventory !== view.inventory) return
        val subject = Bukkit.getPlayer(view.subject) ?: return
        val background = backgroundFor(subject, gui, override)
        if (background != view.background) {
            player.openInventory.title = titleWith(gui, background, Text(subject, plugin.debugMode.isOn(player)))
            views[player.uniqueId] = OpenView(next.guiId, next.page, next.slots, next.inventory, next.subject, background, override)
        }
    }

    /** The glyph id of the background to draw now (override, first passing rule, the GUI's own), or null for none. */
    private fun backgroundFor(subject: Player, gui: GUI, override: String?): String? {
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

    /** The title with the background's prefix in front, or just the title. */
    private fun titleWith(gui: GUI, backgroundId: String?, text: Text): String {
        val title = text.line(gui.title)
        val g = if (backgroundId == null) null else hub.glyphDAO.get(backgroundId)
        val prefix = if (g == null) null else GuiBackground.titlePrefix(g)
        return if (prefix == null) title else Utils.parseColorCodeString(prefix) + title
    }

    fun viewOf(player: Player): OpenView? = views[player.uniqueId]

    /** The first config whose conditions pass for this player, or null if none match. */
    fun resolveConfig(player: Player, slot: GUISlot): GUISlotConfig? {
        for (config in slot.configs) {
            val conds = config.conditions
            if (conds.isEmpty()) return config
            val passes = if ("one".equals(config.matchtype, ignoreCase = true)) {
                conds.any { conditions.evaluate(player, it, null) }
            } else {
                conditions.checkConditions(player, conds, null)
            }
            if (passes) return config
        }
        return null
    }

    // ── Events ──────────────────────────────────────────────────────────────────

    @EventHandler
    fun onInventoryClick(event: InventoryClickEvent) {
        val player = event.whoClicked as? Player ?: return
        val holder = event.inventory.holder
        if (holder is GUIClickHandler.ConfirmHolder) {
            event.isCancelled = true
            clicks.onConfirmClick(player, holder, event.rawSlot)
        } else if (holder is GUIHolder) {
            event.isCancelled = true
            clicks.onClick(player, event.inventory, event.rawSlot, event.click)
        }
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

    // ── Items ───────────────────────────────────────────────────────────────────

    /**
     * The item a config shows to a player: a custom item or a material (head,
     * colour, lore, cost line …), with the placeholders in its name and lore filled in.
     */
    fun buildItem(config: GUISlotConfig, player: Player): ItemStack = buildItem(config, player, plugin.debugMode.isOn(player))

    /**
     * @param raw debug mode: the placeholders in names and lore stay as written,
     *            and a last lore line says which slot and config the item is
     */
    private fun buildItem(config: GUISlotConfig, player: Player, raw: Boolean): ItemStack {
        val b = config.behaviour
        var citem = if (b.citemId == null) null else hub.citemDAO.getCitem(b.citemId)
        if (!raw) citem = plugin.citemManager.personalize(citem, player)
        val text = Text(player, raw)
        val item = if (citem != null) citemLook(citem, config, text) else materialLook(config, text)
        item.amount = maxOf(1, config.amount)
        if (raw) addDebugLine(item, config)
        return item
    }

    private fun addDebugLine(item: ItemStack, config: GUISlotConfig) {
        val meta = item.itemMeta ?: return
        val lore = if (meta.lore == null) ArrayList() else ArrayList(meta.lore!!)
        lore.add(DebugFormat.guiItem(config.slot_id, config.config_id))
        meta.lore = lore
        item.itemMeta = meta
    }

    /**
     * A custom item as the look: its model and data. Its name, unless set to use
     * the config's display name; its lore, the config's, or both, as set.
     */
    private fun citemLook(item: ItemStack, config: GUISlotConfig, text: Text): ItemStack {
        val meta = item.itemMeta ?: return item
        val b = config.behaviour
        val configName = if (config.display_name == null) null else text.line(config.display_name)
        val name = GuiRules.citemName(if (meta.hasDisplayName()) meta.displayName else null, configName, b.citemName)
        if (name != null) meta.setDisplayName(name)

        val configLore = text.lines(parseLore(config.lore))
        val itemLore: List<String> = meta.lore ?: listOf()
        setLore(meta, GuiRules.citemLore(itemLore, configLore, b.citemLore), b, text.player)
        applyTooltip(meta, config, text) // set on the config: overrides the custom item's
        item.itemMeta = meta
        return item
    }

    private fun materialLook(config: GUISlotConfig, text: Text): ItemStack {
        var material = if (config.material == null) null else Material.getMaterial(config.material.uppercase(Locale.ROOT))
        if (material == null) {
            plugin.writeLog("GUIManager", Level.WARNING, "GUI " + config.gui_id + ": unknown material '" + config.material + "', showing PAPER")
            material = Material.PAPER
        }
        val item = ItemStack(material)

        val meta = item.itemMeta
        if (meta != null) {
            if (meta is SkullMeta) applySkin(meta, config, text)
            applyMeta(meta, config, text)
            item.itemMeta = meta
        }

        if (config.color != null && config.color.isNotBlank()) {
            // A colour that isn't #RRGGBB is left out: the GUI must still open.
            val color = Parsers.hexToBukkitColor(config.color.trim { it <= ' ' })
            if (color == null) {
                plugin.writeLog("GUIManager", Level.WARNING, "GUI " + config.gui_id + ": invalid color '" + config.color + "', ignored")
            } else {
                item.setData(DataComponentTypes.DYED_COLOR, DyedItemColor.dyedItemColor(color))
            }
        }
        return item
    }

    /**
     * A player head's skin: the head value (placeholders filled in) is a texture
     * URL / base64 value or a player name ({player_name}: the viewer's own head);
     * without one, the legacy base64 in model.
     */
    private fun applySkin(meta: SkullMeta, config: GUISlotConfig, text: Text) {
        val head = config.behaviour.headTexture
        val skin = if (head != null) {
            GuiRules.headSkin(text.plain(head))
        } else if (config.model == null || config.model.isBlank()) {
            null
        } else {
            GuiRules.Texture(config.model.trim { it <= ' ' })
        }
        if (skin is GuiRules.Owner) {
            meta.playerProfile = heads.profile(skin.name)
        } else if (skin is GuiRules.Texture) {
            // The same texture gives the same profile, so a redrawn head counts as unchanged.
            val profile = Bukkit.createProfile(UUID.nameUUIDFromBytes(skin.value.toByteArray(StandardCharsets.UTF_8)))
            profile.setProperty(ProfileProperty("textures", skin.value))
            meta.playerProfile = profile
        }
    }

    private fun applyMeta(meta: ItemMeta, config: GUISlotConfig, text: Text) {
        if (config.display_name != null) {
            meta.setDisplayName(text.line(config.display_name))
        }
        setLore(meta, text.lines(parseLore(config.lore)), config.behaviour, text.player)

        // A player head's model field held its skin before head textures; other items use it as the item model.
        if (meta !is SkullMeta) {
            val model = key(config, "model", text.plain(config.model), "wos")
            if (model != null) meta.itemModel = model
        }
        applyTooltip(meta, config, text)
        if (config.isEnchanted) meta.addEnchant(Enchantment.UNBREAKING, 1, true)
        meta.addItemFlags(
            ItemFlag.HIDE_ATTRIBUTES,
            ItemFlag.HIDE_ENCHANTS,
            ItemFlag.HIDE_UNBREAKABLE,
            ItemFlag.HIDE_ADDITIONAL_TOOLTIP,
            ItemFlag.HIDE_DESTROYS,
            ItemFlag.HIDE_ARMOR_TRIM,
            ItemFlag.HIDE_PLACED_ON,
            ItemFlag.HIDE_STORED_ENCHANTS,
            ItemFlag.HIDE_DYE,
        )
    }

    /** "hide" (or "hidden") hides the tooltip; anything else is a tooltip style ("ns:key", else wos:key). */
    private fun applyTooltip(meta: ItemMeta, config: GUISlotConfig, text: Text) {
        val tooltip = text.plain(config.tooltip)
        if (GuiRules.hidesTooltip(tooltip)) {
            meta.isHideTooltip = true
            return
        }
        val style = key(config, "tooltip", tooltip, "wos")
        if (style != null) meta.tooltipStyle = style
    }

    /** The value as a resource key, or null (with a warning if it was set but isn't a valid key). */
    private fun key(config: GUISlotConfig, field: String, value: String?, defaultNamespace: String): NamespacedKey? {
        val key = GuiRules.resourceKey(value, defaultNamespace)
        if (key == null) {
            if (value != null && value.isNotBlank()) {
                plugin.writeLog("GUIManager", Level.WARNING, "GUI " + config.gui_id + ": invalid " + field + " '" + value + "', ignored")
            }
            return null
        }
        return NamespacedKey(key.namespace, key.path)
    }

    /**
     * Colours and fills in the placeholders of an item's text, for one player.
     * In debug mode (`asWritten`) the texts a player reads keep their
     * placeholders; what decides the item's look is still filled in.
     */
    private inner class Text(val player: Player, private val asWritten: Boolean) {

        /** Placeholders only, no colours (a model or tooltip key, a head). */
        fun plain(raw: String?): String? = plugin.placeholderResolver.resolvePlaceholders(raw, player)

        fun line(raw: String?): String =
            Utils.parseColorCodeString(if (asWritten) raw else plugin.placeholderResolver.resolvePlaceholders(raw, player))

        /** A lore value with line breaks (like {citems.lore:id}) becomes several lines. */
        fun lines(raw: List<String>): List<String> {
            val lines = ArrayList<String?>(if (asWritten) raw else plugin.placeholderResolver.resolveLines(raw, player))
            return lines.map { Utils.parseColorCodeString(it) }
        }
    }

    /** Sets the lore, with the cost / trade price lines the item shows. */
    private fun setLore(meta: ItemMeta, lore: List<String>, b: GUIItemBehaviour, player: Player) {
        val formats = GuiRules.PriceFormats(message("cost"), message("cost-unmet"),
            message("price-header"), message("price-entry"), message("price-entry-unmet"),
            message("reward-header"), message("reward-entry"))
        val withPrice = GuiRules.loreWithPrice(lore, b, formats, clicks.playerState(player), { id -> citemName(id, player) }, { currencyName(it) })
        meta.lore = withPrice.ifEmpty { null }
    }

    /**
     * The name a custom item is listed by in a price line: its display name
     * (placeholders filled in) without its colours, so the line keeps its own
     * colour. Its id if the item doesn't exist or has no name.
     */
    fun citemName(citemId: String, player: Player): String {
        val item = plugin.citemManager.personalize(hub.citemDAO.getCitem(citemId), player)
        val meta = item?.itemMeta
        if (meta == null || !meta.hasDisplayName()) return citemId
        val name = ChatColor.stripColor(meta.displayName)
        return if (name == null || name.isBlank()) citemId else name.trim { it <= ' ' }
    }

    /**
     * The name a currency is listed by in a price line and in the "not enough"
     * message: its name without colours, its id if it doesn't exist or has none.
     */
    fun currencyName(currencyId: String): String {
        val currency = hub.economyDAO.getCurrencies()[currencyId]
        val name = if (currency?.name == null) null else ChatColor.stripColor(Utils.parseColorCodeString(currency.name))
        return if (name == null || name.isBlank()) currencyId else name.trim { it <= ' ' }
    }

    private fun message(key: String): String = Utils.parseColorCodeString(plugin.langManager.getMessage("guis", key))

    /** The lore as saved (a JSON array), as a mutable list. */
    private fun parseLore(raw: String?): MutableList<String> {
        if (raw == null || raw.isBlank()) return ArrayList()
        // wos-api delivers lore as a JSON array — parse it properly so lines keep
        // their commas and lose the quotes. Fall back to the legacy "[a, b]" split.
        try {
            val json = JsonParser.parseString(raw)
            if (json.isJsonArray) {
                val lines = ArrayList<String>()
                for (line in json.asJsonArray) lines.add(line.asString)
                return lines
            }
        } catch (ignored: Exception) {
            // not JSON — legacy format below
        }
        return raw.replace("[", "").replace("]", "").split(",")
            .map { it.trim { c -> c <= ' ' } }
            .filter { it.isNotEmpty() }
            .toMutableList()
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
