package me.hektortm.wossystems.systems.interactions

import me.hektortm.wossystems.WoSSystems
import me.hektortm.wossystems.database.DAOHub
import me.hektortm.wossystems.systems.interactions.model.InteractionKey
import net.citizensnpcs.api.event.NPCRightClickEvent
import org.bukkit.Location
import org.bukkit.event.EventHandler
import org.bukkit.event.EventPriority
import org.bukkit.event.Listener
import org.bukkit.event.block.Action
import org.bukkit.event.block.BlockBreakEvent
import org.bukkit.event.player.PlayerInteractEvent
import org.bukkit.plugin.java.JavaPlugin

class InterListener(private val hub: DAOHub) : Listener {

    private val plugin: WoSSystems = JavaPlugin.getPlugin(WoSSystems::class.java)
    private val interactionManager: InteractionManager = plugin.interactionManager

    /**
     * Runs at LOW, before WorldGuard (NORMAL): a region that denies using chests, barrels or
     * cauldrons would otherwise cancel the click first, and a bound block's interaction would
     * never run (bug #39). Cancelling here keeps the block itself from opening.
     */
    @Suppress("DEPRECATION") // isCancelled on the interact event, as before
    @EventHandler(priority = EventPriority.LOW)
    fun onPlayerInteract(e: PlayerInteractEvent) {
        val p = e.player

        if (e.action == Action.RIGHT_CLICK_BLOCK || e.action == Action.LEFT_CLICK_BLOCK) {
            val block = e.clickedBlock
            if (e.isCancelled) {
                return // Event already canceled
            }
            if (block == null) return

            val blockLocation = block.location

            // Process interactions
            val bound = hub.interactionDAO.getBound(blockLocation)
            if (bound != null) {
                e.isCancelled = true
                if (touchOnly(bound)) return
                interactionManager.triggerByClick(bound, p, buildKey(blockLocation))
            }
        }
    }

    @EventHandler
    fun NPCClick(e: NPCRightClickEvent) {
        val npcid = e.npc.id
        val id = hub.interactionDAO.getNpcBound(npcid)
        if (touchOnly(id)) return
        val key = InteractionKey("npc:$npcid")
        interactionManager.triggerByClick(id, e.clicker, key)
    }

    /** An interaction with a touch display is run through that display, not by clicking the block or NPC. */
    private fun touchOnly(interactionId: String?): Boolean {
        if (interactionId == null) return false
        val inter = hub.interactionDAO.getInteractionByID(interactionId)
        return inter != null && inter.isTouchOnly
    }

    @EventHandler
    fun onBlockBreak(event: BlockBreakEvent) {
        val block = event.block

        if (hub.citemDAO.isItemDisplay(block.location)) {
            event.isCancelled = true
            return
        }

        if (hub.interactionDAO.getAllBlockLocations().contains(block.location)) {
            event.isCancelled = true
            return
        }
    }

    companion object {
        fun buildKey(loc: Location): InteractionKey {
            val world = loc.world.name
            val x = loc.x.toString()
            val y = loc.y.toString()
            val z = loc.z.toString()

            return InteractionKey("block:$world:$x:$y:$z")
        }
    }
}
