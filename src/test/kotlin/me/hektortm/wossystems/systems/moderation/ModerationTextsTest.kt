package me.hektortm.wossystems.systems.moderation

import me.hektortm.wossystems.systems.moderation.ModerationFixtures.NOW
import me.hektortm.wossystems.systems.moderation.ModerationFixtures.entry
import net.kyori.adventure.text.Component
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import java.time.Duration

class ModerationTextsTest {

    private val texts = ModerationTexts(ModerationFixtures.lang())
    private val later = NOW.plus(Duration.ofHours(6 * 24 + 4))

    private fun plain(c: Component): String = PlainTextComponentSerializer.plainText().serialize(c)

    @Test
    fun reasonsAreShownAsTyped() {
        // A section sign would colour the text on the client whatever the component says: it is shown as &.
        for (shown in listOf(
            texts.banScreen(entry(EntryKind.BAN, reason = REASON), NOW), texts.kickScreen(entry(EntryKind.KICK, reason = REASON)),
            texts.muted(entry(EntryKind.MUTE, reason = REASON), NOW), texts.staffLine(entry(EntryKind.WARNING, reason = REASON)),
        )) {
            assertThat(plain(shown)).contains("&cHi &a%player% %id%")
        }
    }

    @Test
    fun theBanScreenSaysWhyWhichAndHowLong() {
        val timed = plain(texts.banScreen(entry(EntryKind.BAN, expiresAt = later), NOW))
        assertThat(timed).contains("Griefing", "Ban #128", "Ends: in 6 days 4 hours")
        val permanent = plain(texts.banScreen(entry(EntryKind.BAN), NOW))
        assertThat(permanent).contains("This ban is permanent").doesNotContain("Ends:")
    }

    @Test
    fun theMuteSaysHowLong() {
        assertThat(plain(texts.muted(entry(EntryKind.MUTE, expiresAt = later), NOW))).contains("6 days 4 hours", "Griefing")
        assertThat(plain(texts.muted(entry(EntryKind.MUTE), NOW))).contains("permanent")
    }

    @Test
    fun theStaffLineSaysWhoDidWhat() {
        assertThat(plain(texts.staffLine(entry(EntryKind.BAN, expiresAt = later)))).contains("Mod", "banned", "Steve", "6 days 4 hours", "Griefing")
        assertThat(plain(texts.staffLine(entry(EntryKind.MUTE)))).contains("Mod", "muted", "Steve", "permanently")
        val revoked = plain(texts.staffLine(entry(EntryKind.BAN, revokedBy = ModerationFixtures.STEVE)))
        assertThat(revoked).contains("Admin", "unbanned", "Steve").doesNotContain("Mod")
        for (kind in listOf(EntryKind.WARNING, EntryKind.MUTE, EntryKind.KICK)) {
            assertThat(plain(texts.staffLine(entry(kind, revoked = true)))).contains("Admin", "Steve")
        }
    }

    private companion object {
        const val REASON = "&cHi §a%player% %id%"
    }
}
