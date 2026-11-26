package me.hektortm.wossystems.permission

import org.bukkit.Bukkit
import org.bukkit.permissions.Permission
import org.bukkit.permissions.PermissionDefault
import org.bukkit.plugin.java.JavaPlugin

object PermissionRegistry {

    private val REGISTERED: MutableSet<String> = HashSet()

    @JvmStatic
    fun registerAll(plugin: JavaPlugin, defaultValue: PermissionDefault) {
        val pm = plugin.server.pluginManager

        // If registerAll can be called more than once per runtime, start clean
        REGISTERED.clear()

        val cache = HashMap<String, Permission>()

        for (p in Permissions.entries) {
            val node = p.permission

            // 1) Ensure the LEAF permission is registered
            var leaf = pm.getPermission(node)
            if (leaf == null) {
                leaf = Permission(node, defaultValue)
                pm.addPermission(leaf)
                REGISTERED.add(node)
            }
            cache[node] = leaf

            // 2) Ensure each parent wildcard exists and add the leaf as a child
            val parts = node.split(".").dropLastWhile { it.isEmpty() }
            var prefix = ""
            for (i in 0 until parts.size - 1) {
                prefix = if (prefix.isEmpty()) parts[i] else prefix + "." + parts[i]
                val parentNode = "$prefix.*"

                var parent = cache[parentNode]
                if (parent == null) {
                    parent = pm.getPermission(parentNode)
                    if (parent == null) {
                        parent = Permission(parentNode, defaultValue)
                        pm.addPermission(parent)
                        REGISTERED.add(parentNode)
                    }
                    cache[parentNode] = parent
                }

                // Link this leaf under the parent wildcard
                parent.children[node] = true
            }
        }

        // 3) Recalculate after all children are attached (longest names first)
        val sorted = REGISTERED.sortedByDescending { it.length }
        for (name in sorted) {
            pm.getPermission(name)?.recalculatePermissibles()
        }

        plugin.logger.info("Registered " + REGISTERED.size + " permission nodes")
    }

    @JvmStatic
    fun unregisterAll() {
        val pm = Bukkit.getPluginManager()

        // Remove deeper nodes first
        val sorted = REGISTERED.sortedByDescending { it.length }

        for (node in sorted) {
            pm.removePermission(node)
        }
        REGISTERED.clear()
    }
}
