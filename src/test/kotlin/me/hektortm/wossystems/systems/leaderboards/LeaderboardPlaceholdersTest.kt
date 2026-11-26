package me.hektortm.wossystems.systems.leaderboards

import me.hektortm.wossystems.systems.leaderboards.model.Leaderboard
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import java.util.UUID

class LeaderboardPlaceholdersTest {

    /** The players' own ranks the API answered: Robin is 7th, below the 3 shown. */
    private fun rankOf(@Suppress("UNUSED_PARAMETER") board: String, player: UUID): Int? = if (ROBIN == player) 7 else null

    private fun value(key: String, id: String, viewer: UUID?): String? =
        LeaderboardPlaceholders.value(key, id, { mapOf("b" to DEF)[it] }, { BOARD }, { b, p -> rankOf(b, p) }, viewer)

    @Test
    fun ranksByNumber() {
        assertThat(value("name", "b:1", null)).isEqualTo("Alex")
        assertThat(value("uuid", "b:1", null)).isEqualTo(ALEX.toString())
        assertThat(value("value", "b:2", null)).isEqualTo("5")
    }

    @Test
    fun anEmptyOrBadRankIsEmpty() {
        assertThat(value("name", "b:3", null)).isEmpty()
        assertThat(value("name", "b:x", null)).isEmpty()
        assertThat(value("name", "b:0", null)).isEmpty()
        assertThat(value("name", "b", null)).isEmpty()
    }

    @Test
    fun boardWide() {
        assertThat(value("locked", "b", null)).isEqualTo("false")
        assertThat(value("lines", "b", null)).isEqualTo("1 Alex\n2 Sam\n3 -")
        assertThat(value("rank", "b", SAM)).isEqualTo("2")
        assertThat(value("rank", "b", UUID.randomUUID())).isEmpty()
    }

    @Test
    fun aPlayersOwnRankShowsBelowTheShownRanks() {
        assertThat(value("rank", "b", ROBIN)).isEqualTo("7")
    }

    @Test
    fun anUnknownBoardOrKeyIsLeftAsWritten() {
        assertThat(value("name", "nope:1", null)).isNull()
        assertThat(value("colour", "b", null)).isNull()
    }

    private companion object {
        val ALEX: UUID = UUID.fromString("00000000-0000-0000-0000-000000000001")
        val SAM: UUID = UUID.fromString("00000000-0000-0000-0000-000000000002")
        val ROBIN: UUID = UUID.fromString("00000000-0000-0000-0000-000000000007")
        val DEF = Leaderboard("b", "stat", "brew", 3, "%rank% %name%", "%rank% -")
        val BOARD = Board(false, listOf(Board.Entry(1, ALEX, "Alex", 9), Board.Entry(2, SAM, "Sam", 5)))
    }
}
