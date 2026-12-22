package me.hektortm.wossystems.systems.moderation.cmd

import me.hektortm.wosCore.Utils
import me.hektortm.wosCore.api.ApiException
import me.hektortm.wossystems.permission.Permissions
import me.hektortm.wossystems.systems.moderation.ModerationClient
import me.hektortm.wossystems.systems.moderation.ModerationFixtures.MOD
import me.hektortm.wossystems.systems.moderation.ModerationFixtures.NOW
import me.hektortm.wossystems.systems.moderation.ModerationFixtures.STEVE
import me.hektortm.wossystems.systems.moderation.filter.CaseKind
import me.hektortm.wossystems.systems.moderation.filter.ChatCase
import me.hektortm.wossystems.systems.moderation.filter.ChatLines
import me.hektortm.wossystems.systems.moderation.filter.FilterAlerts
import me.hektortm.wossystems.systems.moderation.filter.Reporter
import org.assertj.core.api.Assertions.assertThat
import org.bukkit.command.Command
import org.bukkit.command.CommandSender
import org.bukkit.command.ConsoleCommandSender
import org.bukkit.entity.Player
import org.junit.jupiter.api.Test
import org.mockito.Mockito.mock
import org.mockito.Mockito.mockStatic
import org.mockito.Mockito.verify
import org.mockito.Mockito.verifyNoInteractions
import org.mockito.Mockito.`when`
import java.time.Instant
import java.util.concurrent.CompletableFuture
import java.util.logging.Logger

class ReportCommandTest {
    private var now: Instant = NOW
    private val sent = ArrayList<ChatCase>()
    private val alerts = mock(FilterAlerts::class.java)
    private val calls = ModerationCalls(mock(ModerationClient::class.java), {}, { name ->
        when (name) {
            "steve" -> CompletableFuture.completedFuture(STEVE)
            "mod" -> CompletableFuture.completedFuture(MOD)
            else -> CompletableFuture.failedFuture(ApiException(404, "player_not_found", "no"))
        }
    }, { it.run() }, Logger.getLogger("test"))
    private val command = ReportCommand(calls, ChatLines({ now }, sent::add), alerts, { listOf() }) { now }
    private val player = mock(Player::class.java).also {
        `when`(it.uniqueId).thenReturn(MOD)
        `when`(it.name).thenReturn("Mod")
        `when`(it.hasPermission(Permissions.REPORT_USE.permission)).thenReturn(true)
    }

    /** The one text the sender got: its kind and key. */
    private fun run(line: String, sender: CommandSender = player): String {
        mockStatic(Utils::class.java).use { utils ->
            command.onCommand(sender, mock(Command::class.java), "report", line.split(" ").filter { it.isNotEmpty() }.toTypedArray())
            val calls = org.mockito.Mockito.mockingDetails(Utils::class.java).invocations
            return calls.single().let { it.method.name + " " + it.arguments[2] }
        }
    }

    @Test
    fun aReportIsSavedAndThanked() {
        assertThat(run("steve insults me all day")).isEqualTo("success report.done")
        assertThat(sent.single()).matches { it.kind == CaseKind.REPORT && it.player == STEVE && it.reporter == Reporter(MOD, "Mod", "insults me all day") }
        verify(alerts).tell(CaseKind.REPORT, STEVE, "steve", listOf(), "Mod")
    }

    @Test
    fun aReasonIsNeeded() {
        assertThat(run("steve")).isEqualTo("info usage.report")
        assertThat(run("")).isEqualTo("info usage.report")
        assertThat(sent).isEmpty()
    }

    @Test
    fun notAboutOneself() {
        assertThat(run("mod is great")).isEqualTo("error error.self_report")
        assertThat(sent).isEmpty()
        verifyNoInteractions(alerts)
    }

    @Test
    fun onceAMinute() {
        run("nobody x") // a try that failed doesn't count
        assertThat(run("steve x")).isEqualTo("success report.done")
        now = NOW.plusSeconds(59)
        assertThat(run("steve x")).isEqualTo("error error.report_wait")
        now = NOW.plusSeconds(60)
        assertThat(run("steve x")).isEqualTo("success report.done")
        assertThat(sent.map { it.key }.distinct()).hasSize(2)
    }

    @Test
    fun anUnknownPlayer() {
        assertThat(run("nobody x")).isEqualTo("error error.player_not_found")
    }

    @Test
    fun onlyPlayersWithTheNodeCanReport() {
        assertThat(run("steve x", mock(ConsoleCommandSender::class.java))).startsWith("error")
        assertThat(run("steve x", mock(Player::class.java))).isEqualTo("error error.perms")
        assertThat(sent).isEmpty()
    }
}
