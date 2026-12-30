package me.hektortm.wossystems.systems.cooldowns

import me.hektortm.wossystems.WoSSystems
import me.hektortm.wossystems.database.DAOHub
import me.hektortm.wossystems.job.JobRules
import me.hektortm.wossystems.systems.interactions.model.InteractionKey
import me.hektortm.wossystems.systems.quests.QuestHooks
import me.hektortm.wossystems.util.IdRules
import org.bukkit.Bukkit
import org.bukkit.OfflinePlayer
import org.bukkit.scheduler.BukkitRunnable
import java.util.logging.Level
import org.bukkit.plugin.java.JavaPlugin

/**
 * Starts cooldowns with their start interaction, and removes the run-out ones once per
 * second and fires their end interactions. A player's cooldown does that for the player; a
 * `global_` one is the server's, so it does it for every online player, as a time event does.
 *
 * @param hub the DAO hub used to access cooldowns
 */
class CooldownManager(private val hub: DAOHub) : BukkitRunnable() {
    private val plugin: WoSSystems = JavaPlugin.getPlugin(WoSSystems::class.java)
    private var ticks = 0

    /**
     * Tick body — runs once per second on the main thread. Expiry is an
     * in-memory scan of the online players' sessions, so this is cheap.
     */
    override fun run() {
        if (++ticks % SAVE_PRESENT_EVERY == 0) {
            for (p in Bukkit.getOnlinePlayers()) hub.cooldownDAO.savePresent(p.uniqueId)
        }
        for (e in hub.cooldownDAO.expireDue(Bukkit.getOnlinePlayers())) {
            onCooldownExpire(Bukkit.getOfflinePlayer(e.player), e.cooldownId)
        }
        if (!JobRules.runsScheduled()) return
        for (id in hub.cooldownDAO.expireShared()) {
            for (p in Bukkit.getOnlinePlayers()) onCooldownExpire(p, id)
        }
    }

    /**
     * Starts a cooldown (at one block / NPC with `key`) and runs its start interaction. A
     * `global_` one that is already running only starts over: its start interaction would
     * otherwise run for everyone each time one more player gives it.
     *
     * @param player who it is for; may only be null for a `global_` id
     */
    fun give(player: OfflinePlayer?, id: String, key: InteractionKey? = null) {
        val dao = hub.cooldownDAO
        val global = IdRules.of(id).global
        val running = global && dao.isSharedRunning(id, key)
        if (key == null) dao.giveCooldown(player, id) else dao.giveLocalCooldown(player, id, key)
        val start = dao.getCooldown(id)?.start_interaction
        if (running || start.isNullOrBlank()) return
        val audience = if (global) Bukkit.getOnlinePlayers() else listOfNotNull(player?.player)
        for (p in audience) plugin.interactionManager.triggerInteraction(start, p, key)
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

    private companion object {
        /** Seconds between two saves of how long the `present_` cooldowns have run. */
        const val SAVE_PRESENT_EVERY = 300
    }
}
