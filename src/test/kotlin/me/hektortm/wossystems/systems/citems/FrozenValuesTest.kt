package me.hektortm.wossystems.systems.citems

import me.hektortm.wossystems.placeholder.Placeholders
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test

/** A frozen citem's saved placeholder values: kept as given, new tokens saved once, layout tokens live. */
class FrozenValuesTest {

    /** Live values as on the day the item was given: the holder is Paul, the score 17. */
    private fun live(token: Placeholders.Token): String? {
        return when (token.raw) {
            "player_name" -> "Paul"
            "stats.amount:test" -> "17"
            "glyph:star" -> "★"
            else -> null
        }
    }

    private fun fill(text: String, lookup: (Placeholders.Token) -> String?): String? =
        Placeholders.replace(text) { lookup(it) }

    @Test
    fun theFirstFillSavesEveryValueToken() {
        val saved = FrozenValues.read(null)
        val text = fill("Dear {player_name}, {stats.amount:test}/20", FrozenValues.lookup(saved, ::live))
        assertThat(text).isEqualTo("Dear Paul, 17/20")
        assertThat(saved).containsExactlyEntriesOf(mapOf("player_name" to "Paul", "stats.amount:test" to "17"))
    }

    @Test
    fun savedValuesWinOverLiveOnes() {
        // Given to Anna later, or the portal changed the text: Paul's values stay
        val saved = FrozenValues.read("""{"player_name":"Paul","stats.amount:test":"17"}""")
        val text = fill("Score of {player_name}: {stats.amount:test}", FrozenValues.lookup(saved) { "Anna" })
        assertThat(text).isEqualTo("Score of Paul: 17")
    }

    @Test
    fun aTokenAddedByAnEditIsFilledLiveAndSaved() {
        val saved = FrozenValues.read("""{"player_name":"Paul"}""")
        fill("{player_name} {stats.amount:test}", FrozenValues.lookup(saved, ::live))
        assertThat(saved).containsEntry("stats.amount:test", "17")
    }

    @Test
    fun layoutAndUnknownTokensAreNotSaved() {
        val saved = FrozenValues.read(null)
        val text = fill("{glyph:star} {nope.x:y}", FrozenValues.lookup(saved, ::live))
        assertThat(text).isEqualTo("★ {nope.x:y}")
        assertThat(saved).isEmpty()
    }

    @Test
    fun valuesSurviveWritingAndReading() {
        val values = mapOf("player_name" to "Paul", "stats.amount:test" to "17", "q" to "a \"quote\"")
        assertThat(FrozenValues.read(FrozenValues.write(values))).containsExactlyEntriesOf(values)
    }

    @Test
    fun brokenStoredValuesReadAsNone() {
        assertThat(FrozenValues.read("not json {")).isEmpty()
        assertThat(FrozenValues.read("[1,2]")).isEmpty()
        assertThat(FrozenValues.read("")).isEmpty()
    }

    @Test
    fun givenValuesAreSavedForTheTemplatesTokensOnly() {
        // A leaderboard reward: the ended board knows the place and the time, not the glyph or the balance
        val saved = FrozenValues.read(null)
        val given = { t: Placeholders.Token ->
            when (t.raw) {
                "leaderboard.rank:race" -> "1"
                "timers.best:snowy" -> "1:23.45"
                "glyph:star" -> "x"
                "economy.balance:gold" -> null
                else -> "unused"
            }
        }
        FrozenValues.give(saved, listOf("{glyph:star} #{leaderboard.rank:race}", """[["Time {timers.best:snowy}","{economy.balance:gold}"]]"""), given)
        assertThat(saved).containsExactlyEntriesOf(mapOf("leaderboard.rank:race" to "1", "timers.best:snowy" to "1:23.45"))
    }

    @Test
    fun givenValuesWinWithoutSavingLiveOnes() {
        // Not frozen: the given values show, the rest stays live and is not saved
        val saved = FrozenValues.read("""{"player_name":"Robin"}""")
        val text = fill("{player_name}: {stats.amount:test}", FrozenValues.lookupSaved(saved, ::live))
        assertThat(text).isEqualTo("Robin: 17")
        assertThat(saved).containsExactlyEntriesOf(mapOf("player_name" to "Robin"))
    }
}
