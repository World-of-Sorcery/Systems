package me.hektortm.wossystems.systems.quests

import io.papermc.paper.scoreboard.numbers.NumberFormat
import me.hektortm.wossystems.WoSSystems
import net.kyori.adventure.text.Component
import net.kyori.adventure.text.format.NamedTextColor
import org.bukkit.Bukkit
import org.bukkit.ChatColor
import org.bukkit.entity.Player
import org.bukkit.scoreboard.Criteria
import org.bukkit.scoreboard.DisplaySlot
import org.bukkit.scoreboard.Scoreboard
import java.util.UUID

/**
 * The on-screen tracker (spec §4.8): for now a sidebar, one per player, with
 * each running quest / sequence and what it waits for. Kept behind this class
 * so the final style (boss bar, action bar …) can replace it without touching
 * the engine. Without anything to show, the player gets the main scoreboard back.
 */
internal class QuestTracker(private val e: QuestEngine) {

    private val boards = HashMap<UUID, Scoreboard>()

    /** The lines each player's sidebar shows now: the same lines again are not sent again. */
    private val shown = HashMap<UUID, List<String>>()

    fun update(p: Player, runs: Collection<QuestRun>) {
        show(p, lines(runs))
    }

    /** Puts these lines in the player's sidebar; nothing is sent when it already shows them. */
    @Suppress("DEPRECATION") // ChatColor: the sidebar entries are legacy texts
    fun show(p: Player, lines: List<String>) {
        if (lines.isEmpty()) {
            clear(p)
            return
        }
        val sb = boards.computeIfAbsent(p.uniqueId) { newBoard() }
        if (shown[p.uniqueId] == lines && p.scoreboard === sb) return
        sb.getObjective(OBJECTIVE)?.unregister()
        val o = sb.registerNewObjective(OBJECTIVE, Criteria.DUMMY, Component.text("Quests", NamedTextColor.GOLD))
        o.displaySlot = DisplaySlot.SIDEBAR
        o.numberFormat(NumberFormat.blank())
        var score = lines.size
        for ((i, line) in lines.take(MAX_LINES).withIndex()) {
            // A hidden colour code per line keeps two equal lines apart.
            val entry = shorten(ChatColor.translateAlternateColorCodes('&', line)) + ChatColor.values()[i % 16] + ChatColor.RESET
            o.getScore(entry).score = score--
        }
        shown[p.uniqueId] = lines
        if (p.scoreboard !== sb) p.scoreboard = sb
    }

    private fun lines(runs: Collection<QuestRun>): List<String> {
        val out = ArrayList<String>()
        for (run in runs.sortedBy { !it.sequence }) {
            val def = e.defOf(run)
            if (def == null || !run.running) continue
            out.add("&6" + e.title(run.questId) + (if (def.sequence && def.scoreOn()) " &7(" + run.score + ")" else ""))
            for (id in run.active) {
                val line = def.node(id)?.let { QuestScene.trackerLine(e, run, it) }
                if (line != null) out.add("&f• $line")
            }
        }
        return out
    }

    fun clear(p: Player) {
        shown.remove(p.uniqueId)
        val sb = boards.remove(p.uniqueId)
        if (sb != null && p.scoreboard === sb) p.scoreboard = Bukkit.getScoreboardManager().mainScoreboard
    }

    private companion object {
        const val OBJECTIVE = "wosquests"
        const val MAX_LINES = 15
        const val MAX_WIDTH = 40

        /** A board of the player's own, with the nametag teams (else the names above heads lose their prefix). */
        fun newBoard(): Scoreboard {
            val sb = Bukkit.getScoreboardManager().newScoreboard
            WoSSystems.instanceOrNull()?.nametags?.applyTo(sb)
            return sb
        }

        fun shorten(s: String): String = if (s.length <= MAX_WIDTH) s else s.substring(0, MAX_WIDTH - 1) + "…"
    }
}
