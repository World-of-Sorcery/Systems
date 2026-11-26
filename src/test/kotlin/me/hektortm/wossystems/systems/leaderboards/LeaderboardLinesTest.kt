package me.hektortm.wossystems.systems.leaderboards

import me.hektortm.wossystems.systems.leaderboards.model.Leaderboard
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import java.util.UUID

class LeaderboardLinesTest {

    private fun twoEntries(first: Long, second: Long): Board =
        Board(false, listOf(Board.Entry(1, UUID.randomUUID(), "Alex", first), Board.Entry(2, UUID.randomUUID(), "Sam", second)))

    @Test
    fun fillsEveryRankUpToTheSize() {
        val def = Leaderboard("b", "stat", "brew", 3, FORMAT, EMPTY)
        assertThat(LeaderboardLines.lines(def, twoEntries(12, 5)))
            .isEqualTo("&e#1 &fAlex &7- &a12\n&e#2 &fSam &7- &a5\n&7#3 -")
    }

    @Test
    fun timerValuesAreTimes() {
        val def = Leaderboard("pk", "timer", "parkour1", 1, FORMAT, EMPTY)
        assertThat(LeaderboardLines.value(def, 83459)).isEqualTo("1:23.45")
        assertThat(LeaderboardLines.lines(def, twoEntries(83459, 90000))).isEqualTo("&e#1 &fAlex &7- &a1:23.45")
    }

    @Test
    fun statValuesAreNumbers() {
        assertThat(LeaderboardLines.value(Leaderboard("b", "stat", "brew", 3, FORMAT, EMPTY), 12)).isEqualTo("12")
    }

    @Test
    fun customFormat() {
        val def = Leaderboard("b", "stat", "brew", 1, "%rank%. %name%", EMPTY)
        assertThat(LeaderboardLines.lines(def, twoEntries(1, 1))).isEqualTo("1. Alex")
    }

    private companion object {
        const val FORMAT = "&e#%rank% &f%name% &7- &a%value%"
        const val EMPTY = "&7#%rank% -"
    }
}
