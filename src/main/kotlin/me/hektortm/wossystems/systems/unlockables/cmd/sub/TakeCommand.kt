package me.hektortm.wossystems.systems.unlockables.cmd.sub

import me.hektortm.wosCore.Utils
import me.hektortm.wossystems.WoSSystems
import me.hektortm.wossystems.command.SubCommand
import me.hektortm.wossystems.command.TabArg
import me.hektortm.wossystems.database.DAOHub
import me.hektortm.wossystems.permission.Permissions
import me.hektortm.wossystems.systems.unlockables.UnlockableManager
import me.hektortm.wossystems.util.Operations
import org.bukkit.Bukkit
import org.bukkit.command.CommandSender
import org.bukkit.entity.Player

class TakeCommand(private val hub: DAOHub) : SubCommand() {
    private val manager: UnlockableManager = WoSSystems.getPlugin(WoSSystems::class.java).unlockableManager

    override val name: String
        get() = "take"

    override val permission: Permissions
        get() = Permissions.UNLOCKABLE_TAKE

    override fun arguments(): List<TabArg> = listOf(TabArg.PLAYER, TabArg.content("unlockables"))

    @Suppress("DEPRECATION") // getOfflinePlayer(name), as before
    override fun execute(sender: CommandSender, args: Array<String>) {
        if (args.isEmpty() || args.size > 2) {
            Utils.error(sender, "unlockables", "usage.take")
            return
        }

        val p = Bukkit.getOfflinePlayer(args[0])
        val id = args[1]

        if (!hub.unlockableDAO.unlockableExists(id)) {
            Utils.error(sender, "unlockables", "error.not-found")
            return
        }

        val has = if (hub.unlockableDAO.isTemp(id)) hub.unlockableDAO.getPlayerTempUnlockable(p, id) else hub.unlockableDAO.getPlayerUnlockable(p, id)
        if (!has) {
            Utils.info(sender, "unlockables", "error.has-not-unlockable", "%player%", p.name, "%id%", id)
            return
        }

        manager.modifyUnlockable(p.uniqueId, id, Operations.TAKE)
        if (sender is Player) {
            Utils.successMsg2Values(sender, "unlockables", "take", "%id%", id, "%player%", p.name)
        }
    }
}
