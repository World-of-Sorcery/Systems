package me.hektortm.wossystems.systems.quests

import org.bukkit.Bukkit
import org.bukkit.entity.Player
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

/** Every online player's runs: player → quest / sequence id → run. */
internal class QuestRuns {

    private val byPlayer: MutableMap<UUID, MutableMap<String, QuestRun>> = ConcurrentHashMap()

    /** The player's runs (an empty map is made the first time). */
    fun of(p: Player): MutableMap<String, QuestRun> = byPlayer.computeIfAbsent(p.uniqueId) { LinkedHashMap() }

    /** The player's runs, or null when they have none. */
    fun ifAny(uuid: UUID): MutableMap<String, QuestRun>? = byPlayer[uuid]?.takeIf { it.isNotEmpty() }

    fun remove(uuid: UUID): MutableMap<String, QuestRun>? = byPlayer.remove(uuid)

    fun runningSequence(p: Player): QuestRun? = ifAny(p.uniqueId)?.values?.firstOrNull { it.sequence && it.running }

    /** The online players who have a run: the clock and the redraw look at nobody else. */
    fun players(): List<Player> {
        if (byPlayer.isEmpty()) return listOf()
        val out = ArrayList<Player>()
        for ((uuid, runs) in byPlayer) {
            if (runs.isEmpty()) continue
            Bukkit.getPlayer(uuid)?.let { out.add(it) }
        }
        return out
    }
}
