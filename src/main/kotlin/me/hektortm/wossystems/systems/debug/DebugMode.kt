package me.hektortm.wossystems.systems.debug

import org.bukkit.entity.Player
import org.bukkit.event.EventHandler
import org.bukkit.event.Listener
import org.bukkit.event.player.PlayerQuitEvent
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

/**
 * Who has debug mode on (`/wosdebug`). While it is on, a staff member
 * sees a label on every bound interaction, GUI texts with their placeholders
 * as written, and in chat what the commands they trigger do. It is off again
 * after a relog.
 */
class DebugMode : Listener {

    private val on: MutableSet<UUID> = ConcurrentHashMap.newKeySet()

    fun isOn(player: Player): Boolean = on.contains(player.uniqueId)

    /** Switches it for the player; true if it is on now. */
    fun toggle(player: Player): Boolean {
        if (on.remove(player.uniqueId)) return false
        on.add(player.uniqueId)
        return true
    }

    /**
     * Sends a debug line to the player, if they have debug mode on. `player` is nullable only
     * because Java callers may pass null; like the Java version, that fails here.
     */
    fun tell(player: Player?, line: String) {
        if (isOn(player!!)) player.sendMessage(line)
    }

    @EventHandler
    fun onQuit(event: PlayerQuitEvent) {
        on.remove(event.player.uniqueId)
    }
}
