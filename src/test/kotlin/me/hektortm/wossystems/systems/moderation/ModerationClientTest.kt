package me.hektortm.wossystems.systems.moderation

import com.google.gson.JsonParser
import me.hektortm.wosCore.api.ApiException
import me.hektortm.wosCore.api.WosApi
import me.hektortm.wossystems.systems.moderation.ModerationFixtures.MOD
import me.hektortm.wossystems.systems.moderation.ModerationFixtures.STEVE
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.Test
import org.mockito.Mockito.mock
import org.mockito.Mockito.`when`
import java.time.Duration

class ModerationClientTest {
    private val api = mock(WosApi::class.java)
    private val client = ModerationClient(api) { it.run() }
    private val base = "/v1/server/moderation"
    private val asMod = mapOf("X-Actor-Uuid" to MOD.toString())

    private fun json(id: Int, kind: String) = JsonParser.parseString(
        """{"id": $id, "player_uuid": "$STEVE", "player_name": "Steve", "kind": "$kind", "reason": "x", "actor_name": "Mod", "created_at": "2026-12-22T12:00:00Z"}""",
    )

    @Test
    fun createsEntries() {
        `when`(api.send("POST", "$base/players/$STEVE/entries", mapOf("kind" to "ban", "reason" to "x", "duration_seconds" to 60L), asMod)).thenReturn(json(1, "ban"))
        `when`(api.send("POST", "$base/players/$STEVE/entries", mapOf("kind" to "mute", "reason" to "x", "permanent" to true), mapOf())).thenReturn(json(2, "mute"))
        `when`(api.send("POST", "$base/players/$STEVE/entries", mapOf("kind" to "warning", "reason" to "x"), asMod)).thenReturn(json(3, "warning"))
        assertThat(client.create(STEVE, EntryKind.BAN, "x", PunishTime.For(Duration.ofMinutes(1)), MOD).get().id).isEqualTo(1)
        assertThat(client.create(STEVE, EntryKind.MUTE, "x", PunishTime.Permanent, null).get().id).isEqualTo(2)
        assertThat(client.create(STEVE, EntryKind.WARNING, "x", null, MOD).get().id).isEqualTo(3)
    }

    @Test
    fun saysWhetherTheStaffMemberMayShorten() {
        val body = mapOf("kind" to "ban", "reason" to "x", "duration_seconds" to 60L, "may_revoke" to true)
        `when`(api.send("POST", "$base/players/$STEVE/entries", body, asMod)).thenReturn(json(1, "ban"))
        assertThat(client.create(STEVE, EntryKind.BAN, "x", PunishTime.For(Duration.ofMinutes(1)), MOD, mayRevoke = true).get().id).isEqualTo(1)
    }

    @Test
    fun readsWhatReplacedAnEntry() {
        val json = json(1, "ban").asJsonObject
        assertThat(ModerationEntry.fromJson(json)?.replacedBy).isNull()
        json.addProperty("replaced_by", 7)
        assertThat(ModerationEntry.fromJson(json)?.replacedBy).isEqualTo(7)
    }

    @Test
    fun revokesConfirmsAndReads() {
        `when`(api.send("POST", "$base/players/$STEVE/revoke", mapOf("kind" to "mute", "reason" to "x"), asMod)).thenReturn(json(1, "mute"))
        `when`(api.send("POST", "$base/entries/4/confirm", null, mapOf())).thenReturn(json(4, "warning"))
        `when`(api.getJson("$base/entries/5")).thenReturn(json(5, "kick"))
        `when`(api.getJson("$base/players/$STEVE")).thenReturn(
            JsonParser.parseString("""{"entries": [${json(7, "ban")}, ${json(6, "filter")}], "strikes": 2}"""),
        )
        assertThat(client.revokeActive(STEVE, EntryKind.MUTE, "x", MOD).get().id).isEqualTo(1)
        assertThat(client.confirm(4).get().id).isEqualTo(4)
        assertThat(client.entry(5).get().kind).isEqualTo(EntryKind.KICK)
        val history = client.history(STEVE).get()
        assertThat(history.entries.map { it.id }).containsExactly(7L)
        assertThat(history.strikes).isEqualTo(2)
    }

    @Test
    fun failuresAreInTheFuture() {
        `when`(api.getJson("$base/entries/5")).thenThrow(ApiException(404, "entry_not_found", "no such entry"))
        assertThatThrownBy { client.entry(5).get() }.hasCauseInstanceOf(ApiException::class.java)
    }
}
