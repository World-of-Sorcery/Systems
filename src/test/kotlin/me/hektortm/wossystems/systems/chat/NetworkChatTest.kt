package me.hektortm.wossystems.systems.chat

import com.google.gson.JsonObject
import me.hektortm.wosCore.net.Envelope
import net.kyori.adventure.audience.Audience
import net.kyori.adventure.key.Key
import net.kyori.adventure.nbt.api.BinaryTagHolder
import net.kyori.adventure.text.Component
import net.kyori.adventure.text.TranslatableComponent
import net.kyori.adventure.text.event.ClickEvent
import net.kyori.adventure.text.event.HoverEvent
import net.kyori.adventure.text.format.NamedTextColor
import net.kyori.adventure.text.serializer.gson.GsonComponentSerializer
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test

class NetworkChatTest {

    /** A viewer that remembers what it was sent. */
    private class Viewer : Audience {
        val got = ArrayList<Component>()

        override fun sendMessage(message: Component) {
            got.add(message)
        }
    }

    @Test
    fun skipsOwnServer() {
        val v = Viewer()
        val chat = NetworkChat("live-1", { it.run() }, { listOf<Audience>(v) }, { _, _ -> true })
        chat.handle(chat("live-1", "global", Component.text("hi")))
        assertThat(v.got).isEmpty()
    }

    @Test
    fun stripsCallbacks() {
        val line = Component.text("Alice")
            .clickEvent(ClickEvent.custom(Key.key("paper", "click_callback/x"), BinaryTagHolder.binaryTagHolder("{}")))
            .hoverEvent(HoverEvent.showText(Component.text("Click to view profile")))
            .append(Component.text(" [sword]", NamedTextColor.GRAY).hoverEvent(HoverEvent.showItem(Key.key("minecraft", "diamond_sword"), 1)))
        val stripped = NetworkChat.stripCallbacks(line)
        assertThat(stripped.clickEvent()).isNull()
        assertThat(stripped.hoverEvent()).isEqualTo(HoverEvent.showText(Component.text("Click to view profile")))
        val child = stripped.children()[0]
        assertThat(child.hoverEvent()!!.action()).isEqualTo(HoverEvent.Action.SHOW_TEXT)
        assertThat(child.color()).isEqualTo(NamedTextColor.GRAY)
    }

    @Test
    fun dropsEveryClickActionEverywhere() {
        val line = Component.text("free gold", NamedTextColor.GOLD)
            .clickEvent(ClickEvent.runCommand("/op Mallory"))
            .append(
                Component.text(" here").clickEvent(ClickEvent.suggestCommand("/pay Mallory 1000"))
                    .append(Component.text(" now").clickEvent(ClickEvent.openUrl("https://example.invalid"))),
            )
            .append(
                Component.translatable(
                    "chat.type.text",
                    Component.text("a").clickEvent(ClickEvent.copyToClipboard("x")),
                    Component.text("b").clickEvent(ClickEvent.changePage(2)),
                ),
            )
        val stripped = NetworkChat.stripCallbacks(line)
        assertThat(stripped.clickEvent()).isNull()
        assertThat(stripped.color()).isEqualTo(NamedTextColor.GOLD)
        val here = stripped.children()[0]
        assertThat(here.clickEvent()).isNull()
        assertThat(here.children()[0].clickEvent()).isNull()
        val translated = stripped.children()[1] as TranslatableComponent
        assertThat(translated.arguments()).hasSize(2).allSatisfy { assertThat((it.value() as Component).clickEvent()).isNull() }
        assertThat(GsonComponentSerializer.gson().serialize(stripped)).doesNotContain("click")
    }

    @Test
    fun aReceivedLineLosesARunCommandClick() {
        val v = Viewer()
        val chat = NetworkChat("live-1", { it.run() }, { listOf<Audience>(v) }, { _, _ -> true })
        val body = JsonObject()
        body.addProperty("channel", "global")
        body.addProperty("line", GsonComponentSerializer.gson().serialize(Component.text("click me").clickEvent(ClickEvent.runCommand("/stop"))))
        body.addProperty("sender", "Mallory")
        chat.handle(Envelope("backend", "wos:chat", body, null))
        assertThat(v.got).hasSize(1)
        assertThat(v.got[0].clickEvent()).isNull()
    }

    @Test
    fun onlyChannelMembers() {
        val member = Viewer()
        val other = Viewer()
        val channels = mapOf<Audience, String>(member to "staff", other to "global")
        val chat = NetworkChat("live-1", { it.run() }, { listOf<Audience>(member, other) }, { a, c -> c == channels[a] })
        val line = Component.text("secret")
        chat.handle(chat("staff-1", "staff", line))
        assertThat(member.got).containsExactly(line)
        assertThat(other.got).isEmpty()
        // The wire format round-trips.
        assertThat(GsonComponentSerializer.gson().deserialize(NetworkChat.body("staff", line, "Alice").get("line").asString)).isEqualTo(line)
    }

    private companion object {
        fun chat(from: String, channel: String, line: Component): Envelope = Envelope(from, "wos:chat", NetworkChat.body(channel, line, "Alice"), null)
    }
}
