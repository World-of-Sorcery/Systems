package me.hektortm.wossystems.systems.moderation

import net.kyori.adventure.text.Component
import org.bukkit.entity.Player
import org.bukkit.event.EventHandler
import org.bukkit.event.EventPriority
import org.bukkit.event.Listener
import org.bukkit.event.player.PlayerCommandPreprocessEvent

/** Stops a muted player's vanilla talk commands ([MuteRules]); chat, /msg and mail ask `mutedNotice` themselves. */
class MuteListener(private val mutedNotice: (Player) -> Component?) : Listener {

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    fun onCommand(event: PlayerCommandPreprocessEvent) {
        if (!MuteRules.isVanillaTalk(event.message)) return
        val notice = mutedNotice(event.player) ?: return
        event.isCancelled = true
        event.player.sendMessage(notice)
    }
}
