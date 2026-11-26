package me.hektortm.wossystems.permission

import me.hektortm.wosCore.Utils
import org.bukkit.command.CommandSender
import org.bukkit.command.ConsoleCommandSender
import org.bukkit.entity.Player

/**
 * Static helpers for command-sender permission and type checks.
 *
 * All methods send appropriate error messages to the sender via the
 * `wosCore` language file when a check fails, except for
 * [hasPermissionNoMsg] which is silent.
 */
object PermissionUtil {

    /**
     * Returns `true` if the sender is a [Player]; sends a
     * localised `error.notplayer` message and returns `false`
     * otherwise.
     *
     * @param sender the command sender to check
     * @return `true` if the sender is a player
     */
    @JvmStatic
    fun isPlayer(sender: CommandSender): Boolean {
        if (sender !is Player) {
            Utils.error(sender, "general", "error.notplayer")
            return false
        }
        return true
    }

    /**
     * Returns `true` if the sender holds the given permission.
     *
     * The console always passes. A `null` permission node is treated
     * as no restriction and also passes. On failure a localised
     * `error.perms` message is sent to the sender.
     *
     * @param sender     the command sender to check
     * @param permission the required permission, or `null` for no restriction
     * @return `true` if the sender is permitted
     */
    @JvmStatic
    fun hasPermission(sender: CommandSender, permission: Permissions?): Boolean {
        if (sender is ConsoleCommandSender) {
            return true
        }

        if (permission == null) {
            return true
        }

        if (sender.hasPermission(permission.permission)) {
            return true
        }
        Utils.error(sender, "general", "error.perms")
        return false
    }

    /**
     * Returns `true` if the sender holds the given permission, without
     * sending any message on failure.
     *
     * @param sender     the command sender to check
     * @param permission the required permission
     * @return `true` if the sender is permitted
     */
    @JvmStatic
    fun hasPermissionNoMsg(sender: CommandSender, permission: Permissions?): Boolean =
        // A Java caller (CosmeticCommand) may pass a sub-command's null permission; the Java
        // version threw there too.
        sender.hasPermission(permission!!.permission)

    /**
     * Returns `true` if the sender holds *at least one* of the
     * supplied permissions.
     *
     * @param sender      the command sender to check
     * @param permissions one or more permissions to test
     * @return `true` if any permission is held
     */
    @JvmStatic
    fun hasAnyPermission(sender: CommandSender, vararg permissions: Permissions): Boolean {
        for (perm in permissions) {
            if (sender.hasPermission(perm.permission)) {
                return true
            }
        }
        return false
    }
}
