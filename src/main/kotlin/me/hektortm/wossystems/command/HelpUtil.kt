package me.hektortm.wossystems.command

import me.hektortm.wosCore.Utils
import me.hektortm.wossystems.permission.PermissionUtil
import me.hektortm.wossystems.permission.Permissions
import org.bukkit.command.CommandSender
import java.util.function.Predicate

object HelpUtil {

    @JvmStatic
    fun sendHelp(permCmds: Map<Permissions, String>, sender: CommandSender, fileName: String) {
        val permissions = ArrayList(permCmds.keys)

        if (PermissionUtil.hasAnyPermission(sender, *permissions.toTypedArray())) {
            Utils.info(sender, fileName, "help.header")
            for (perm in permissions) {
                if (PermissionUtil.hasPermission(sender, perm)) {
                    Utils.noPrefix(sender, fileName, "help." + permCmds[perm])
                }
            }
            Utils.noPrefix(sender, fileName, "help.help")
        } else {
            Utils.error(sender, "general", "error.perms")
        }
    }

    /**
     * Sends the help of a command: one line (`help.<name>`) per sub-command the sender
     * may use, in the order given. Unlike the map above, two sub-commands that share a
     * permission are both listed. `extras` are lines for related commands (permission →
     * `help.` key), listed after the sub-commands when the sender has that permission.
     */
    @JvmStatic
    @JvmOverloads
    fun sendHelp(subCommands: Collection<SubCommand>, sender: CommandSender, fileName: String, extras: Map<Permissions, String> = mapOf()) {
        val allowed = Predicate<Permissions> { perm -> PermissionUtil.hasPermissionNoMsg(sender, perm) }
        val names = visibleNames(subCommands, allowed) + extras.filterKeys { allowed.test(it) }.values
        if (names.isEmpty()) {
            Utils.error(sender, "general", "error.perms")
            return
        }
        Utils.info(sender, fileName, "help.header")
        for (name in names) {
            Utils.noPrefix(sender, fileName, "help.$name")
        }
        Utils.noPrefix(sender, fileName, "help.help")
    }

    /**
     * The names of the sub-commands to list: those without a permission and those whose
     * permission passes `allowed`. A sub-command registered under two names (an alias)
     * is listed once; `help` itself is left out, it has its own closing line.
     */
    @JvmStatic
    fun visibleNames(subCommands: Collection<SubCommand>, allowed: Predicate<Permissions>): List<String> {
        val names = LinkedHashSet<String>()
        for (subCommand in subCommands) {
            if ("help" == subCommand.name) continue
            val permission = subCommand.permission
            if (permission == null || allowed.test(permission)) {
                names.add(subCommand.name)
            }
        }
        return ArrayList(names)
    }
}
