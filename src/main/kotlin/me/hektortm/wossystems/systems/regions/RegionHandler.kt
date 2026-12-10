package me.hektortm.wossystems.systems.regions

import com.sk89q.worldedit.bukkit.BukkitAdapter
import com.sk89q.worldguard.WorldGuard
import com.sk89q.worldguard.bukkit.WorldGuardPlugin
import com.sk89q.worldguard.protection.ApplicableRegionSet
import me.hektortm.wossystems.WoSSystems
import me.hektortm.wossystems.systems.quests.QuestHooks
import org.bukkit.Location
import org.bukkit.entity.Player
import org.bukkit.event.EventHandler
import org.bukkit.event.EventPriority
import org.bukkit.event.Listener
import org.bukkit.event.player.PlayerJoinEvent
import org.bukkit.event.player.PlayerMoveEvent
import org.bukkit.event.player.PlayerQuitEvent
import org.bukkit.event.player.PlayerTeleportEvent
import java.util.UUID
import org.bukkit.plugin.java.JavaPlugin

class RegionHandler(private val bossbar: RegionBossBar) : Listener {

    /** A block of a world. */
    private data class Spot(val world: UUID, val x: Int, val y: Int, val z: Int) {
        companion object {
            fun of(at: Location): Spot = Spot(at.world!!.uid, at.blockX, at.blockY, at.blockZ)
        }
    }

    private val plugin: WoSSystems = JavaPlugin.getPlugin(WoSSystems::class.java)

    /** player → the block their regions were last worked out for. */
    private val lastSpot = HashMap<UUID, Spot>()

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    fun onPlayerMove(event: PlayerMoveEvent) {
        val player = event.player
        // A move event comes for every step and every turn of the head; a region
        // is made of blocks, so nothing changes until the player is in another one.
        val spot = Spot.of(event.to)
        if (spot == lastSpot.put(player.uniqueId, spot)) return
        updateRegion(player, event.to)
    }

    // A teleport is not a move event to this listener, and a player who just joined has not moved:
    // only the collision rule is set here, the rest follows at their next step into another block.
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    fun onTeleport(event: PlayerTeleportEvent) = updateCollision(event.player, event.to)

    @EventHandler
    fun onJoin(event: PlayerJoinEvent) = updateCollision(event.player, event.player.location)

    @EventHandler
    fun onQuit(event: PlayerQuitEvent) {
        lastSpot.remove(event.player.uniqueId)
        bossbar.removeBossBar(event.player)
        plugin.nametags.setCollides(event.player.name, true)
    }

    /** Whether the player pushes and is pushed at `at`: the `player-collision` flag ([CollisionFlag]). */
    private fun updateCollision(player: Player, at: Location) {
        plugin.nametags.setCollides(player.name, CollisionFlag.allowed(player, at))
    }

    /** Works out the regions at `at`: the boss bar, the player's region, collision and the enter interactions. */
    fun updateRegion(player: Player, at: Location) {
        updateCollision(player, at)
        val regionManager = WorldGuard.getInstance().platform.regionContainer.get(BukkitAdapter.adapt(at.world))

        if (regionManager == null) {
            bossbar.updateBossBar(player, "") // Clear bossbar if no regions
            plugin.playerRegions.remove(player.uniqueId) // Remove the player from tracked regions
            return
        }

        // WorldGuard hands the regions over highest priority first, a child before its
        // parent; regions of equal priority that are not parented come in no fixed order.
        val regions = regionManager.getApplicableRegions(BukkitAdapter.asBlockVector(at))
        val before: List<String> = plugin.playerRegions.getOrDefault(player.uniqueId, listOf())
        val now: List<String> = regions.map { it.id }
        // Stored before anything runs: enter interactions and quest steps check
        // `is_in_region` against this list, which must already hold where the player is.
        plugin.playerRegions[player.uniqueId] = java.util.List.copyOf(now)

        // Each region's own enter interaction, once, when this player walks in.
        for (region in regions) {
            val enterInteraction = region.getFlag(WoSSystems.ENTER_INTERACTION)
            if (enterInteraction != null && !before.contains(region.id)) {
                plugin.interactionManager.triggerInteraction(enterInteraction, player, null)
            }
        }

        // The name WorldGuard itself would pick: the most specific region that sets it.
        bossbar.updateBossBar(player, displayName(regions, player))

        // Quests waiting for a region to be entered or left.
        for (id in now) if (!before.contains(id)) QuestHooks.report(player, "region", "entered", mapOf("region" to id))
        for (id in before) if (!now.contains(id)) QuestHooks.report(player, "region", "left", mapOf("region" to id))
    }

    companion object {
        /**
         * The `display-name` of the spot, resolved the way WorldGuard resolves its own flags:
         * the highest priority wins, a child region overrides its parent and inherits it when unset.
         * Reading each region's flag directly ignores all of that.
         */
        private fun displayName(regions: ApplicableRegionSet, player: Player): String =
            regions.queryValue(WorldGuardPlugin.inst().wrapPlayer(player), WoSSystems.DISPLAY_NAME) ?: ""

        fun getRegionDisplayName(player: Player): String {
            val localPlayer = WorldGuardPlugin.inst().wrapPlayer(player)
            val regionManager = WorldGuard.getInstance().platform.regionContainer.get(localPlayer.world) ?: return "§6Unknown"

            val blockVector3 = localPlayer.blockLocation.toVector().toBlockPoint()
            val displayName = displayName(regionManager.getApplicableRegions(blockVector3), player)
            return displayName.ifEmpty { "§6Unknown" }
        }
    }
}
