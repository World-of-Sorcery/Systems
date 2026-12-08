package me.hektortm.wossystems.systems.cooldowns

import me.hektortm.wossystems.WoSSystems
import me.hektortm.wossystems.database.DAOHub
import me.hektortm.wossystems.systems.quests.QuestHooks
import org.bukkit.Bukkit
import org.bukkit.OfflinePlayer
import org.bukkit.scheduler.BukkitRunnable
import java.util.logging.Level
import org.bukkit.plugin.java.JavaPlugin

/**
 * Periodic task that removes run-out cooldowns of online players once per
 * second and fires their end interactions.
 *
 * @param hub the DAO hub used to access cooldowns
 */
class CooldownManager(private val hub: DAOHub) : BukkitRunnable() {
    private val plugin: WoSSystems = JavaPlugin.getPlugin(WoSSystems::class.java)

    /**
     * Tick body — runs once per second on the main thread. Expiry is an
     * in-memory scan of the online players' sessions, so this is cheap.
     */
    override fun run() {
        for (e in hub.cooldownDAO.expireDue(Bukkit.getOnlinePlayers())) {
            onCooldownExpire(Bukkit.getOfflinePlayer(e.player), e.cooldownId)
        }
    }

    /**
     * Called on the main thread when a cooldown expires: triggers the
     * cooldown's `end_interaction`, if any, for the (online) player.
     */
    private fun onCooldownExpire(player: OfflinePlayer, cooldownId: String) {
        plugin.writeLog("CooldownManager", Level.INFO, "Cooldown expired for player: " + player.name + " with ID: " + cooldownId)
        QuestHooks.report(player.uniqueId, "cooldown", "expired", mapOf("cooldown" to cooldownId))
        val endInt = hub.cooldownDAO.getCooldown(cooldownId)?.end_interaction ?: return
        val online = player.player ?: return
        plugin.interactionManager.triggerInteraction(endInt, online, null)
    }

    /** Schedules this task to run on the Bukkit scheduler every second (20 ticks), starting immediately. */
    fun start() {
        runTaskTimer(plugin, 0, 20)
    }
}
