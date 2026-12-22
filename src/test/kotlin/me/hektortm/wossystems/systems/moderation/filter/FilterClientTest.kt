package me.hektortm.wossystems.systems.moderation.filter

import com.google.gson.JsonParser
import me.hektortm.wosCore.api.WosApi
import me.hektortm.wossystems.systems.moderation.ModerationFixtures.MOD
import me.hektortm.wossystems.systems.moderation.ModerationFixtures.NOW
import me.hektortm.wossystems.systems.moderation.ModerationFixtures.STEVE
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import org.mockito.Mockito.mock
import org.mockito.Mockito.verify
import org.mockito.Mockito.`when`
import java.util.UUID

class FilterClientTest {
    private val api = mock(WosApi::class.java)
    private val client = FilterClient(api, { it.run() }, "live-1")
    private val key = UUID.randomUUID()

    @Test
    fun readsTheWords() {
        `when`(api.getJson("/v1/server/moderation/filter")).thenReturn(
            JsonParser.parseString("""{"words": [{"id": 1, "word": "bad", "match": "anywhere", "action": "flag", "phrases": ["not bad"]}]}"""),
        )
        assertThat(client.words().get()).containsExactly(FilterWord("bad", anywhere = true, censor = false, phrases = listOf("not bad")))
    }

    @Test
    fun sendsAFlag() {
        val line = ChatLine(UUID.randomUUID(), NOW, STEVE, "Steve", "so bad", listOf(Hit("bad", 3, 6, true)))
        client.putCase(ChatCase(key, CaseKind.FLAG, STEVE, setOf("bad"), listOf(line))).get()
        verify(api).send(
            "PUT", "/v1/server/moderation/cases/$key",
            mapOf(
                "kind" to "flag", "player" to STEVE.toString(), "words" to listOf("bad"), "server" to "live-1",
                "lines" to listOf(
                    mapOf("id" to line.id.toString(), "at" to "2026-12-22T12:00:00Z", "uuid" to STEVE.toString(), "name" to "Steve", "text" to "so bad", "hits" to listOf(listOf(3, 6))),
                ),
            ),
            mapOf(),
        )
    }

    @Test
    fun sendsAReport() {
        client.putCase(ChatCase(key, CaseKind.REPORT, STEVE, setOf(), listOf(), Reporter(MOD, "Mod", "insults me"))).get()
        verify(api).send(
            "PUT", "/v1/server/moderation/cases/$key",
            mapOf(
                "kind" to "report", "player" to STEVE.toString(), "words" to listOf<String>(), "server" to "live-1", "lines" to listOf<Any>(),
                "reporter" to MOD.toString(), "reporter_name" to "Mod", "reason" to "insults me",
            ),
            mapOf(),
        )
    }

    @Test
    fun tellsAJoinsAddressAndReadsWhoIsBanned() {
        `when`(api.send("PUT", "/v1/server/moderation/players/$STEVE/ip", mapOf("ip" to "203.0.113.7"), mapOf()))
            .thenReturn(JsonParser.parseString("""{"banned": ["Alex"]}"""))
        assertThat(client.joined(STEVE, "203.0.113.7").get()).containsExactly("Alex")
    }

    @Test
    fun sendsAPrivateMessage() {
        client.putMessage(key, PrivateMessage(STEVE, "Steve", MOD, "Mod", "hi", NOW)).get()
        verify(api).send(
            "PUT", "/v1/server/moderation/dms/$key",
            mapOf("from" to STEVE.toString(), "from_name" to "Steve", "to" to MOD.toString(), "to_name" to "Mod", "text" to "hi", "sent_at" to "2026-12-22T12:00:00Z"),
            mapOf(),
        )
    }
}
