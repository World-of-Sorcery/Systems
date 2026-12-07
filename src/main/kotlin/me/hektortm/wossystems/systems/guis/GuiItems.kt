package me.hektortm.wossystems.systems.guis

import com.destroystokyo.paper.profile.ProfileProperty
import com.google.gson.JsonParser
import io.papermc.paper.datacomponent.DataComponentTypes
import io.papermc.paper.datacomponent.item.DyedItemColor
import me.hektortm.wosCore.Utils
import me.hektortm.wossystems.WoSSystems
import me.hektortm.wossystems.condition.ConditionHandler
import me.hektortm.wossystems.database.DAOHub
import me.hektortm.wossystems.systems.debug.DebugFormat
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
import org.bukkit.inventory.ItemFlag
import org.bukkit.inventory.ItemStack
import org.bukkit.inventory.meta.ItemMeta
import org.bukkit.inventory.meta.SkullMeta
import java.nio.charset.StandardCharsets
import java.util.Locale
import java.util.UUID
import java.util.logging.Level
import org.bukkit.plugin.java.JavaPlugin

/**
 * The items of a GUI page as one player sees them: which config of a slot shows (its
 * conditions), and its look (a custom item or a material, head, colour, model, tooltip),
 * name and lore with placeholders filled in and the price lines of its cost and trade.
 */
@Suppress("DEPRECATION") // legacy-text names and lore, as before
class GuiItems(private val hub: DAOHub) {

    private val plugin: WoSSystems = JavaPlugin.getPlugin(WoSSystems::class.java)
    private val conditions: ConditionHandler = plugin.conditionHandler
    private val heads = HeadProfiles(plugin)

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

    /** The items a page shows to `player`, by the slot they're configured at. */
    fun pageItems(player: Player, page: GUIPage, raw: Boolean): Map<Int, ItemStack> {
        val items = HashMap<Int, ItemStack>()
        for (slot in page.slots) {
            if (!slot.isActive) continue
            val config = resolveConfig(player, slot)
            if (config == null || !config.isVisible) continue
            items[slot.slot_id] = buildItem(config, player, raw)
        }
        return items
    }

    /**
     * The item a config shows to a player: a custom item or a material (head,
     * colour, lore, cost line …), with the placeholders in its name and lore filled in.
     */
    fun buildItem(config: GUISlotConfig, player: Player): ItemStack = buildItem(config, player, plugin.debugMode.isOn(player))

    /**
     * @param raw debug mode: the placeholders in names and lore stay as written,
     *            and a last lore line says which slot and config the item is
     */
    fun buildItem(config: GUISlotConfig, player: Player, raw: Boolean): ItemStack {
        val b = config.behaviour
        var citem = if (b.citemId == null) null else hub.citemDAO.getCitem(b.citemId)
        if (!raw) citem = plugin.citemManager.personalize(citem, player)
        val text = Text(player, raw)
        val item = if (citem != null) citemLook(citem, config, text) else materialLook(config, text)
        item.amount = maxOf(1, config.amount)
        if (raw) addDebugLine(item, config)
        return item
    }

    /** A title line: colour codes, and the placeholders filled in for `player` unless `asWritten` (debug mode). */
    fun line(raw: String?, player: Player, asWritten: Boolean): String = Text(player, asWritten).line(raw)

    /** What the requirements of a click look at: the player's free slots, custom items and balances. */
    fun playerState(player: Player): GuiRules.PlayerState = object : GuiRules.PlayerState {
        override fun freeSlots(): Int = player.inventory.storageContents.count { it == null || it.type == Material.AIR }

        override fun citemCount(citemId: String): Int = plugin.citemManager.countCitem(player, citemId)

        override fun balance(currency: String): Long = plugin.ecoManager.getCurrencyBalance(player.uniqueId, currency)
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
        val withPrice = GuiRules.loreWithPrice(lore, b, formats, playerState(player), { id -> citemName(id, player) }, { currencyName(it) })
        meta.lore = withPrice.ifEmpty { null }
    }

    private fun message(key: String): String = Utils.parseColorCodeString(plugin.langManager.getMessage("guis", key))

    private companion object {
        /** The lore as saved (a JSON array), as a mutable list. */
        fun parseLore(raw: String?): MutableList<String> {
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
    }
}
