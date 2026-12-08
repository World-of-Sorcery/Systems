package me.hektortm.wossystems.systems.citems.cmd.sub

import me.hektortm.wosCore.Utils
import me.hektortm.wossystems.command.SubCommand
import me.hektortm.wossystems.permission.PermissionUtil
import me.hektortm.wossystems.permission.Permissions
import me.hektortm.wossystems.systems.citems.Keys
import net.kyori.adventure.text.minimessage.MiniMessage
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder
import org.bukkit.command.CommandSender
import org.bukkit.entity.Player
import org.bukkit.persistence.PersistentDataType

class Info : SubCommand() {
    override val name: String
        get() = "info"

    override val permission: Permissions
        get() = Permissions.CITEM_INFO

    @Suppress("DEPRECATION") // isHideTooltip, as before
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

        val url = "https://admin.worldofsorcery.com/dashboard/gamedesign/citems/$itemId"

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

        val undroppable = data.has(Keys.UNDROPPABLE.get(), PersistentDataType.BOOLEAN)
        val unusable = data.has(Keys.UNUSABLE.get(), PersistentDataType.BOOLEAN)
        val hasHideFlags = meta.itemFlags.isNotEmpty()

        p.sendMessage(mm.deserialize("<gray>Flags:"))
        p.sendMessage(mm.deserialize(" <gray>- <yellow>Undroppable: <white>" + (if (undroppable) "Yes" else "No")))
        p.sendMessage(mm.deserialize(" <gray>- <yellow>Unusable: <white>" + (if (unusable) "Yes" else "No")))
        p.sendMessage(mm.deserialize(" <gray>- <yellow>Unplaceable: <white>" +
            (if (data.has(Keys.UNPLACEABLE.get(), PersistentDataType.BOOLEAN)) "Yes" else "No")))
        p.sendMessage(mm.deserialize(" <gray>- <yellow>Hide Flags: <white>" + (if (hasHideFlags) "Yes" else "No")))

        val modelKey = meta.itemModel
        val tooltip = meta.tooltipStyle
        val hiddenTooltip = meta.isHideTooltip

        p.sendMessage(mm.deserialize("<gray>Model: <white>" + (modelKey?.toString() ?: "None")))
        p.sendMessage(mm.deserialize("<gray>Tooltip Style: <white>" + (tooltip?.toString() ?: "None")))
        p.sendMessage(mm.deserialize("<gray>Hidden Tooltip: <white>" + (if (hiddenTooltip) "Yes" else "No")))

        val leftAction = data.get(Keys.LEFT_ACTION.get(), PersistentDataType.STRING)
        val rightAction = data.get(Keys.RIGHT_ACTION.get(), PersistentDataType.STRING)
        val placedAction = data.get(Keys.PLACED_ACTION.get(), PersistentDataType.STRING)

        p.sendMessage(mm.deserialize("<gray>Actions:"))
        p.sendMessage(mm.deserialize(" <gray>- <yellow>Left-Click Action: <white>" + (leftAction ?: "None")))
        p.sendMessage(mm.deserialize(" <gray>- <yellow>Right-Click Action: <white>" + (rightAction ?: "None")))
        p.sendMessage(mm.deserialize(" <gray>- <yellow>Placed Action: <white>" + (placedAction ?: "None")))
    }
}
