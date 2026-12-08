package me.hektortm.wossystems.command

import me.hektortm.wossystems.permission.Permissions
import org.bukkit.command.CommandSender

/**
 * Abstract base for all sub-command implementations.
 *
 * Each concrete sub-command must supply a name, an optional permission,
 * and an execution method. The sub-command framework calls
 * [requiresPermission] before dispatching to
 * [execute] so that permission checks are
 * centralised and consistent across every command.
 */
abstract class SubCommand {

    /** The sub-command name used to dispatch to this handler. */
    abstract val name: String

    /** The permission required to run this sub-command, or `null` if no permission is required. */
    abstract val permission: Permissions?

    /**
     * Executes the sub-command logic.
     *
     * @param sender the command sender (player or console)
     * @param args   the remaining arguments after the sub-command label
     */
    abstract fun execute(sender: CommandSender, args: Array<String>)

    /**
     * Returns `true` if this sub-command requires a permission check
     * before execution. Defaults to `true` when [permission]
     * is non-null.
     *
     * @return `true` if a permission node is set
     */
    open fun requiresPermission(): Boolean = permission != null

    /**
     * The sub-command's arguments in order, for tab completion. Without an override nothing
     * is suggested after the sub-command's name.
     *
     * @return what can be suggested for each argument
     */
    open fun arguments(): List<TabArg> = listOf()
}
