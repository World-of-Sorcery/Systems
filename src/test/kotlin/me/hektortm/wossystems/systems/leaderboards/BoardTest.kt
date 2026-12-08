package me.hektortm.wossystems.systems.leaderboards

import com.google.gson.JsonParser
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.entry
import org.junit.jupiter.api.Test
import java.util.UUID

class BoardTest {

    @Test
    fun parsesEntries() {
        val b = Board.parse(
            JsonParser.parseString(
                """
                {"locked": true, "entries": [
                  {"rank": 1, "uuid": "00000000-0000-0000-0000-000000000001", "name": "Alex", "value": 9},
                  {"rank": 2, "uuid": "00000000-0000-0000-0000-000000000002", "name": "Sam", "value": 5}
                ]}
                """.trimIndent(),
            ),
        )
        assertThat(b.locked).isTrue()
        assertThat(b.entries).containsExactly(
            Board.Entry(1, UUID.fromString("00000000-0000-0000-0000-000000000001"), "Alex", 9),
            Board.Entry(2, UUID.fromString("00000000-0000-0000-0000-000000000002"), "Sam", 5),
        )
        assertThat(b.entry(2)!!.name).isEqualTo("Sam")
        assertThat(b.entry(3)).isNull()
    }

    @Test
    fun parsesPlayerRanks() {
        assertThat(
            Board.parseRanks(
                JsonParser.parseString(
                    """{"ranks": [{"uuid": "00000000-0000-0000-0000-000000000003", "rank": 7, "value": 2}, {"uuid": "nope", "rank": 1}]}""",
                ),
            ),
        ).containsExactly(entry(UUID.fromString("00000000-0000-0000-0000-000000000003"), 7))
        assertThat(Board.parseRanks(null)).isEmpty()
    }

    @Test
    fun malformedIsEmpty() {
        assertThat(Board.parse(null)).isEqualTo(Board.EMPTY)
        assertThat(Board.parse(JsonParser.parseString("[1, 2]"))).isEqualTo(Board.EMPTY)
        assertThat(Board.parse(JsonParser.parseString("{\"entries\": [{\"rank\": 1, \"uuid\": \"nope\"}]}")).entries).isEmpty()
    }
}
