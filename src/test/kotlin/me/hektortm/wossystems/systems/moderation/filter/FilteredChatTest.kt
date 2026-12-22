package me.hektortm.wossystems.systems.moderation.filter

import com.google.gson.JsonObject
import io.papermc.paper.event.player.AsyncChatEvent
import me.hektortm.wosCore.LangManager
import me.hektortm.wosCore.Utils
import me.hektortm.wosCore.api.ApiException
import me.hektortm.wosCore.net.Envelope
import me.hektortm.wosCore.net.NetworkBus
import me.hektortm.wossystems.permission.Permissions
import me.hektortm.wossystems.systems.chat.ChatListener
import me.hektortm.wossystems.systems.chat.ChatManager
import me.hektortm.wossystems.systems.chat.MsgService
import me.hektortm.wossystems.systems.chat.NetworkChat
import me.hektortm.wossystems.systems.moderation.ModerationFixtures
import me.hektortm.wossystems.systems.moderation.ModerationFixtures.MOD
import me.hektortm.wossystems.systems.moderation.ModerationFixtures.NOW
import me.hektortm.wossystems.systems.moderation.ModerationFixtures.STEVE
import me.hektortm.wossystems.systems.moderation.ModerationTexts
import me.hektortm.wossystems.systems.unlockables.UnlockableManager
import net.kyori.adventure.audience.Audience
import net.kyori.adventure.text.Component
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.bukkit.Bukkit
import org.bukkit.entity.Player
import org.bukkit.event.player.PlayerCommandPreprocessEvent
import org.bukkit.plugin.Plugin
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.mockito.ArgumentCaptor
import org.mockito.ArgumentMatchers.any
import org.mockito.ArgumentMatchers.anyBoolean
import org.mockito.ArgumentMatchers.anyString
import org.mockito.ArgumentMatchers.eq
import org.mockito.Mockito.mock
import org.mockito.Mockito.mockStatic
import org.mockito.Mockito.never
import org.mockito.Mockito.times
import org.mockito.Mockito.verify
import org.mockito.Mockito.verifyNoInteractions
import org.mockito.Mockito.`when`
import java.util.UUID
import java.util.concurrent.CompletableFuture
import java.util.logging.Logger

/** What happens to a filtered word on each way to talk. */
class FilteredChatTest {
    private val client = mock(FilterClient::class.java)
    private val bus = mock(NetworkBus::class.java)
    private val sent = ArrayList<ChatCase>()
    private val lines = ChatLines({ NOW }, sent::add)
    private val steve = player(STEVE, "Steve")
    private val staff = player(MOD, "Mod").also { `when`(it.hasPermission(Permissions.MODERATION_NOTIFY.permission)).thenReturn(true) }
    private val alerts = FilterAlerts("hub", bus, { it.run() }, { listOf(steve, staff) }, ModerationTexts(ModerationFixtures.lang()))
    private val filter = ChatFilter(client, lines, alerts, sent::add, { NOW }, Logger.getLogger("test"))
    private val viewer = mock(Audience::class.java)

    private fun player(id: UUID, name: String): Player = mock(Player::class.java).also {
        `when`(it.uniqueId).thenReturn(id)
        `when`(it.name).thenReturn(name)
    }

    private fun word(word: String, censor: Boolean = true) = FilterWord(word, anywhere = false, censor = censor, phrases = listOf())

    @BeforeEach
    fun words() {
        `when`(bus.isEnabled).thenReturn(true)
        `when`(client.words()).thenReturn(CompletableFuture.completedFuture(listOf(word("shit"), word("dick", censor = false))))
        filter.reload()
    }

    private fun plain(c: Component) = PlainTextComponentSerializer.plainText().serialize(c)

    private fun chatEvent(text: String): AsyncChatEvent {
        val event = mock(AsyncChatEvent::class.java)
        `when`(event.player).thenReturn(steve)
        `when`(event.message()).thenReturn(Component.text(text))
        `when`(event.viewers()).thenReturn(mutableSetOf(viewer))
        return event
    }

    private fun chat(text: String): AsyncChatEvent {
        val event = chatEvent(text)
        val chat = mock(ChatManager::class.java) { call -> if (call.method.name == "render") Component.text("Steve: ").append(call.getArgument<Component>(1)) else null }
        ChatListener(chat, mock(UnlockableManager::class.java), bus, { null }, filter).onPlayerChat(event)
        return event
    }

