package me.hektortm.wossystems.player

import com.google.gson.JsonParser
import me.hektortm.wosCore.api.ApiException
import me.hektortm.wosCore.api.WosApi
import net.kyori.adventure.text.Component
import org.assertj.core.api.Assertions.assertThat
import org.bukkit.event.player.AsyncPlayerPreLoginEvent
import org.bukkit.event.player.AsyncPlayerPreLoginEvent.Result
import org.bukkit.plugin.Plugin
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.mockito.ArgumentMatchers.any
import org.mockito.ArgumentMatchers.anyLong
import org.mockito.ArgumentMatchers.eq
import org.mockito.Mockito.mock
import org.mockito.Mockito.never
import org.mockito.Mockito.times
import org.mockito.Mockito.verify
import org.mockito.Mockito.`when`
import java.time.Instant
import java.util.UUID
import java.util.logging.Logger

/** A banned player is refused before anything of them is loaded on this server. */
class PlayerSessionsBanTest {
    private val api = mock(WosApi::class.java)
    private val plugin = mock(Plugin::class.java).also { `when`(it.logger).thenReturn(Logger.getLogger("test")) }
    private val handoff = mock(Handoff::class.java)
    private val event = mock(AsyncPlayerPreLoginEvent::class.java)
    private val screen = Component.text("banned")
    private val loaded = ArrayList<PlayerSession>()
    private val sessions = PlayerSessions(plugin, api)

    @BeforeEach
    fun login() {
        `when`(event.uniqueId).thenReturn(STEVE)
        `when`(event.name).thenReturn("Steve")
        `when`(event.loginResult).thenReturn(Result.ALLOWED)
        `when`(handoff.acquire(STEVE, "Steve")).thenReturn(true)
        sessions.useHandoff(handoff)
        sessions.onLoad { loaded.add(it) }
        sessions.refuseWhen { s -> if (s.activeBan(Instant.now()) != null) screen else null }
    }

    private fun sessionWithBanUntil(expires: String) {
        `when`(api.getJson("/v1/players/$STEVE/session")).thenReturn(
            JsonParser.parseString(
                """{"player": {"uuid": "$STEVE", "username": "Steve"}, "moderation": {"ban": {"id": 1, "player_uuid": "$STEVE",
                    "kind": "ban", "reason": "x", "created_at": "2020-01-01T00:00:00Z", "expires_at": $expires}, "mute": null, "warnings": []}}""",
            ),
        )
    }

    @Test
    fun aBannedPlayerIsRefused() {
        sessionWithBanUntil("null")
        sessions.onPreLogin(event)
        verify(event).disallow(Result.KICK_BANNED, screen)
        assertThat(loaded).isEmpty()
        assertThat(sessions.get(STEVE)).isNull()
        verify(handoff).releaseAfterQuit(eq(STEVE) ?: STEVE, anyLong())
    }

    @Test
    fun anExpiredBanLetsThemIn() {
        sessionWithBanUntil("\"2020-01-02T00:00:00Z\"")
        sessions.onPreLogin(event)
        verify(event, never()).disallow(any(Result::class.java), any(Component::class.java))
        assertThat(loaded).hasSize(1)
        assertThat(sessions.get(STEVE)).isNotNull()
    }

    @Test
    fun aNewVisitEndsTheLastOneAndASwitchDoesNot() {
        sessionWithBanUntil("\"2020-01-02T00:00:00Z\"")
        sessions.onPreLogin(event)
        verify(api).send("DELETE", "/v1/players/$STEVE/visit", null)

        `when`(handoff.switchedHere(STEVE)).thenReturn(true)
        sessions.onPreLogin(event)
        verify(api, times(1)).send("DELETE", "/v1/players/$STEVE/visit", null)
    }

    @Test
    fun withoutTheApiNobodyComesIn() {
        `when`(api.getJson("/v1/players/$STEVE/session")).thenThrow(ApiException(0, "unreachable", "down"))
        sessions.onPreLogin(event)
        @Suppress("DEPRECATION")
        verify(event).disallow(Result.KICK_OTHER, PlayerSessions.KICK_MESSAGE)
        assertThat(sessions.get(STEVE)).isNull()
        verify(handoff).releaseAfterQuit(eq(STEVE) ?: STEVE, anyLong())
    }

    private companion object {
        val STEVE: UUID = UUID.fromString("11111111-2222-3333-4444-555555555555")
    }
}
