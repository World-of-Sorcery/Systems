package me.hektortm.wossystems.systems.time

import me.hektortm.wosCore.Utils
import me.hektortm.wossystems.WoSSystems
import me.hektortm.wossystems.database.DAOHub
import me.hektortm.wossystems.job.JobRules
import me.hektortm.wossystems.systems.time.ActivityClock.Tick
import me.hektortm.wossystems.systems.time.model.Activity
import org.bukkit.entity.Player
import org.bukkit.scheduler.BukkitRunnable
import java.time.Instant
import java.util.logging.Level
import org.bukkit.plugin.java.JavaPlugin

/**
 * Runs the time events on real time. Once a second it asks the [ActivityClock] what
 * started and ended, runs their interactions, and draws the boss bar: the running activity
 * with the time left, or the next one with a countdown.
 */
class TimeEvents(private val hub: DAOHub, private val bossBarManager: BossBarManager) {
    private val plugin: WoSSystems = JavaPlugin.getPlugin(WoSSystems::class.java)
    private val clock = ActivityClock()

    /** Set when the time events were (re)loaded, possibly off the main thread; read by the tick. */
    @Volatile
    private var stale = true

    /** Starts the once-a-second run. Call once, when the plugin is enabled. */
    fun start() {
        hub.timeDAO.store().onChange { stale = true }
        object : BukkitRunnable() {
            override fun run() {
                tick(Instant.now())
            }
        }.runTaskTimer(plugin, 0L, 20L)
    }

    private fun tick(now: Instant) {
        val tick: Tick
        if (stale) {
            // A new schedule: what runs now is shown, but nothing is started or ended for it.
            stale = false
            val enabled = hub.timeDAO.getAllActivities().filter { it.isEnabled }
            tick = clock.resync(enabled, hub.timeDAO.zone(), now)
        } else {
            tick = clock.tick(now)
        }

        // Start / end interactions and messages are server-wide work: once per realm (live, staging).
        if (JobRules.runsScheduled()) {
            val online = plugin.server.onlinePlayers
            // In the order they happened; one activity's broken interaction must not cost the others theirs.
            for (change in tick.changes()) {
                val activity = change.occurrence.activity
                try {
                    if (change.start) start(activity, online) else end(activity, online)
                } catch (e: RuntimeException) {
                    plugin.logger.log(
                        Level.WARNING,
                        "[Time Events] The " + (if (change.start) "start" else "end") +
                            " of '" + activity.id + "' failed",
                        e,
                    )
                }
            }
        }
        draw(tick, now)
    }

    private fun start(activity: Activity, players: Collection<Player>) {
        val interaction = activity.startInteraction
        val message = activity.message
        for (player in players) {
            if (!interaction.isNullOrEmpty()) {
                plugin.interactionManager.triggerInteraction(interaction, player, null)
            }
            if (!message.isNullOrEmpty()) {
                player.sendMessage(Utils.parseColorCodeString(message))
            }
        }
    }

    private fun end(activity: Activity, players: Collection<Player>) {
        val interaction = activity.endInteraction
        if (interaction.isNullOrEmpty()) return
        for (player in players) {
            plugin.interactionManager.triggerInteraction(interaction, player, null)
        }
    }

    /** The bar of every online player; it is the same for all of them. */
    private fun draw(tick: Tick, now: Instant) {
        val nextWord = if (tick.next == null) "" else plugin.langManager.getMessage("activities", "bar.next")
        val bar = BarContent.of(tick, now, nextWord)
        for (p in plugin.server.onlinePlayers) bossBarManager.show(p, bar.entries, bar.progress)
    }
}
