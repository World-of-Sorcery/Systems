package me.hektortm.wossystems.systems.moderation.cmd

import me.hektortm.wosCore.Utils
import me.hektortm.wosCore.api.ApiException
import me.hektortm.wossystems.permission.Permissions
import me.hektortm.wossystems.systems.moderation.EntryKind
import me.hektortm.wossystems.systems.moderation.ModerationClient
import me.hektortm.wossystems.systems.moderation.ModerationEntry
import me.hektortm.wossystems.systems.moderation.ModerationFixtures.MOD
import me.hektortm.wossystems.systems.moderation.ModerationFixtures.STEVE
import me.hektortm.wossystems.systems.moderation.ModerationFixtures.entry
import me.hektortm.wossystems.systems.moderation.PunishTime
import org.assertj.core.api.Assertions.assertThat
import org.bukkit.command.BlockCommandSender
import org.bukkit.command.Command
import org.bukkit.command.CommandSender
import org.bukkit.command.ConsoleCommandSender
import org.bukkit.entity.Player
import org.junit.jupiter.api.Test
import org.mockito.MockedStatic
import org.mockito.Mockito.mock
import org.mockito.Mockito.mockStatic
import org.mockito.Mockito.verify
import org.mockito.Mockito.verifyNoInteractions
import org.mockito.Mockito.`when`
import java.time.Duration
import java.util.concurrent.CompletableFuture
import java.util.logging.Logger

class PunishCommandTest {
    private val client = mock(ModerationClient::class.java)
    private val applied = ArrayList<ModerationEntry>()
    private val calls = ModerationCalls(client, applied::add, { name ->
        if (name == "steve") CompletableFuture.completedFuture(STEVE)
        else CompletableFuture.failedFuture(ApiException(404, "player_not_found", "no"))
    }, { it.run() }, Logger.getLogger("test"))
    private val week = PunishTime.For(Duration.ofDays(7))

    private fun staff(vararg nodes: Permissions): Player = mock(Player::class.java).also { p ->
        `when`(p.uniqueId).thenReturn(MOD)
        `when`(p.isOnline).thenReturn(true)
        for (n in nodes) `when`(p.hasPermission(n.permission)).thenReturn(true)
    }

    private fun run(sender: CommandSender, kind: EntryKind, line: String, check: (MockedStatic<Utils>) -> Unit = {}) {
        mockStatic(Utils::class.java).use { utils ->
            PunishCommand(kind, calls) { listOf() }.onCommand(sender, mock(Command::class.java), kind.id, line.split(" ").toTypedArray())
            check(utils)
        }
    }

    @Test
    fun bansUnderTheStaffMembersName() {
        val ban = entry(EntryKind.BAN)
        `when`(client.create(STEVE, EntryKind.BAN, "griefing the hub", week, MOD)).thenReturn(CompletableFuture.completedFuture(ban))
        val sender = staff(Permissions.MODERATION_BAN)
        run(sender, EntryKind.BAN, "steve 7d griefing the hub") { utils ->
            utils.verify { Utils.success(sender, "moderation", "done.ban", "%player%", "Steve", "%id%", "128") }
        }
        assertThat(applied).containsExactly(ban)
    }

    @Test
    fun theConsoleHasNoActor() {
        val ban = entry(EntryKind.BAN, actor = null)
        `when`(client.create(STEVE, EntryKind.BAN, "x", PunishTime.Permanent, null)).thenReturn(CompletableFuture.completedFuture(ban))
        run(mock(ConsoleCommandSender::class.java), EntryKind.BAN, "steve perm x")
        assertThat(applied).containsExactly(ban)
    }

    /** The console may punish protected staff: nothing else may pass as it. */
    @Test
    fun aCommandBlockIsNotTheConsole() {
        val block = mock(BlockCommandSender::class.java)
        `when`(block.hasPermission(Permissions.MODERATION_BAN.permission)).thenReturn(true)
        run(block, EntryKind.BAN, "steve 7d x")
        verifyNoInteractions(client)
    }

    @Test
    fun nodesAreChecked() {
        run(staff(Permissions.MODERATION_MUTE), EntryKind.BAN, "steve 7d x")
        val sender = staff(Permissions.MODERATION_BAN)
        run(sender, EntryKind.BAN, "steve perm x") { utils -> utils.verify { Utils.error(sender, "moderation", "error.permanent") } }
        verifyNoInteractions(client)
    }

