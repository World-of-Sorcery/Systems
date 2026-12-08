package me.hektortm.wossystems.systems.cosmetic.cmd.sub

import me.hektortm.wosCore.Utils
import me.hektortm.wossystems.command.SubCommand
import me.hektortm.wossystems.command.TabArg
import me.hektortm.wossystems.database.DAOHub
import me.hektortm.wossystems.permission.Permissions
import me.hektortm.wossystems.systems.cosmetic.model.CosmeticType
import org.bukkit.Bukkit
import org.bukkit.command.CommandSender

/**
 * `/cosmetic give|take|set <player> <title|badge> <id>`: one class for the three, they
 * differ only in the operation, its permission, the ownership check and the texts.
 */
class GrantCosmetic(private val hub: DAOHub, private val op: Op) : SubCommand() {

    /**
     * @param usageKey   the usage text when arguments are missing (`set` shows the one of `give`, as before)
     * @param doneKey    the text for the sender
     * @param targetKey  the text for the target when online; `null`: none
     */
    enum class Op(val word: String, val permission: Permissions, val usageKey: String, val doneKey: String, val targetKey: String?) {
        GIVE("give", Permissions.COSMETIC_GIVE, "info.usage.give", "given", "received"),
        TAKE("take", Permissions.COSMETIC_TAKE, "info.usage.take", "taken", null),
        SET("set", Permissions.COSMETIC_SET, "info.usage.give", "set", "set-player"),
    }

    override val name: String
        get() = op.word

    override val permission: Permissions
        get() = op.permission

    override fun arguments(): List<TabArg> = listOf(TabArg.PLAYER, TabArg.of("title", "badge"), TabArg.content("cosmetics"))

    @Suppress("DEPRECATION") // getOfflinePlayer(name), as before
    override fun execute(sender: CommandSender, args: Array<String>) {
        if (args.size < 3) {
            Utils.info(sender, "cosmetics", op.usageKey)
            return
        }
        val target = Bukkit.getOfflinePlayer(args[0])
        val id = args[2]
        val (parsedType, type) = when (args[1]) {
            "title" -> "Title" to CosmeticType.TITLE
            "badge" -> "Badge" to CosmeticType.BADGE
            else -> {
                Utils.error(sender, "cosmetics", "error.invalid-type")
                return
            }
        }
        val dao = hub.cosmeticsDAO

        if (!dao.cosmeticExists(type, id)) {
            Utils.error(sender, "cosmetics", "error.exists", "%type%", parsedType)
            return
        }
        when (op) {
            Op.GIVE -> if (dao.hasCosmetic(target.uniqueId, type, id)) {
                Utils.info(sender, "cosmetics", "info.has", "%player%", target.name, "%type%", parsedType)
                return
            }
            Op.TAKE -> if (!dao.hasCosmetic(target.uniqueId, type, id)) {
                Utils.info(sender, "cosmetics", "info.has-not", "%player%", target.name, "%type%", parsedType)
                return
            }
            Op.SET -> {}
        }
        when (op) {
            Op.GIVE -> dao.giveCosmetic(type, id, target.uniqueId)
            Op.TAKE -> dao.takeCosmetic(type, id, target.uniqueId)
            Op.SET -> dao.setCosmetic(type, id, target.uniqueId)
        }
        val display = Utils.parseColorCodeString(dao.getCosmeticDisplay(type, id))
        Utils.success(sender, "cosmetics", op.doneKey, "%player%", target.name, "%type%", parsedType, "%display%", display)
        val online = target.player
        if (op.targetKey != null && online != null) {
            Utils.success(online, "cosmetics", op.targetKey, "%type%", parsedType, "%display%", display)
        }
    }
}
