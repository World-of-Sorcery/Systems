package me.hektortm.wossystems.systems.moderation.cmd

import me.hektortm.wossystems.systems.moderation.EntryKind
import me.hektortm.wossystems.systems.moderation.ModerationFixtures
import me.hektortm.wossystems.systems.moderation.ModerationFixtures.NOW
import me.hektortm.wossystems.systems.moderation.ModerationFixtures.entry
import me.hektortm.wossystems.systems.moderation.ModerationTexts
import net.kyori.adventure.text.Component
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test

class HistoryPagesTest {
    private val texts = ModerationTexts(ModerationFixtures.lang())

    private fun plain(c: Component) = PlainTextComponentSerializer.plainText().serialize(c)

    private fun legacy(c: Component) = LegacyComponentSerializer.legacySection().serialize(c)

    @Test
    fun eightToAPage() {
        val entries = (17L downTo 1L).map { entry(EntryKind.NOTE, id = it) }
        assertThat(HistoryPages.page(entries, 1).entries.map { it.id }).isEqualTo((17L downTo 10L).toList())
        val last = HistoryPages.page(entries, 99)
        assertThat(last.entries.map { it.id }).containsExactly(1L)
        assertThat(listOf(last.number, last.pages)).containsExactly(3, 3)
        assertThat(HistoryPages.page(entries, 0).number).isEqualTo(1)
        assertThat(HistoryPages.page(entries.take(8), 2).pages).isEqualTo(1)
    }

    @Test
    fun aRevokedEntryIsStruckThrough() {
        val line = texts.historyLine(entry(EntryKind.BAN, revoked = true), NOW)
        assertThat(legacy(line)).contains("§mGriefing")
        assertThat(plain(line)).contains("#128", "BAN", "Griefing", "Mod", "revoked by Admin")
        assertThat(legacy(texts.historyLine(entry(EntryKind.BAN), NOW))).doesNotContain("§m")
    }

    @Test
    fun theLineSaysHowItStands() {
        val end = NOW.plusSeconds(3600)
        assertThat(plain(texts.historyLine(entry(EntryKind.BAN), NOW))).contains("permanent")
        assertThat(plain(texts.historyLine(entry(EntryKind.BAN, revoked = true, replacedBy = 131), NOW))).contains("replaced by #131").doesNotContain("revoked")
        assertThat(plain(texts.historyLine(entry(EntryKind.MUTE, expiresAt = end), NOW))).contains("1 hour left")
        assertThat(plain(texts.historyLine(entry(EntryKind.MUTE, expiresAt = end), end))).contains("over")
        assertThat(plain(texts.historyLine(entry(EntryKind.WARNING), NOW))).contains("not confirmed")
        assertThat(plain(texts.historyLine(entry(EntryKind.WARNING).copy(confirmedAt = NOW), NOW))).contains("confirmed").doesNotContain("not confirmed")
        assertThat(plain(texts.historyLine(entry(EntryKind.NOTE, reason = "&c%player%"), NOW))).contains("&c%player%", "22 Dec 2026 12:00")
    }
}
