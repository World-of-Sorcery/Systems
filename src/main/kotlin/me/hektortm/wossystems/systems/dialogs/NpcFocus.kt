package me.hektortm.wossystems.systems.dialogs

import net.citizensnpcs.api.event.NPCRightClickEvent
import org.bukkit.entity.Entity
import org.bukkit.entity.Player
import org.bukkit.event.EventHandler
import org.bukkit.event.EventPriority
import org.bukkit.event.Listener
import org.bukkit.event.player.PlayerQuitEvent
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

/**
 * Remembers the NPC each player last right-clicked, so a dialog with focus "npc" can turn
 * the player's camera to the NPC that opened it (an interaction runs `dialog trigger` as a
 * command, which loses the entity). LuxDialogues' own NPC focus only knows its own NPC hooks.
 */
object NpcFocus : Listener {
    /** How long after the click the NPC still counts as the one that opened the dialog. */
    const val WINDOW_MS = 3_000L

    private class Click(val entity: Entity, val at: Long)

    private val clicks = ConcurrentHashMap<UUID, Click>()

    @EventHandler(priority = EventPriority.LOWEST) // before the interaction that opens the dialog
    fun onNpcClick(e: NPCRightClickEvent) {
        val entity = e.npc.entity ?: return
        clicks[e.clicker.uniqueId] = Click(entity, System.currentTimeMillis())
    }

    @EventHandler
    fun onQuit(e: PlayerQuitEvent) {
        clicks.remove(e.player.uniqueId)
    }

    /** The NPC the player clicked in the last [WINDOW_MS], if it is still there and in their world. */
    fun recent(player: Player, now: Long = System.currentTimeMillis()): Entity? {
        val c = clicks[player.uniqueId] ?: return null
        if (now - c.at > WINDOW_MS || !c.entity.isValid || c.entity.world != player.world) return null
        return c.entity
    }
}
