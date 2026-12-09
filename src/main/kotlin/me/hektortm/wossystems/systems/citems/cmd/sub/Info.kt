package me.hektortm.wossystems.systems.citems.cmd.sub

import me.hektortm.wosCore.Utils
import me.hektortm.wossystems.WoSSystems
import me.hektortm.wossystems.command.SubCommand
import me.hektortm.wossystems.permission.PermissionUtil
import me.hektortm.wossystems.permission.Permissions
import me.hektortm.wossystems.systems.citems.CitemRules
import me.hektortm.wossystems.systems.citems.CitemValues
import me.hektortm.wossystems.systems.citems.FrozenValues
import me.hektortm.wossystems.systems.citems.Keys
import net.kyori.adventure.text.minimessage.MiniMessage
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder
import org.bukkit.Bukkit
import org.bukkit.command.CommandSender
import org.bukkit.entity.Player
import org.bukkit.inventory.ItemStack
import org.bukkit.inventory.meta.ItemMeta
import org.bukkit.persistence.PersistentDataContainer
import org.bukkit.persistence.PersistentDataType
import java.util.UUID

class Info : SubCommand() {
    override val name: String
        get() = "info"

    override val permission: Permissions
        get() = Permissions.CITEM_INFO

    override fun execute(sender: CommandSender, args: Array<String>) {
        if (!PermissionUtil.isPlayer(sender)) return
        val p = sender as Player
        val item = p.inventory.itemInMainHand

        // An empty hand has no meta.
        val meta = item.itemMeta
        if (meta == null) {
            Utils.error(sender, "citems", "error.holding-item")
            return
        }

        val data = meta.persistentDataContainer
        val itemId = data.get(Keys.ID.get(), PersistentDataType.STRING)
        val mm = MiniMessage.miniMessage()

        val url = "$PORTAL_URL/dashboard/gamedesign/citems/$itemId"

        p.sendMessage(mm.deserialize("<green>Item Information:"))
        p.sendMessage(mm.deserialize("<gray>Material: <white><material>", Placeholder.unparsed("material", item.type.name)))

        // Any item can be looked at; only a custom item has an id (and a page in the portal).
        if (itemId == null) {
            p.sendMessage(mm.deserialize("<gray>Identifier: <white>None <gray>(not a custom item)"))
        } else {
            p.sendMessage(mm.deserialize(
                "<gray>Identifier: <click:open_url:'<url>'>" +
                    "<hover:show_text:'<green>Click to open CItem'><yellow><underlined><id></underlined></yellow></hover>" +
                    "</click>",
                Placeholder.parsed("url", url),
                Placeholder.unparsed("id", itemId),
            ))
        }

        for (line in CitemInfoLines.lines(facts(item, meta, data))) p.sendMessage(mm.deserialize(line))
    }

    @Suppress("DEPRECATION") // isHideTooltip, as before
    private fun facts(item: ItemStack, meta: ItemMeta, data: PersistentDataContainer) = CitemInfoFacts(
        // Undroppable and unusable are written as given, also when false: read the value, not the key.
        undroppable = flag(data, Keys.UNDROPPABLE),
        unusable = flag(data, Keys.UNUSABLE),
        unplaceable = flag(data, Keys.UNPLACEABLE),
        unwearable = flag(data, Keys.UNWEARABLE),
        unstashable = flag(data, Keys.UNSTASHABLE),
        hideFlags = meta.itemFlags.isNotEmpty(),
        placeable = data.get(Keys.PLACEABLE.get(), PersistentDataType.INTEGER) ?: CitemRules.PLACE_NONE,
        frozen = flag(data, Keys.FROZEN),
        frozenValues = FrozenValues.read(text(data, Keys.FROZEN_VALUES)),
        values = values(data),
        model = meta.itemModel?.toString(),
        tooltipStyle = meta.tooltipStyle?.toString(),
        hiddenTooltip = meta.isHideTooltip,
        wand = flag(data, Keys.WAND),
        wandOwner = text(data, Keys.WAND_OWNER)?.let(::ownerName),
        magic = text(data, Keys.MAGIC),
        components = components(item),
        leftAction = text(data, Keys.LEFT_ACTION),
        rightAction = text(data, Keys.RIGHT_ACTION),
        placedAction = text(data, Keys.PLACED_ACTION),
        bright = flag(data, Keys.BRIGHT),
        portalUrl = PORTAL_URL,
    )

    /** The citem's values with this copy's number: "3 / 5", or "3" without a max. */
    private fun values(data: PersistentDataContainer): List<Pair<String, String>> {
        val numbers = CitemValues.readNumbers(text(data, Keys.VALUES))
        return WoSSystems.getInstance().citemManager.valueDefs(text(data, Keys.ID)).values.map { def ->
            val n = CitemValues.current(numbers, def)
            def.name to if (def.max == null) "$n" else "$n / ${def.max}"
        }
    }

    private fun flag(data: PersistentDataContainer, key: Keys) = true == data.get(key.get(), PersistentDataType.BOOLEAN)

    private fun text(data: PersistentDataContainer, key: Keys) = data.get(key.get(), PersistentDataType.STRING)

    /** A wand owner's name; the UUID as stored when it is not a UUID or the name is unknown. */
    private fun ownerName(uuid: String): String {
        val id = try {
            UUID.fromString(uuid)
        } catch (e: IllegalArgumentException) {
            return uuid
        }
        return Bukkit.getOfflinePlayer(id).name ?: uuid
    }

    /**
     * The data components set on the item beyond its material's defaults (what the portal's
     * components editor and the item's own fields put there), without the ones shown above
     * (the tags live in custom_data; model, tooltip style and hidden tooltip have their own line).
     */
    private fun components(item: ItemStack): List<String> = item.dataTypes
        .filter { item.isDataOverridden(it) }
        .map { it.key().asString() }
        .filterNot { it in SHOWN_ELSEWHERE }
        .sorted()

    private companion object {
        /** The portal, where the identifier and the action ids link to. */
        const val PORTAL_URL = "https://admin.worldofsorcery.com"

        val SHOWN_ELSEWHERE = setOf(
            "minecraft:custom_data", "minecraft:item_model", "minecraft:tooltip_style", "minecraft:tooltip_display",
        )
    }
}
