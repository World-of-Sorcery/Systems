package me.hektortm.wossystems.systems.quests

import org.bukkit.Bukkit
import net.kyori.adventure.text.Component
import org.bukkit.entity.Player
import org.bukkit.scoreboard.Criteria
import org.bukkit.scoreboard.Objective
import org.bukkit.scoreboard.Score
import org.bukkit.scoreboard.Scoreboard
import org.bukkit.scoreboard.ScoreboardManager
import org.junit.jupiter.api.Test
import org.mockito.ArgumentMatchers.nullable
import org.mockito.ArgumentMatchers.anyString
import org.mockito.Mockito.mock
import org.mockito.Mockito.mockStatic
import org.mockito.Mockito.times
import org.mockito.Mockito.verify
import org.mockito.Mockito.`when`
import java.util.UUID

/** The sidebar is sent again only when its lines change (it was rebuilt every second). */
class QuestTrackerTest {

    @Test
    fun theSameLinesAreNotSentAgain() {
        val board = mock(Scoreboard::class.java)
        val objective = mock(Objective::class.java)
        `when`(board.registerNewObjective(anyString(), nullable(Criteria::class.java), nullable(Component::class.java))).thenReturn(objective)
        `when`(objective.getScore(anyString())).thenReturn(mock(Score::class.java))
        val manager = mock(ScoreboardManager::class.java)
        `when`(manager.newScoreboard).thenReturn(board)
        val p = mock(Player::class.java)
        `when`(p.uniqueId).thenReturn(UUID.randomUUID())
        `when`(p.scoreboard).thenReturn(board)
        val tracker = QuestTracker(mock(QuestEngine::class.java))

        mockStatic(Bukkit::class.java).use { bukkit ->
            bukkit.`when`<Any> { Bukkit.getScoreboardManager() }.thenReturn(manager)
            tracker.show(p, listOf("&6Fry fish", "&f• Click the stove"))
            tracker.show(p, listOf("&6Fry fish", "&f• Click the stove"))
            verify(board, times(1)).registerNewObjective(anyString(), nullable(Criteria::class.java), nullable(Component::class.java))

            tracker.show(p, listOf("&6Fry fish", "&f• Click the pan"))
            verify(board, times(2)).registerNewObjective(anyString(), nullable(Criteria::class.java), nullable(Component::class.java))

            tracker.clear(p)
            `when`(p.scoreboard).thenReturn(null)
            tracker.show(p, listOf("&6Fry fish", "&f• Click the pan"))
            verify(board, times(3)).registerNewObjective(anyString(), nullable(Criteria::class.java), nullable(Component::class.java))
        }
    }
}
