package me.hektortm.wossystems.systems.citems

import me.hektortm.wosCore.api.ApiException
import me.hektortm.wossystems.WoSSystems
import me.hektortm.wossystems.util.Parsers
import org.bukkit.Bukkit
import org.bukkit.Chunk
import org.bukkit.Material
import org.bukkit.entity.ItemDisplay
import org.bukkit.event.EventHandler
import org.bukkit.event.Listener
import org.bukkit.event.world.EntitiesLoadEvent
import org.bukkit.inventory.ItemStack
import org.bukkit.persistence.PersistentDataType
import java.util.concurrent.ConcurrentHashMap
import java.util.logging.Level

/**
 * Takes placed custom items out of this server's world after a pull-back took
 * them away (wos-api queues them; the `placed_citem` rows are gone
 * already). At start the queue is read; each item's chunk is loaded and held
 * until its entities are in, then the item's display entity and its barrier /
 * coral block are removed and the queue entry is deleted. An item placed again
 * on the same block since is left alone. Entries in a world that isn't loaded
 * stay queued for a later start.
 */
class PlacedRemovals(private val plugin: WoSSystems, private val dao: CitemDAO) : Listener {

    /** Pending removals by chunk ("world:x:z"); main thread. */
    private val pending: MutableMap<String, MutableList<CitemDAO.Removal>> = ConcurrentHashMap()

    /** Reads the queue off the main thread, then loads the chunks on it. */
    fun start() {
        Bukkit.getScheduler().runTaskAsynchronously(plugin, Runnable {
            val removals: List<CitemDAO.Removal>
            try {
                removals = dao.placedRemovals()
            } catch (e: ApiException) {
                WoSSystems.discordLog(Level.WARNING, "CID:removals", "Could not read the placed items to remove: ", e)
                return@Runnable
            }
            if (removals.isNotEmpty()) Bukkit.getScheduler().runTask(plugin, Runnable { queue(removals) })
        })
    }

    private fun queue(removals: List<CitemDAO.Removal>) {
        for (r in removals) {
            val block = Parsers.stringToLocation(r.blockLocation) ?: continue // world not loaded: stays queued
            if (dao.isItemDisplay(block)) { // placed again since: it stays
                dao.placedRemovalDone(r.blockLocation)
                continue
            }
            val key = key(block.world.name, block.blockX shr 4, block.blockZ shr 4)
            pending.computeIfAbsent(key) { ArrayList() }.add(r)
        }
        for (key in pending.keys.toList()) {
            val k = key.split(":")
            val world = Bukkit.getWorld(k[0]) ?: continue
            world.getChunkAtAsync(k[1].toInt(), k[2].toInt()).thenAccept { chunk ->
                chunk.addPluginChunkTicket(plugin) // held until its entities are in
                if (chunk.isEntitiesLoaded) handle(chunk)
            }
        }
        plugin.logger.info("Placed items to remove after a pull-back: " + removals.size)
    }

    @EventHandler
    fun onEntitiesLoad(e: EntitiesLoadEvent) {
        if (pending.isNotEmpty()) handle(e.chunk)
    }

    private fun handle(chunk: Chunk) {
        val list = pending.remove(key(chunk.world.name, chunk.x, chunk.z)) ?: return
        for (r in list) {
            val display = Parsers.stringToLocation(r.displayLocation)
            if (display != null) {
                for (entity in chunk.entities) {
                    if (entity is ItemDisplay && entity.location.distanceSquared(display) < 0.01 &&
                        r.citemId == citemId(entity.itemStack)
                    ) {
                        entity.remove()
                    }
                }
            }
            val loc = Parsers.stringToLocation(r.blockLocation)
            if (loc != null) {
                val block = loc.block
                // The block placeCitemDisplay set under the display (none for an AIR item)
                if (block.type == Material.BARRIER || block.type == Material.DEAD_TUBE_CORAL_FAN) {
                    block.type = Material.AIR
                }
            }
            dao.placedRemovalDone(r.blockLocation)
            plugin.logger.info("Removed placed item " + r.citemId + " at " + r.blockLocation + " (pulled back)")
        }
        chunk.removePluginChunkTicket(plugin)
    }

    private companion object {
        fun citemId(item: ItemStack?): String? {
            if (item == null || !item.hasItemMeta()) return null
            return item.itemMeta.persistentDataContainer.get(Keys.ID.get(), PersistentDataType.STRING)
        }

        fun key(world: String, x: Int, z: Int): String = "$world:$x:$z"
    }
}
