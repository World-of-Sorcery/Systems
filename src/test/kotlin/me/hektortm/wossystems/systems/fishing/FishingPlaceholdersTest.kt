package me.hektortm.wossystems.systems.fishing

import me.hektortm.wossystems.systems.fishing.model.FishingSettings
import me.hektortm.wossystems.systems.fishing.model.JournalEntry
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test

class FishingPlaceholdersTest {

    private val on = FishingSettings(xpStat = "fishing_xp", levels = listOf(100, 200))
    private val off = FishingSettings(xpStat = "")
    private val catches = listOf("bass", "trout", "koi")
    private val journal = mapOf("bass" to JournalEntry(3, null), "koi" to JournalEntry(1, 55.5))

    private fun value(key: String, s: FishingSettings = on, xp: Long = 0, entries: Map<String, JournalEntry> = journal) =
        FishingPlaceholders.value(key, s, { xp }, { entries }, { catches })

    @Test
    fun countsTheJournalAndTheCatches() {
        assertThat(value("journal")).isEqualTo("2")
        assertThat(value("journal_total")).isEqualTo("3")
    }

    @Test
    fun journalLeavesOutDeletedCatchesAndEmptyEntries() {
        val entries = journal + mapOf("gone" to JournalEntry(5, null), "trout" to JournalEntry(0, null))
        assertThat(value("journal", entries = entries)).isEqualTo("2")
        assertThat(value("journal", entries = emptyMap())).isEqualTo("0")
    }

    @Test
    fun levelAndXpFromTheStat() {
        assertThat(value("xp", xp = 150)).isEqualTo("150")
        assertThat(value("level", xp = 0)).isEqualTo("1")
        assertThat(value("level", xp = 150)).isEqualTo("2")
        assertThat(value("level", xp = 300)).isEqualTo("3")
        assertThat(value("level", xp = 9999)).isEqualTo("3")
    }

    @Test
    fun withoutLevelsLevelIsOneAndXpIsZero() {
        assertThat(value("level", off, xp = 500)).isEqualTo("1")
        assertThat(value("xp", off, xp = 500)).isEqualTo("0")
    }

    @Test
    fun levelAndXpDoNotTouchTheJournalOrTheCatches() {
        for (key in listOf("level", "xp")) {
            FishingPlaceholders.value(
                key, on, { 150L },
                { error("journal asked for $key") }, { error("catches asked for $key") },
            )
        }
    }

    @Test
    fun journalTotalAsksForTheCatchesOnly() {
        val total = FishingPlaceholders.value("journal_total", on, { error("xp") }, { error("journal") }, { catches })
        assertThat(total).isEqualTo("3")
    }

    @Test
    fun anUnknownKeyIsNoValue() {
        assertThat(value("nope")).isNull()
    }
}
