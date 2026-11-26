package me.hektortm.wossystems.player

import me.hektortm.wosCore.WoSCore
import me.hektortm.wossystems.WoSSystems
import me.hektortm.wossystems.database.DAOHub
import me.hektortm.wossystems.systems.economy.cmd.Coinflip
import me.hektortm.wossystems.systems.unlockables.UnlockableManager
import org.bukkit.event.EventHandler
import org.bukkit.event.Listener
import org.bukkit.event.player.PlayerQuitEvent

class QuitListener(
    @Suppress("unused") private val core: WoSCore,
    @Suppress("unused") private val manager: UnlockableManager,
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
        // Queued write, non-blocking. Skipped when it already ran for a hand-off to another server.
        if (!hub.sessions.wasLeavingSaved(uuid)) hub.unlockableDAO.removeAllTemps(uuid)
        plugin.interactionManager.hologramManager.removeAllHolograms(p)
        plugin.interactionManager.displayManager.removeAllDisplays(p)
        plugin.interactionManager.removeClickCooldowns(p)
        plugin.playerRegions.remove(uuid)
    }
}
