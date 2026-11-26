package me.hektortm.wossystems.condition

import me.hektortm.wossystems.player.PlayerSessions
import me.hektortm.wossystems.systems.quests.QuestEngine
import org.bukkit.entity.Player

/**
 * What the quest conditions see of a player: their runs of quests and sequences, and the
 * quests they finished.
 *
 * @param engine   the quest engine, read at each look (null until it has started)
 * @param sessions the loaded players' sessions
 */
class QuestConditions(private val engine: () -> QuestEngine?, private val sessions: () -> PlayerSessions) {

    /** A run of that quest or sequence is going (false before the quest engine has started). */
    fun isOn(player: Player, id: String?): Boolean {
        val run = engine()?.runsOf(player)?.get(id)
        return run != null && run.running()
    }

    /**
     * A run of that quest or sequence is waiting at that step (a Wait, Wait for,
     * Click or Run sequence node; the other kinds are passed at once). A quest
     * whose sequence is running is at its Run sequence node.
     */
    fun isOnStep(player: Player, id: String?, step: String?): Boolean {
        val e = engine()
        if (e == null || step.isNullOrBlank()) return false
        val run = e.runsOf(player)[id]
        return run != null && run.running() && run.active().contains(step.trim { it <= ' ' })
    }

    /** For debug mode: the steps the player's run of that quest waits at. */
    fun steps(player: Player, id: String?): String {
        val run = engine()?.runsOf(player)?.get(id)
        if (run == null || !run.running()) return "not on it"
        return if (run.active().isEmpty()) "on it, at no step" else "at " + run.active().joinToString(", ")
    }

    /** The player finished that quest with success at least once (sequences record no completion). */
    fun completed(player: Player, id: String?): Boolean = sessions().get(player.uniqueId)?.completedQuests?.contains(id) == true
}
