package me.hektortm.wossystems.systems.timers

import me.hektortm.wossystems.WoSSystems
import me.hektortm.wossystems.action.ActionHandler
import me.hektortm.wossystems.systems.debug.DebugFormat
import me.hektortm.wossystems.systems.interactions.model.InteractionKey
import org.bukkit.entity.Player
import java.util.logging.Level
import org.bukkit.plugin.java.JavaPlugin

/**
 * Starting, stopping and cancelling a player's timer, for the `timer`
 * action and `/timer`: start runs the timer's start commands; a stop that
 * counted runs its finish commands, then its new-best commands when the time
 * beat the player's best. The commands run at the given binding, like an
 * interaction's actions (`@p` is the player).
 */
object TimerActions {

    /**
     * `player` is nullable only because Java callers may pass null; like the Java version, that
     * fails at the first use (after an unknown timer has been logged).
     *
     * @return the stop's result for `stop` (null when nothing counted); null for the other verbs */
    @JvmStatic
    fun run(timers: TimerDAO, player: Player?, verb: String, id: String, key: InteractionKey?): TimerDAO.StopResult? {
        val plugin = JavaPlugin.getPlugin(WoSSystems::class.java)
        val def = timers.getTimer(id)
        if (def == null) {
            plugin.writeLog("TimerActions", Level.WARNING, "timer action for an unknown timer: $id")
            plugin.debugMode.tell(player, DebugFormat.note("unknown timer $id"))
            return null
        }
        when (verb) {
            "start" -> {
                timers.start(player!!, id)
                commands(plugin, def.startCommands, player, id, key, "start")
            }
            "stop" -> {
                val result = timers.stop(player!!, id)
                if (result == null) {
                    plugin.debugMode.tell(player, DebugFormat.note("timer $id was not running"))
                    return null
                }
                commands(plugin, def.finishCommands, player, id, key, "finish")
                if (result.newBest) commands(plugin, def.newBestCommands, player, id, key, "new best")
                return result
            }
            "cancel" -> timers.cancel(player!!, id)
            else -> plugin.writeLog("TimerActions", Level.WARNING, "unknown timer verb: $verb")
        }
        return null
    }

    private fun commands(plugin: WoSSystems, lines: List<String>, player: Player, id: String, key: InteractionKey?, `when`: String) {
        if (lines.isNotEmpty()) plugin.actionHandler.executeActions(player, lines, ActionHandler.SourceType.TIMER, id, key, `when`)
    }
}