    private fun published(channel: String): JsonObject {
        val body = ArgumentCaptor.forClass(JsonObject::class.java)
        verify(bus).publish(eq(channel), body.capture())
        return body.value
    }

    private fun Player.read(): String {
        val got = ArgumentCaptor.forClass(Component::class.java)
        verify(this).sendMessage(got.capture())
        return plain(got.value)
    }

    /** Clients get the signed original with a changed chat message, so this one must not be a chat message any more. */
    @Test
    fun aCensoredMessageIsCancelledAndResentWithoutTheOriginal() {
        val event = chat("oh sh1t [item]")
        verify(event).isCancelled = true
        verify(event, never()).renderer(any())
        verify(viewer).sendMessage(Component.text("Steve: ").append(Component.text("oh ***** [item]")))
        val body = published(NetworkChat.CHANNEL)
        assertThat(body["text"].asString).isEqualTo("oh sh1t [item]")
        body.remove("text")
        assertThat(body.toString()).doesNotContain("sh1t").contains("*****")
        assertThat(sent.single()).matches { it.kind == CaseKind.FLAG && it.player == STEVE && it.words == setOf("shit") && it.lines.single().text == "oh sh1t [item]" }
    }

    /** Whatever goes wrong afterwards: the server must not send the original on. */
    @Test
    fun aCensoredMessageStaysHiddenWhenItsLineFails() {
        val event = chatEvent("shit")
        val broken = mock(ChatManager::class.java) { throw NoClassDefFoundError("x") }
        assertThatThrownBy { ChatListener(broken, mock(UnlockableManager::class.java), bus, { null }, filter).onPlayerChat(event) }.isInstanceOf(NoClassDefFoundError::class.java)
        verify(event).isCancelled = true
    }

    @Test
    fun aCleanMessageIsUntouched() {
        val event = chat("hello")
        verify(event, never()).isCancelled = anyBoolean()
        verify(event).renderer(any())
        verifyNoInteractions(viewer)
        assertThat(sent).isEmpty()
        chat("shit")
        assertThat(sent.single().lines.map { it.text }).containsExactly("hello", "shit")
    }

    @Test
    fun aFlagOnlyWordStaysVisibleAndIsFlagged() {
        val event = chat("der ist dick")
        verify(event, never()).isCancelled = anyBoolean()
        assertThat(published(NetworkChat.CHANNEL)["line"].asString).contains("der ist dick")
        assertThat(sent.single().words).containsExactly("dick")
    }

    @Test
    fun alertsReachOnlyStaffWithNotify() {
        filter.check(steve, "shit")
        assertThat(staff.read()).contains("Steve", "shit")
        verify(steve, never()).sendMessage(any(Component::class.java))
        val body = published(FilterAlerts.CHANNEL)
        alerts.handle(Envelope("hub", "test", body, null)) // its own
        verify(staff, times(1)).sendMessage(any(Component::class.java))
        alerts.handle(Envelope("live-1", "test", body, null))
        verify(staff, times(2)).sendMessage(any(Component::class.java))
    }

    @Test
    fun aJoinedFlagAlertsNobodyAgain() {
        filter.check(steve, "shit")
        filter.check(steve, "shit again")
        verify(staff, times(1)).sendMessage(any(Component::class.java))
        assertThat(sent.map { it.key }.distinct()).hasSize(1)
    }

    /** Staff may be reported too; they don't get to read it. */
    @Test
    fun nobodyIsToldAboutThemselves() {
        alerts.tell(CaseKind.REPORT, MOD, "Mod", listOf(), "Steve")
        verify(staff, never()).sendMessage(any(Component::class.java))
    }

    /** An IP is personal: the usual staff line is not enough for it. */
    @Test
    fun aSharedIpIsOnlyToldWithItsOwnNode() {
        alerts.tellSharedIp(STEVE, "Steve", listOf("Alex", "Carl"))
        verify(staff, never()).sendMessage(any(Component::class.java))
        `when`(staff.hasPermission(Permissions.MODERATION_IP.permission)).thenReturn(true)
        val body = published(FilterAlerts.CHANNEL)
        alerts.handle(Envelope("live-1", "test", body, null))
        assertThat(staff.read()).contains("Steve", "Alex, Carl")
        verify(steve, never()).sendMessage(any(Component::class.java))
    }

