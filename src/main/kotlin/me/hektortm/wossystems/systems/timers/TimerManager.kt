package me.hektortm.wossystems.systems.timers

import me.hektortm.wossystems.WoSSystems
import org.bukkit.Bukkit
import org.bukkit.scheduler.BukkitRunnable
import org.bukkit.plugin.java.JavaPlugin

/** Once a second, drops the online players' running timers that are past their max duration. */
class TimerManager(private val timers: TimerDAO) : BukkitRunnable() {

    override fun run() {
        timers.expireDue(Bukkit.getOnlinePlayers())
    }

    /** Runs every second (20 ticks), starting now. */
    fun start() {
        this.runTaskTimer(JavaPlugin.getPlugin(WoSSystems::class.java), 0, 20)
    }
}
