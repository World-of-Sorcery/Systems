package me.hektortm.wossystems.systems.moderation

import me.hektortm.wosCore.api.ApiException
import me.hektortm.wossystems.player.PlayerSession
import me.hektortm.wossystems.systems.moderation.ModerationFixtures.STEVE
import me.hektortm.wossystems.systems.moderation.ModerationFixtures.entry
import org.assertj.core.api.Assertions.assertThat
import org.bukkit.entity.Player
import org.bukkit.event.player.PlayerJoinEvent
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.mockito.Mockito.mock
import org.mockito.Mockito.`when`
import java.util.concurrent.CompletableFuture
import java.util.logging.Logger

/** Warnings are shown one after the other, oldest first, until each is confirmed. */
class WarningDialogsTest {
    private val session = PlayerSession(STEVE, "Steve")
    private val player = mock(Player::class.java)
    private val client = mock(ModerationClient::class.java)
    private val shown = ArrayList<Long>()
    private val putAway = ArrayList<Int>()
    private var press: () -> Unit = {}
    private val delayed = ArrayList<Pair<Long, () -> Unit>>()
    private val dialogs = WarningDialogs(
        client, { if (it == STEVE) session else null }, { putAway.add(shown.size) }, { _, w, confirm -> shown.add(w.id); press = confirm },
        { ticks, task -> delayed.add(ticks to task) }, { it.run() }, Logger.getLogger("test"),
    )

    @BeforeEach
    fun twoWarnings() {
        `when`(player.uniqueId).thenReturn(STEVE)
        `when`(player.isOnline).thenReturn(true)
        session.warnings.add(entry(EntryKind.WARNING, id = 1))
        session.warnings.add(entry(EntryKind.WARNING, id = 2))
    }

    private fun confirming(id: Long, answer: CompletableFuture<ModerationEntry>) {
        `when`(client.confirm(id)).thenReturn(answer)
    }

    @Test
    fun theOldestComesFirst() {
        assertThat(dialogs.next(session)?.id).isEqualTo(1)
        session.warnings.clear()
        assertThat(dialogs.next(session)).isNull()
        dialogs.showNext(player)
        assertThat(shown).isEmpty()
    }

    /** The dialog takes the place of an open mail package, whose items would be out of reach. */
    @Test
    fun whatIsOpenIsPutAwayFirst() {
        dialogs.showNext(player)
        assertThat(putAway).containsExactly(0) // before the warning was shown
        session.warnings.clear()
        dialogs.showNext(player)
        assertThat(putAway).hasSize(1) // nothing to show: nothing is closed
    }

    @Test
    fun confirmingShowsTheNext() {
        confirming(1, CompletableFuture.completedFuture(entry(EntryKind.WARNING, id = 1)))
        confirming(2, CompletableFuture.completedFuture(entry(EntryKind.WARNING, id = 2)))
        dialogs.showNext(player)
        press()
        assertThat(shown).containsExactly(1L, 2L)
        press()
        assertThat(shown).containsExactly(1L, 2L)
        assertThat(session.warnings).isEmpty()
    }

    @Test
    fun aFailedConfirmWaitsForTheNextJoin() {
        confirming(1, CompletableFuture.failedFuture(ApiException(503, "x", "down")))
        dialogs.showNext(player)
        press()
        assertThat(shown).containsExactly(1L)
        assertThat(session.warnings).hasSize(2)
    }

    @Test
    fun shownThreeSecondsAfterTheJoin() {
        val event = mock(PlayerJoinEvent::class.java)
        `when`(event.player).thenReturn(player)
        dialogs.onJoin(event)
        assertThat(shown).isEmpty()
        assertThat(delayed.single().first).isEqualTo(60L)
        `when`(player.isOnline).thenReturn(false)
        delayed.single().second()
        assertThat(shown).isEmpty()
        `when`(player.isOnline).thenReturn(true)
        delayed.single().second()
        assertThat(shown).containsExactly(1L)
    }
}
