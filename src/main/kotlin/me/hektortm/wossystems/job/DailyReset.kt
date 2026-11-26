package me.hektortm.wossystems.job

import me.hektortm.wossystems.WoSSystems
import me.hektortm.wossystems.database.DAOHub
import org.bukkit.scheduler.BukkitRunnable
import java.time.LocalDateTime
import java.time.temporal.ChronoUnit

class DailyReset(private val hub: DAOHub) {

    fun startResetTimer() {

        // Calculate the delay until the next 12:00
        val now = LocalDateTime.now()
        var nextRun = now.withHour(0).withMinute(0).withSecond(0).withNano(0)

        if (!now.isBefore(nextRun)) {
            // If it's already past 12:00 today → schedule for tomorrow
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
    }
}
