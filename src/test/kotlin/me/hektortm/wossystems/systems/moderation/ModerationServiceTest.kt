package me.hektortm.wossystems.systems.moderation

import me.hektortm.wosCore.api.ApiException
import me.hektortm.wossystems.permission.Permissions
import me.hektortm.wossystems.player.PlayerSession
import me.hektortm.wossystems.systems.moderation.ModerationFixtures.MOD
import me.hektortm.wossystems.systems.moderation.ModerationFixtures.NOW
import me.hektortm.wossystems.systems.moderation.ModerationFixtures.STEVE
import me.hektortm.wossystems.systems.moderation.ModerationFixtures.entry
import net.kyori.adventure.text.Component
import org.assertj.core.api.Assertions.assertThat
import org.bukkit.entity.Player
import org.junit.jupiter.api.Test
import org.mockito.ArgumentMatchers.any
import org.mockito.Mockito.mock
import org.mockito.Mockito.never
import org.mockito.Mockito.times
import org.mockito.Mockito.verify
import org.mockito.Mockito.`when`
import java.time.Instant
import java.util.UUID
import java.util.concurrent.CompletableFuture
import java.util.logging.Logger

class ModerationServiceTest {

    private val session = PlayerSession(STEVE, "Steve")
    private val steve = player(STEVE)
    private val mod = player(MOD, notify = true)
    private val other = player(UUID.randomUUID(), notify = true)
    private val kicked = ArrayList<Component>()
    private val warned = ArrayList<Player>()
    private val client = mock(ModerationClient::class.java)
    private var now: Instant = NOW
    private val texts = ModerationTexts(ModerationFixtures.lang())
    private val service = ModerationService(
        client, texts, { if (it == STEVE) session else null }, { listOf(steve, mod, other) },
        { p, text -> check(p === steve); kicked.add(text) }, { warned.add(it) }, { it.run() }, { now }, Logger.getLogger("test"),
    )

    private fun player(uuid: UUID, notify: Boolean = false): Player = mock(Player::class.java).also {
        `when`(it.uniqueId).thenReturn(uuid)
        `when`(it.hasPermission(Permissions.MODERATION_NOTIFY.permission)).thenReturn(notify)
    }

    private fun linesTo(p: Player, n: Int) = verify(p, times(n)).sendMessage(any(Component::class.java))

    @Test
    fun appliesOnce() {
        val ban = entry(EntryKind.BAN)
        service.apply(ban)
        service.apply(ban)
        assertThat(kicked).containsExactly(texts.banScreen(ban, NOW))
        linesTo(other, 1)
        service.apply(ban.copy(revokedAt = NOW, revokedBy = MOD, revokedByName = "Mod"))
        linesTo(other, 2)
        assertThat(kicked).hasSize(1)
        assertThat(session.activeBan(NOW)).isNull()
    }

    @Test
    fun aMuteCountsUntilItIsLifted() {
        val mute = entry(EntryKind.MUTE)
        service.apply(mute)
        assertThat(service.mutedNotice(steve)).isEqualTo(texts.muted(mute, NOW))
        linesTo(steve, 1)
        service.apply(mute.copy(revokedAt = NOW))
        assertThat(service.mutedNotice(steve)).isNull()
        linesTo(steve, 2)
        assertThat(service.mutedNotice(other)).isNull()
    }

    @Test
    fun aMuteThatEndsNeedsNoMessage() {
        service.apply(entry(EntryKind.MUTE, expiresAt = NOW.plusSeconds(60)))
        now = NOW.plusSeconds(60)
        assertThat(service.mutedNotice(steve)).isNull()
    }

    @Test
    fun anOldRevokeKeepsTheNewMute() {
        service.apply(entry(EntryKind.MUTE, id = 2))
        service.apply(entry(EntryKind.MUTE, id = 1, revoked = true))
        assertThat(session.activeMute(NOW)?.id).isEqualTo(2)
        linesTo(steve, 1) // not told that they may talk again
    }

    @Test
    fun lateMessagesChangeNothing() {
        service.apply(entry(EntryKind.MUTE, id = 2))
        service.apply(entry(EntryKind.MUTE, id = 1)) // fetched before #2 replaced it
        assertThat(session.activeMute(NOW)?.id).isEqualTo(2)
        service.apply(entry(EntryKind.MUTE, id = 2, revoked = true))
        service.apply(entry(EntryKind.MUTE, id = 3, revoked = true))
        service.apply(entry(EntryKind.MUTE, id = 3)) // the first fetch came back last
        assertThat(session.activeMute(NOW)).isNull()
    }

    @Test
    fun aKickDisconnects() {
        val kick = entry(EntryKind.KICK)
        service.apply(kick)
        assertThat(kicked).containsExactly(texts.kickScreen(kick))
        service.apply(entry(EntryKind.KICK, id = 7, revoked = true))
        assertThat(kicked).hasSize(1)
    }

    @Test
    fun warningsWaitInTheSession() {
        service.apply(entry(EntryKind.WARNING, id = 1))
        service.apply(entry(EntryKind.WARNING, id = 2))
        assertThat(session.warnings.map { it.id }).containsExactly(1L, 2L)
        assertThat(warned).containsExactly(steve, steve)
        service.apply(entry(EntryKind.WARNING, id = 1, revoked = true))
        assertThat(session.warnings.map { it.id }).containsExactly(2L)
    }

    /** The login loaded the warning already, then its message arrives. */
    @Test
    fun aWarningIsInTheSessionOnce() {
        session.warnings.add(entry(EntryKind.WARNING, id = 1))
        service.apply(entry(EntryKind.WARNING, id = 1))
        assertThat(session.warnings).hasSize(1)
    }

    /** Banned between the login's load and the join: the message found no player to disconnect. */
    @Test
    fun aBanDuringTheLoginDisconnectsAtTheJoin() {
        service.enforceAtJoin(steve)
        assertThat(kicked).isEmpty()
        session.ban = entry(EntryKind.BAN)
        service.enforceAtJoin(steve)
        assertThat(kicked).hasSize(1)
    }

    @Test
    fun notesTellNobody() {
        service.apply(entry(EntryKind.NOTE))
        for (p in listOf(steve, mod, other)) verify(p, never()).sendMessage(any(Component::class.java))
    }

    @Test
    fun theActorGetsNoStaffLine() {
        service.apply(entry(EntryKind.KICK))
        linesTo(mod, 0)
        linesTo(other, 1)
        linesTo(steve, 0)
        service.apply(entry(EntryKind.KICK, revoked = true)) // taken back by someone else: the actor hears of it
        linesTo(mod, 1)
    }

    @Test
    fun aMessageFetchesTheEntry() {
        `when`(client.entry(128)).thenReturn(CompletableFuture.completedFuture(entry(EntryKind.MUTE)))
        service.onWebhook("128")
        assertThat(session.activeMute(NOW)?.id).isEqualTo(128)
    }

    @Test
    fun aFailedFetchIsOnlyLogged() {
        `when`(client.entry(5)).thenReturn(CompletableFuture.failedFuture(ApiException(503, "x", "down")))
        service.onWebhook("5")
        service.onWebhook("not a number")
        assertThat(kicked).isEmpty()
    }
}
