package me.hektortm.wossystems.systems.chat

import com.google.gson.JsonObject
import me.hektortm.wosCore.net.Envelope
import me.hektortm.wosCore.presence.NetworkPlayer
import net.kyori.adventure.audience.Audience
import net.kyori.adventure.text.Component
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import java.util.UUID

/** /msg and /r between servers. */
class MsgRulesTest {

    /** A player that remembers what it was sent. */
    private class Viewer : Audience {
        val got = ArrayList<Component>()

        override fun sendMessage(message: Component) {
            got.add(message)
        }
    }

    @Test
    fun msgFindsRemotePlayer() {
        val online = listOf(NetworkPlayer(ALEX, "Alex", "hub"), NetworkPlayer(SAM, "Sam", "live"))
        assertThat(MsgRules.findRemote("alex", "live", online)).contains(NetworkPlayer(ALEX, "Alex", "hub"))
        assertThat(MsgRules.findRemote("Nobody", "live", online)).isEmpty()
        // Listed on this server but not here any more: gone, not elsewhere.
        assertThat(MsgRules.findRemote("Sam", "live", online)).isEmpty()
    }

    @Test
    fun replyRemembersLastPartner() {
        val book = MsgRules.ReplyBook()
        assertThat(book.partnerOf(SAM)).isEmpty()
        book.remember(SAM, ALEX, "Alex")
        assertThat(book.partnerOf(SAM)).contains(MsgRules.Partner(ALEX, "Alex"))
        book.remember(SAM, KIM, "Kim") // the latest one wins
        assertThat(book.partnerOf(SAM)).contains(MsgRules.Partner(KIM, "Kim"))
        book.forget(SAM)
        assertThat(book.partnerOf(SAM)).isEmpty()
    }

    @Test
    fun remoteMessageReachesTheLocalPlayerWhoCanReply() {
        val sam = Viewer()
        val book = MsgRules.ReplyBook()
        val msg = NetworkMsg("live", { it.run() }, { mapOf(SAM to sam)[it] }, book, { name, text -> fromLine(name, text) })
        msg.handle(Envelope("hub", MsgRules.CHANNEL, MsgRules.body(ALEX, "Alex", SAM, "Sam", "hi there"), null))
        assertThat(sam.got).containsExactly(Component.text("Alex: hi there"))
        assertThat(book.partnerOf(SAM)).contains(MsgRules.Partner(ALEX, "Alex"))
    }

    @Test
    fun ownServerAndAbsentPlayersAreSkipped() {
        val sam = Viewer()
        val book = MsgRules.ReplyBook()
        val msg = NetworkMsg("live", { it.run() }, { mapOf(SAM to sam)[it] }, book, { name, text -> fromLine(name, text) })
        msg.handle(Envelope("live", MsgRules.CHANNEL, MsgRules.body(ALEX, "Alex", SAM, "Sam", "own"), null))
        msg.handle(Envelope("hub", MsgRules.CHANNEL, MsgRules.body(ALEX, "Alex", KIM, "Kim", "not here"), null))
        msg.handle(Envelope("hub", MsgRules.CHANNEL, JsonObject(), null)) // bad body
        assertThat(sam.got).isEmpty()
        assertThat(book.partnerOf(KIM)).isEmpty()
    }

    @Test
    fun aMessageFromTheServerIsShownButCannotBeAnswered() {
        val sam = Viewer()
        val book = MsgRules.ReplyBook()
        book.remember(SAM, ALEX, "Alex")
        val msg = NetworkMsg("live", { it.run() }, { mapOf(SAM to sam)[it] }, book, { name, text -> fromLine(name, text) })
        msg.handle(Envelope("hub", MsgRules.CHANNEL, MsgRules.body(MsgRules.SERVER_UUID, MsgRules.SERVER_NAME, SAM, "Sam", "restart in 5"), null))
        assertThat(sam.got).containsExactly(Component.text("Server: restart in 5"))
        // /r still answers the last player, never "Server"
        assertThat(book.partnerOf(SAM)).contains(MsgRules.Partner(ALEX, "Alex"))
    }

    @Test
    fun onlyTheNilUuidIsTheServer() {
        assertThat(MsgRules.isServer(MsgRules.SERVER_UUID)).isTrue()
        assertThat(MsgRules.isServer(ALEX)).isFalse()
    }

    private companion object {
        val ALEX: UUID = UUID.fromString("069a79f4-44e9-4726-a5be-fca90e38aaf5")
        val SAM: UUID = UUID.fromString("28c63f65-52cc-47f0-8246-b16f2176da23")
        val KIM: UUID = UUID.fromString("0a0a0a0a-0000-0000-0000-000000000001")

        fun fromLine(name: String, text: String): Component = Component.text("$name: $text")
    }
}
