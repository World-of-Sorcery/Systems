package me.hektortm.wossystems.systems.magic.cast

import com.google.gson.JsonArray
import com.google.gson.JsonParser
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.within
import org.junit.jupiter.api.Test
import kotlin.math.sqrt

class SongTest {

    private fun notes(json: String): JsonArray = JsonParser.parseString(json).asJsonArray

    @Test
    fun notePitchesAreSemitonesAroundTwelve() {
        assertThat(Song.pitch(12)).isEqualTo(1f)
        assertThat(Song.pitch(0)).isCloseTo(0.5f, within(1e-6f))
        assertThat(Song.pitch(24)).isCloseTo(2f, within(1e-6f))
        assertThat(Song.pitch(18)).isCloseTo(sqrt(2.0).toFloat(), within(1e-6f))
        assertThat(Song.pitch(-3)).isCloseTo(0.5f, within(1e-6f)) // clamped like the API's range
    }

    @Test
    fun waitsPlaceTheNextNoteAndZeroMakesAChord() {
        val s = Song.schedule(notes("""
                [{"sound":"minecraft:block.note_block.harp","note":12,"wait":4},
                 {"sound":"minecraft:block.note_block.bass","note":0},
                 {"sound":"minecraft:block.note_block.bell","volume":0.5,"wait":2},
                 {"sound":"minecraft:block.note_block.hat"}]"""), 1)
        assertThat(s.map { it.tick }).containsExactly(0, 4, 4, 6)
        assertThat(s[1].pitch).isCloseTo(0.5f, within(1e-6f))
        assertThat(s[2].volume).isEqualTo(0.5f)
        assertThat(s[3].volume).isEqualTo(1f)
        assertThat(s[3].pitch).isEqualTo(1f)
    }

    @Test
    fun loopsRepeatAfterTheWholeSong() {
        val s = Song.schedule(notes("""[{"sound":"a","wait":3},{"sound":"b","wait":5}]"""), 3)
        assertThat(s.map { it.tick }).containsExactly(0, 3, 8, 11, 16, 19)
        assertThat(s.map { it.sound }).containsExactly("a", "b", "a", "b", "a", "b")
    }

    @Test
    fun anEntryWithoutSoundIsSkippedButKeepsItsWait() {
        val s = Song.schedule(notes("""[{"note":5,"wait":10},7,{"sound":"x","wait":500},{"sound":"y"}]"""), 1)
        assertThat(s.map { it.sound }).containsExactly("x", "y")
        assertThat(s.map { it.tick }).containsExactly(10, 210) // a wait is capped at 200 ticks
    }
}
