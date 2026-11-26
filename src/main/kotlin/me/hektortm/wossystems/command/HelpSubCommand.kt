package me.hektortm.wossystems.command

import me.hektortm.wossystems.permission.Permissions
import org.bukkit.command.CommandSender

/**
 * The `help` sub-command of a command: lists the command's sub-commands the sender may
 * use, with the texts under `help.` in the command's language file.
 *
 * @param subCommands the command's sub-commands; read when help is asked for, so it may
 *                    be the live view of the command's own map
 * @param langFile    the language file holding `help.header`, `help.<name>` and `help.help`
 */
class HelpSubCommand(
    private val subCommands: Collection<SubCommand>,
    private val langFile: String,
) : SubCommand() {

    override val name: String
        get() = "help"

    override val permission: Permissions?
        get() = null

    override fun execute(sender: CommandSender, args: Array<String>) {
        HelpUtil.sendHelp(subCommands, sender, langFile)
    }
}