    @Test
    fun saysWhatIsWrong() {
        val sender = staff(Permissions.MODERATION_BAN)
        run(sender, EntryKind.BAN, "steve griefing") { it.verify { Utils.error(sender, "moderation", "error.time", "%given%", "griefing") } }
        run(sender, EntryKind.BAN, "steve") { it.verify { Utils.info(sender, "moderation", "usage.ban") } }
        run(sender, EntryKind.BAN, "nobody 7d x") { it.verify { Utils.error(sender, "moderation", "error.player_not_found", "%player%", "nobody") } }
        for ((code, key) in mapOf("player_exempt" to "player_exempt", "self_punish" to "self_punish", "would_shorten" to "would_shorten", "internal" to "failed")) {
            `when`(client.create(STEVE, EntryKind.BAN, "x", week, MOD)).thenReturn(CompletableFuture.failedFuture(ApiException(403, code, "no")))
            run(sender, EntryKind.BAN, "steve 7d x") { it.verify { Utils.error(sender, "moderation", "error.$key", "%player%", "steve") } }
        }
        assertThat(applied).isEmpty()
    }

    /** Without an answer the entry may be saved all the same: a second try would punish twice. */
    @Test
    fun aMissingAnswerIsNotCalledAFailure() {
        val sender = staff(Permissions.MODERATION_BAN)
        for (err in listOf(ApiException("unreachable", java.io.IOException("timeout")), ApiException(500, "internal", "no"))) {
            `when`(client.create(STEVE, EntryKind.BAN, "x", week, MOD)).thenReturn(CompletableFuture.failedFuture(err))
            run(sender, EntryKind.BAN, "steve 7d x") { it.verify { Utils.error(sender, "moderation", "error.unsure", "%player%", "steve") } }
        }
    }

    @Test
    fun aHistoryThatCannotBeReadSaysSo() {
        val sender = staff(Permissions.MODERATION_HISTORY)
        `when`(client.history(STEVE)).thenReturn(CompletableFuture.failedFuture(ApiException(500, "internal", "no")))
        mockStatic(Utils::class.java).use { utils ->
            HistoryCommand(calls, mock(me.hektortm.wossystems.systems.moderation.ModerationTexts::class.java)) { listOf() }
                .onCommand(sender, mock(Command::class.java), "history", arrayOf("steve"))
            utils.verify { Utils.error(sender, "moderation", "error.unread", "%player%", "steve") }
        }
    }

    @Test
    fun tellsTheApiWhoMayShorten() {
        val ban = entry(EntryKind.BAN)
        `when`(client.create(STEVE, EntryKind.BAN, "x", week, MOD, true)).thenReturn(CompletableFuture.completedFuture(ban))
        run(staff(Permissions.MODERATION_BAN, Permissions.MODERATION_REVOKE), EntryKind.BAN, "steve 7d x")
        assertThat(applied).containsExactly(ban)
    }

    @Test
    fun lifts() {
        val lifted = entry(EntryKind.BAN, revokedBy = MOD)
        `when`(client.revokeActive(STEVE, EntryKind.BAN, "said sorry", MOD)).thenReturn(CompletableFuture.completedFuture(lifted))
        val sender = staff(Permissions.MODERATION_REVOKE)
        mockStatic(Utils::class.java).use { utils ->
            val unban = LiftCommand(EntryKind.BAN, calls) { listOf() }
            unban.onCommand(sender, mock(Command::class.java), "unban", arrayOf("steve", "said", "sorry"))
            utils.verify { Utils.success(sender, "moderation", "done.unban", "%player%", "Steve", "%id%", "128") }
            unban.onCommand(sender, mock(Command::class.java), "unban", arrayOf("steve"))
            utils.verify { Utils.info(sender, "moderation", "usage.unban") }
        }
        assertThat(applied).containsExactly(lifted)
        verify(client).revokeActive(STEVE, EntryKind.BAN, "said sorry", MOD)
    }

    /** Every text a command can ask for is in the language file. */
    @Test
    fun everyTextExists() {
        val lang = me.hektortm.wossystems.systems.moderation.ModerationFixtures.lang()
        val keys = EntryKind.entries.flatMap { listOf("done.${it.id}", "usage.${it.id}") } +
            listOf("done.unmute", "done.unban", "usage.unmute", "usage.unban", "usage.history", "history.empty", "history.header",
                "error.time", "error.permanent", "error.sender") +
            ModerationCalls.KNOWN_ERRORS.map { "error.$it" } + listOf("error.failed", "error.unsure", "error.unread")
        for (key in keys) assertThat(lang.getMessage("moderation", key)).`as`(key).isNotBlank()
    }
}
