package me.hektortm.wossystems.systems.quests

import org.assertj.core.api.Assertions.assertThat
import org.bukkit.Bukkit
import org.bukkit.entity.Player
import org.junit.jupiter.api.Test
import org.mockito.ArgumentMatchers.any
import org.mockito.Mockito.mock
import org.mockito.Mockito.mockStatic
import org.mockito.Mockito.`when`
import java.util.UUID

/** The clock and the once-a-second redraw look only at players who have a run. */
class QuestRunsTest {

    private fun player(): Player {
        val p = mock(Player::class.java)
        `when`(p.uniqueId).thenReturn(UUID.randomUUID())
        return p
    }

    @Test
    fun withoutRunsNobodyIsLookedAt() {
        val runs = QuestRuns()
        mockStatic(Bukkit::class.java).use { bukkit ->
            assertThat(runs.players()).isEmpty()
            bukkit.verify({ Bukkit.getPlayer(any(UUID::class.java)) }, org.mockito.Mockito.never())
        }
    }

    @Test
    fun onlyPlayersWithARunAreLookedAt() {
        val runs = QuestRuns()
        val busy = player()
        val idle = player()
        runs.of(busy)["q"] = QuestRun("q", 1, "quest")
        runs.of(idle) // asked once (a condition check), no run
        mockStatic(Bukkit::class.java).use { bukkit ->
            bukkit.`when`<Any> { Bukkit.getPlayer(busy.uniqueId) }.thenReturn(busy)
            bukkit.`when`<Any> { Bukkit.getPlayer(idle.uniqueId) }.thenReturn(idle)
            assertThat(runs.players()).containsExactly(busy)
        }
        assertThat(runs.ifAny(idle.uniqueId)).isNull()
        assertThat(runs.ifAny(busy.uniqueId)).containsKey("q")
    }

    @Test
    fun aPlayerWhoLeftIsSkipped() {
        val runs = QuestRuns()
        val gone = player()
        runs.of(gone)["q"] = QuestRun("q", 1, "quest")
        mockStatic(Bukkit::class.java).use {
            assertThat(runs.players()).isEmpty() // Bukkit.getPlayer answers null
        }
    }
}
