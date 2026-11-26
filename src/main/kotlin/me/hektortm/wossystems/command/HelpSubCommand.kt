package me.hektortm.wossystems.command

import me.hektortm.wosCore.Utils
import me.hektortm.wossystems.permission.PermissionUtil
import me.hektortm.wossystems.permission.Permissions
import org.bukkit.command.CommandSender
import java.util.function.Predicate

/**
 * The `help` sub-command of a command: one line (`help.<name>`) per sub-command the sender may
 * use, in the order given, with the texts in the command's language file. Two sub-commands that
 * share a permission are both listed. Without any line to show the sender is told they lack the
 * permission.
 *
 * @param subCommands the command's sub-commands; read when help is asked for, so it may
 *                    be the live view of the command's own map
 * @param langFile    the language file holding `help.header`, `help.<name>` and `help.help`
 * @param extras      lines for related commands (permission → `help.` key), listed after the
 *                    sub-commands (economy: `/balance`, `/pay`, `/baltop`)
 */
class HelpSubCommand @JvmOverloads constructor(
    private val subCommands: Collection<SubCommand>,
    private val langFile: String,
    private val extras: Map<Permissions, String> = mapOf(),
) : SubCommand() {

    override val name: String
        get() = "help"

    override val permission: Permissions?
        get() = null

    override fun execute(sender: CommandSender, args: Array<String>) {
        val allowed = Predicate<Permissions> { PermissionUtil.hasPermissionNoMsg(sender, it) }
        val names = visibleNames(subCommands, allowed) + extras.filterKeys { allowed.test(it) }.values
        if (names.isEmpty()) {
            Utils.error(sender, "general", "error.perms")
            return
        }
        Utils.info(sender, langFile, "help.header")
        for (name in names) Utils.noPrefix(sender, langFile, "help.$name")
        Utils.noPrefix(sender, langFile, "help.help")
    }

    companion object {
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
                if (permission == null || allowed.test(permission)) names.add(subCommand.name)
            }
            return ArrayList(names)
        }
    }
}