    @Test
    fun aWordOrNameInAnAlertIsShownAsItIs() {
        alerts.tell(CaseKind.FLAG, STEVE, "Steve", listOf("%player% §cx"))
        assertThat(staff.read()).contains("%player% &cx")
    }

    @Test
    fun aFailedReloadKeepsTheList() {
        `when`(client.words()).thenReturn(CompletableFuture.failedFuture(ApiException(503, "x", "x")))
        filter.reload()
        assertThat(filter.check(steve, "shit").shown).isEqualTo("*****")
    }

    @Test
    fun aFilteredNicknameIsRefused() {
        assertThat(filter.refuses(steve, "&cs_h_i_t")).isTrue()
        assertThat(sent.single()).matches { it.kind == CaseKind.NICKNAME && it.lines.single().text == "s_h_i_t" && it.words == setOf("shit") }
        assertThat(staff.read()).contains("Steve", "nickname")
        assertThat(filter.refuses(steve, "#ff0000Dick")).isTrue()
        assertThat(filter.refuses(steve, "#ff0000Merlin")).isFalse()
        assertThat(sent).hasSize(2)
        assertThat(filter.refuses(steve, "&shit")).isTrue() // &s is no colour
    }

    private fun command(line: String): PlayerCommandPreprocessEvent {
        val event = mock(PlayerCommandPreprocessEvent::class.java)
        `when`(event.player).thenReturn(steve)
        `when`(event.message).thenReturn(line)
        mockStatic(Utils::class.java).use { TalkCommandFilter(filter).onCommand(event) }
        return event
    }

    @Test
    fun meWithAFilteredWordIsRefused() {
        for (line in listOf("/me is shit", "/minecraft:me is shit", "/ME is shit", "/say shit")) verify(command(line)).isCancelled = true
        assertThat(sent.first().lines.first().text).isEqualTo("is shit")
        for (line in listOf("/me waves", "/msg Alex shit", "/warp shit", "/me")) verify(command(line), never()).isCancelled = anyBoolean()
    }

    /** Vanilla's own whisper commands would go around what a report can show. */
    @Test
    fun vanillaWhispersBecomeThePluginsMsg() {
        verify(command("/minecraft:tell Alex you there")).message = "/msg Alex you there"
        verify(command("/MINECRAFT:w Alex x")).message = "/msg Alex x"
        verify(command("/msg Alex x"), never()).message = anyString()
        assertThat(sent).isEmpty()
    }

    @Test
    fun aDmIsStoredAndNeverChecked() {
        val stored = ArrayList<PrivateMessage>()
        val lang = mock(LangManager::class.java)
        `when`(lang.getMessage(anyString(), anyString())).thenReturn("%player%: %message%")
        val dms = MsgService(mock(Plugin::class.java), bus, null, "hub", lang, { null }, stored::add)
        mockStatic(Bukkit::class.java).use { b ->
            b.`when`<Player> { Bukkit.getPlayerExact("Mod") }.thenReturn(staff)
            dms.send(steve, "Mod", "you shit")
            assertThat(staff.read()).isEqualTo("Steve: you shit")
            dms.sendFromServer(steve, "Mod", "from the server")
        }
        val m = stored.single()
        assertThat(listOf(m.from, m.fromName, m.to, m.toName, m.text)).containsExactly(STEVE, "Steve", MOD, "Mod", "you shit")
        assertThat(sent).isEmpty()
    }

    @Test
    fun linesOfOtherServersAreRemembered() {
        val said = ChatLine(UUID.randomUUID(), NOW, MOD, "Mod", "from live")
        val other = NetworkChat("hub", { it.run() }, { listOf(viewer) }, { _, _ -> true }, heard = lines::add)
        other.handle(Envelope("live-1", "test", NetworkChat.body("global", Component.text("Mod: from live"), "Mod", said), null))
        // An older server sends no more than the line: it is shown all the same.
        other.handle(Envelope("live-2", "test", NetworkChat.body("global", Component.text("old"), "Mod"), null))
        verify(viewer, times(2)).sendMessage(any(Component::class.java))
        filter.check(steve, "shit")
        assertThat(sent.single().lines.first()).isEqualTo(said)
        assertThat(sent.single().lines).hasSize(2)
    }
}
