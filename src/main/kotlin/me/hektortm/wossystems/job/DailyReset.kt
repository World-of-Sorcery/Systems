package me.hektortm.wossystems.job

import me.hektortm.wossystems.WoSSystems
import me.hektortm.wossystems.database.DAOHub
import org.bukkit.scheduler.BukkitRunnable
import java.time.LocalDateTime
import java.time.temporal.ChronoUnit

/** Once a day at 00:00 server time: clears the daily stats, unlockables and cooldowns (ids starting with daily_). */
class DailyReset(private val hub: DAOHub) {

    fun startResetTimer() {

        // Delay until the next midnight (00:00, server time)
        val now = LocalDateTime.now()
        var nextRun = now.withHour(0).withMinute(0).withSecond(0).withNano(0)

        if (!now.isBefore(nextRun)) {
            // Today's midnight is never ahead of now, so the next one is tomorrow's
            // (the period counts ticks, so the run drifts later while the server lags)
            nextRun = nextRun.plusDays(1)
        }

        val delaySeconds = ChronoUnit.SECONDS.between(now, nextRun)
        val delayTicks = delaySeconds * 20

        val periodTicks = 24L * 60 * 60 * 20 // 24 hours in ticks

        object : BukkitRunnable() {
            override fun run() {
                runDailyReset()
            }
        }.runTaskTimer(WoSSystems.getInstance(), delayTicks, periodTicks)
    }

    private fun runDailyReset() {
        hub.statsDAO.resetDailyStats()
        hub.unlockableDAO.resetDailyUnlockables()
        hub.cooldownDAO.resetDailyCooldowns()
    }
}
