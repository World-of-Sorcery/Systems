package me.hektortm.wossystems.systems.fishing

import me.hektortm.wossystems.systems.fishing.model.JournalEntry
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test

class FishingJournalTest {

    @Test
    fun firstCatchCreatesTheEntry() {
        assertThat(FishingJournal.merged(null, 2, 12.5)).isEqualTo(JournalEntry(2, 12.5))
        assertThat(FishingJournal.merged(null, 1, null)).isEqualTo(JournalEntry(1, null))
    }

    @Test
    fun caughtGrowsAndBestSizeOnlyGrows() {
        val old = JournalEntry(3, 20.0)
        assertThat(FishingJournal.merged(old, 2, 15.0)).isEqualTo(JournalEntry(5, 20.0))
        assertThat(FishingJournal.merged(old, 1, 25.5)).isEqualTo(JournalEntry(4, 25.5))
        assertThat(FishingJournal.merged(old, 1, null)).isEqualTo(JournalEntry(4, 20.0))
        assertThat(FishingJournal.merged(JournalEntry(1, null), 1, 8.0)).isEqualTo(JournalEntry(2, 8.0))
    }
}
