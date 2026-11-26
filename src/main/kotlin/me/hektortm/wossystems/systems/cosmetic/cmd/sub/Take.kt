package me.hektortm.wossystems.systems.cosmetic.cmd.sub

import me.hektortm.wosCore.Utils
import me.hektortm.wossystems.command.SubCommand
import me.hektortm.wossystems.command.TabArg
import me.hektortm.wossystems.database.DAOHub
import me.hektortm.wossystems.permission.Permissions
import me.hektortm.wossystems.systems.cosmetic.model.CosmeticType
import org.bukkit.Bukkit
import org.bukkit.command.CommandSender

class Take(private val hub: DAOHub) : SubCommand() {

    override val name: String
        get() = "take"

    override val permission: Permissions
        get() = Permissions.COSMETIC_TAKE

    override fun arguments(): List<TabArg> = listOf(TabArg.PLAYER, TabArg.of("title", "badge"), TabArg.content("cosmetics"))

    @Suppress("DEPRECATION") // getOfflinePlayer(name), as before
    override fun execute(sender: CommandSender, args: Array<String>) {
        if (args.size < 3) {
            Utils.info(sender, "cosmetics", "info.usage.take")
            return
        }
        val target = Bukkit.getOfflinePlayer(args[0])
        val id = args[2]
        val (parsedType, cType) = when (args[1]) {
            "title" -> "Title" to CosmeticType.TITLE
            "badge" -> "Badge" to CosmeticType.BADGE
            else -> {
                Utils.error(sender, "cosmetics", "error.invalid-type")
                return
            }
        }

        if (!hub.cosmeticsDAO.cosmeticExists(cType, id)) {
            Utils.error(sender, "cosmetics", "error.exists", "%type%", parsedType)
            return
        }
        if (!hub.cosmeticsDAO.hasCosmetic(target.uniqueId, cType, id)) {
            Utils.info(sender, "cosmetics", "info.has-not", "%player%", target.name, "%type%", parsedType)
            return
        }
        hub.cosmeticsDAO.takeCosmetic(cType, id, target.uniqueId)
        Utils.success(
            sender, "cosmetics", "taken",
            "%player%", target.name,
            "%type%", parsedType,
            "%display%", Utils.parseColorCodeString(hub.cosmeticsDAO.getCosmeticDisplay(cType, id)),
        )
    }
}
