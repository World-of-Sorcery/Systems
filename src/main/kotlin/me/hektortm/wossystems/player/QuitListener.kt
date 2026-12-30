package me.hektortm.wossystems.player

import me.hektortm.wossystems.WoSSystems
import me.hektortm.wossystems.database.DAOHub
import me.hektortm.wossystems.systems.economy.cmd.Coinflip
import org.bukkit.event.EventHandler
import org.bukkit.event.Listener
import org.bukkit.event.player.PlayerQuitEvent

class QuitListener(
    private val hub: DAOHub,
    private val coinflip: Coinflip,
    private val plugin: WoSSystems,
) : Listener {

    @Suppress("DEPRECATION") // setQuitMessage(null), as before
    @EventHandler
    fun leaveEvent(event: PlayerQuitEvent) {
        val p = event.player
        val uuid = p.uniqueId

        event.quitMessage = null

        coinflip.challengeQueue.remove(uuid)

        plugin.bossBarManager.removeBossBar(p)
        // Queued writes, non-blocking. After a hand-off to another server the visit goes on there.
        if (!hub.sessions.wasLeavingSaved(uuid)) {
            hub.cooldownDAO.savePresent(uuid)
            hub.unlockableDAO.endVisit(uuid)
        }
        plugin.interactionManager.hologramManager.removeAllHolograms(p)
        plugin.interactionManager.displayManager.removeAllDisplays(p)
        plugin.interactionManager.removeClickCooldowns(p)
        plugin.playerRegions.remove(uuid)
    }
}
