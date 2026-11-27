package me.hektortm.wossystems.systems.magic.cast

import com.sk89q.worldedit.bukkit.BukkitAdapter
import com.sk89q.worldguard.WorldGuard
import com.sk89q.worldguard.bukkit.WorldGuardPlugin
import com.sk89q.worldguard.protection.flags.StateFlag
import com.sk89q.worldguard.protection.flags.registry.FlagConflictException
import com.sk89q.worldguard.protection.flags.registry.FlagRegistry
import org.bukkit.Bukkit
import org.bukkit.entity.Player

/**
 * The WorldGuard flag `wos-spells` (allow / deny; allowed where unset): deny forbids
 * casting in a region such as spawn (magic spec §8). Registered in `onLoad`.
 */
object MagicFlags {

    private var spells: StateFlag? = null

    @JvmStatic
    fun register(registry: FlagRegistry) {
        try {
            val flag = StateFlag("wos-spells", true)
            registry.register(flag)
            spells = flag
        } catch (e: FlagConflictException) {
            val existing = registry.get("wos-spells")
            if (existing is StateFlag) spells = existing
            else Bukkit.getLogger().warning("[Magic] the WorldGuard flag wos-spells exists with another type")
        }
    }

    /** Whether the player may cast where they stand. */
    @JvmStatic
    fun castAllowed(p: Player): Boolean {
        val flag = spells ?: return true
        return WorldGuard.getInstance().platform.regionContainer.createQuery()
            .testState(BukkitAdapter.adapt(p.location), WorldGuardPlugin.inst().wrapPlayer(p), flag)
    }
}
