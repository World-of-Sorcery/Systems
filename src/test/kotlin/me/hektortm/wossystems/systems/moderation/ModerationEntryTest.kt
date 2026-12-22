package me.hektortm.wossystems.systems.moderation

import com.google.gson.JsonParser
import me.hektortm.wossystems.player.PlayerSession
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import java.time.Instant
import java.util.UUID

class ModerationEntryTest {

    private val ends = Instant.parse("2026-12-23T12:00:00Z")

    private fun entry(kind: String, more: String = "") = ModerationEntry.fromJson(
        JsonParser.parseString(
            """{"id": 128, "player_uuid": "$PLAYER", "player_name": "Steve", "kind": "$kind", "reason": "Griefing",
                "actor_uuid": null, "actor_name": "Console", "source": "console", "created_at": "2026-12-22T12:00:00.123456Z",
                "expires_at": "2026-12-23T12:00:00Z", "confirmed_at": null, "revoked_at": null $more}""",
        ).asJsonObject,
    )

    @Test
    fun readsAnEntry() {
        val e = entry("ban")!!
        assertThat(e.id).isEqualTo(128)
        assertThat(e.player).isEqualTo(PLAYER)
        assertThat(e.playerName).isEqualTo("Steve")
        assertThat(e.kind).isEqualTo(EntryKind.BAN)
        assertThat(e.reason).isEqualTo("Griefing")
        assertThat(e.actor).isNull()
        assertThat(e.actorName).isEqualTo("Console")
        assertThat(e.expiresAt).isEqualTo(ends)
        assertThat(e.revokedAt).isNull()
    }

    @Test
    fun anUnknownKindIsNoEntry() {
        assertThat(entry("filter")).isNull()
    }

    @Test
    fun aMuteThatEndsWhileOnlineStopsCounting() {
        val s = PlayerSession(PLAYER, "Steve")
        s.mute = entry("mute")
        assertThat(s.activeMute(ends.minusSeconds(1))).isEqualTo(s.mute)
        assertThat(s.activeMute(ends)).isNull()
        assertThat(s.activeBan(ends.minusSeconds(1))).isNull()
    }

    @Test
    fun onlyAnUnrevokedMuteOrBanIsActive() {
        val before = ends.minusSeconds(1)
        assertThat(entry("ban")!!.activeAt(before)).isTrue()
        assertThat(entry("ban", """, "revoked_at": "2026-12-22T13:00:00Z", "revoked_by_name": "Mod" """)!!.activeAt(before)).isFalse()
        assertThat(entry("warning")!!.activeAt(before)).isFalse()
        assertThat(entry("ban")!!.copy(expiresAt = null).activeAt(ends.plusSeconds(999_999_999))).isTrue()
    }

    private companion object {
        val PLAYER: UUID = UUID.fromString("11111111-2222-3333-4444-555555555555")
    }
}
