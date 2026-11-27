package me.hektortm.wossystems.systems.interactions

import com.github.retrooper.packetevents.PacketEvents
import com.github.retrooper.packetevents.protocol.player.User
import org.bukkit.entity.Player

/** The PacketEvents side of the packet-only holograms and displays. */
internal object Packets {

    /** The player's PacketEvents user, or null while PacketEvents isn't there (or doesn't know the player). */
    fun user(player: Player): User? = PacketEvents.getAPI()?.playerManager?.getUser(player)
}
