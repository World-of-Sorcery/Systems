package me.hektortm.wossystems.systems.leaderboards

import com.google.gson.JsonParser
import me.hektortm.wossystems.placeholder.Placeholders
import me.hektortm.wossystems.systems.leaderboards.model.Leaderboard
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import java.util.UUID

/** A leaderboard reward's ended board: what it answers for the recipient's item, and what it leaves live. */
class RewardBoardTest {

    private val robin = UUID.fromString("00000000-0000-0000-0000-000000000001")
    private val alex = UUID.fromString("00000000-0000-0000-0000-000000000002")
    private val stranger = UUID.fromString("00000000-0000-0000-0000-000000000009")
    private val def = Leaderboard("race", "timer", "snowy_peaks_timer", 3, "#%rank% %name%", "-")

    /** As wos-api saves it on the mail. */
    private val ended = RewardBoard.of(
        JsonParser.parseString(
            """{"id":"race","source_type":"timer","source_id":"snowy_peaks_timer","entries":[
              {"rank":1,"uuid":"$robin","name":"Robin","value":83459},
              {"rank":2,"uuid":"$alex","name":"Alex","value":90000}]}""",
        ),
    )!!

    private fun value(token: String, owner: UUID = alex): String? = ended.value(Placeholders.parse(token)!!, owner, def)

    @Test
    fun readsTheMailsLeaderboard() {
        assertThat(ended.id).isEqualTo("race")
        assertThat(ended.sourceType).isEqualTo("timer")
        assertThat(ended.sourceId).isEqualTo("snowy_peaks_timer")
        assertThat(ended.board.entries).hasSize(2)
        assertThat(RewardBoard.of(null)).isNull()
        assertThat(RewardBoard.of(JsonParser.parseString("""{"entries":[]}"""))).isNull()
    }

    @Test
    fun theRecipientsOwnPlaceTimeAndName() {
        assertThat(value("leaderboard.rank:race")).isEqualTo("2")
        assertThat(value("timers.best:snowy_peaks_timer")).isEqualTo("1:30.00")
        assertThat(value("player_name")).isEqualTo("Alex")
        assertThat(value("player_uuid")).isEqualTo(alex.toString())
        assertThat(value("leaderboard.rank:race", robin)).isEqualTo("1")
    }

    @Test
    fun anyPlaceOfTheEndedBoard() {
        assertThat(value("leaderboard.name:race:1")).isEqualTo("Robin")
        assertThat(value("leaderboard.value:race:1")).isEqualTo("1:23.45")
        assertThat(value("leaderboard.name:race:3")).isEqualTo("") // nobody held it
    }

    @Test
    fun otherTokensStayLive() {
        assertThat(value("leaderboard.rank:other_board")).isNull()
        assertThat(value("leaderboard.locked:race")).isNull()
        assertThat(value("timers.best:other_timer")).isNull()
        assertThat(value("timers.last:snowy_peaks_timer")).isNull()
        assertThat(value("stats.amount:snowy_peaks_timer")).isNull() // the board ranks a timer, not a stat
        assertThat(value("player_nick")).isNull()
    }

    @Test
    fun aRecipientNotOnTheBoardGetsNoValues() {
        assertThat(value("player_name", stranger)).isNull()
        assertThat(value("timers.best:snowy_peaks_timer", stranger)).isNull()
    }

    @Test
    fun thePlaceNeedsNoSettings() {
        // The board was deleted (or isn't loaded here): the place still shows, the formatted values stay live
        assertThat(ended.value(Placeholders.parse("leaderboard.rank:race")!!, robin, null)).isEqualTo("1")
        assertThat(ended.value(Placeholders.parse("leaderboard.value:race:1")!!, robin, null)).isNull()
    }

    @Test
    fun aStatBoardAnswersItsStat() {
        val stat = RewardBoard("brew", "stat", "brew_pts", Board(false, listOf(Board.Entry(1, robin, "Robin", 42))))
        val brew = Leaderboard("brew", "stat", "brew_pts", 3, "#%rank% %name%", "-")
        assertThat(stat.value(Placeholders.parse("stats.amount:brew_pts")!!, robin, brew)).isEqualTo("42")
        assertThat(stat.value(Placeholders.parse("timers.best:brew_pts")!!, robin, brew)).isNull()
    }
}
