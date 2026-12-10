package me.hektortm.wossystems.systems.regions

import com.sk89q.worldedit.bukkit.BukkitAdapter
import com.sk89q.worldguard.WorldGuard
import com.sk89q.worldguard.bukkit.WorldGuardPlugin
import com.sk89q.worldguard.protection.flags.StateFlag
import com.sk89q.worldguard.protection.flags.registry.FlagConflictException
import com.sk89q.worldguard.protection.flags.registry.FlagRegistry
import org.bukkit.Bukkit
import org.bukkit.Location
import org.bukkit.entity.Player

/**
 * The WorldGuard flag `player-collision` (allow / deny; allowed where unset): deny means a
 * player standing in the region neither pushes nor is pushed by other players (nor mobs).
 * [RegionHandler] applies it through the player's nametag team ([me.hektortm.wossystems.systems.tablist.Nametags]),
 * because the client works out pushing from the team's collision rule. Registered in `onLoad`.
 */
object CollisionFlag {

    private const val NAME = "player-collision"

    private var flag: StateFlag? = null

    fun register(registry: FlagRegistry) {
        try {
            val f = StateFlag(NAME, true)
            registry.register(f)
            flag = f
        } catch (e: FlagConflictException) {
            val existing = registry.get(NAME)
            if (existing is StateFlag) flag = existing
            else Bukkit.getLogger().warning("[Regions] the WorldGuard flag $NAME exists with another type")
        }
    }

    /** Whether the player collides with others at [at] (priorities, parents and the global region count). */
    fun allowed(player: Player, at: Location): Boolean {
        val f = flag ?: return true
        return WorldGuard.getInstance().platform.regionContainer.createQuery()
            .testState(BukkitAdapter.adapt(at), WorldGuardPlugin.inst().wrapPlayer(player), f)
    }
}
