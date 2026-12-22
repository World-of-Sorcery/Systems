package me.hektortm.wossystems.action

import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test

/** Which commands content may run as the player (sudo) and as the console. */
class CommandGuardTest {

    @Test
    fun sudoBlocksACommandByItsNameOnly() {
        assertThat(CommandGuard.isBlockedCommand("op Xyz")).isTrue()
        assertThat(CommandGuard.isBlockedCommand("/OP Xyz")).isTrue()
        assertThat(CommandGuard.isBlockedCommand("minecraft:gamemode creative")).isTrue()
        // The old check looked for "op" anywhere, which stopped all of these.
        assertThat(CommandGuard.isBlockedCommand("shop")).isFalse()
        assertThat(CommandGuard.isBlockedCommand("gui open Xyz bank")).isFalse()
        assertThat(CommandGuard.isBlockedCommand("warp top")).isFalse()
    }


    @Test
    fun sudoBlocksRightsServerAndBanCommands() {
        for (command in listOf(
            "deop Xyz", "lp user Xyz permission set *", "luckperms:lp user Xyz parent add admin",
            "stop", "reload confirm", "whitelist off", "ban Xyz", "kick Xyz", "gmsp", "function evil:run",
        )) {
            assertThat(CommandGuard.isBlockedCommand(command)).`as`(command).isTrue()
        }
    }


    @Test
    fun sudoLooksBehindExecuteRun() {
        assertThat(CommandGuard.isBlockedCommand("execute as @a run op Xyz")).isTrue()
        assertThat(CommandGuard.isBlockedCommand("execute at @s run execute as @a run minecraft:op Xyz")).isTrue()
        assertThat(CommandGuard.isBlockedCommand("execute in minecraft:the_nether run tp Xyz 0 64 0")).isFalse()
        assertThat(CommandGuard.isBlockedCommand("execute if entity @s")).isFalse()
    }


    @Test
    fun theConsoleRefusesOperatorAndServerCommandsOnly() {
        for (command in listOf("op Xyz", "minecraft:deop Xyz", "stop", "restart", "reload", "rl", "whitelist off", "execute as Xyz run op Xyz")) {
            assertThat(CommandGuard.isBlockedConsoleCommand(command)).`as`(command).isTrue()
        }
        // What content needs the console for stays allowed.
        for (command in listOf(
            "lp user Xyz permission set shop.vip", "eco give Xyz gold 5", "gamemode creative Xyz",
            "gui open Xyz shop", "execute in minecraft:the_nether run tp Xyz 0 64 0", "history Xyz",
        )) {
            assertThat(CommandGuard.isBlockedConsoleCommand(command)).`as`(command).isFalse()
        }
    }


    // The same list as the API's TestConsoleBlocksPunishments (api/internal/servers/blacklist_test.go).
    @Test
    fun contentCannotPunish() {
        for (command in listOf(
            "ban Steve", "/minecraft:ban Steve", "ban-ip 1.2.3.4", "pardon Steve", "pardon-ip 1.2.3.4", "unban Steve x",
            "kick Steve", "mute Steve 1d x", "unmute Steve x", "warn Steve x", "note Steve x", "execute as @a run kick Steve",
        )) {
            assertThat(CommandGuard.isBlockedConsoleCommand(command)).`as`("console: $command").isTrue()
            assertThat(CommandGuard.isBlockedCommand(command)).`as`("sudo: $command").isTrue()
        }
        // A report comes from the player, not from a button they clicked.
        assertThat(CommandGuard.isBlockedCommand("report Steve x")).isTrue()
        for (command in listOf("history Steve", "say banner", "banner")) {
            assertThat(CommandGuard.isBlockedConsoleCommand(command)).`as`(command).isFalse()
        }
    }


    @Test
    fun contentCannotSendEveryoneAway() {
        for (command in listOf("wos sendall hub", "systems:wos sendall live", "/wos sendall staging", "execute as Xyz run wos sendall hub")) {
            assertThat(CommandGuard.isBlockedConsoleCommand(command)).`as`(command).isTrue()
        }
        assertThat(CommandGuard.isBlockedConsoleCommand("woshelp")).isFalse()
    }


    // The same forms as the API's TestConsoleBlacklist (api/internal/servers/blacklist_test.go).
    @Test
    fun theConsoleLooksBehindEveryRun() {
        for (command in listOf(
            "execute unless entity @e[name=\" run \"] run op Steve",
            "execute if entity @e[tag=\" run say \"] run minecraft:op Steve",
            "execute as @a RUN OP x",
            "execute as @a at @s run execute as @p run stop",
            "EXECUTE as @a run WOS sendall hub",
            "op\tSteve", "execute\tas @a\trun\top x", "\u0001op x", "op\u00A0x", "execute as @a run\u2003op x",
            "op\u0085x",
            "say run op",
            // a slash, then a separator (round 2)
            "/ op x", "/\top x", "/\u00A0op x", "/ /op x", "/op x", "execute as @a run / op x",
            // saving (P7-5)
            "save-off", "/save-off", "minecraft:save-off", "SAVE-ON", "save-on", "execute as @a run save-off",
        )) {
            assertThat(CommandGuard.isBlockedConsoleCommand(command)).`as`(command).isTrue()
        }
        for (command in listOf(
            "say op", "opx", "tell op hi", "say running op", "execute as @a run say op",
            "execute as @a run say hi", "woshelp", "stopwatch", "", "   ", "/list", "/ list",
            "save-all", "save-all flush", "say save-off",
        )) {
            assertThat(CommandGuard.isBlockedConsoleCommand(command)).`as`(command).isFalse()
        }
    }


    @Test
    fun sudoLooksBehindAQuotedRun() {
        assertThat(CommandGuard.isBlockedCommand("execute unless entity @e[name=\" run \"] run op Xyz")).isTrue()
        assertThat(CommandGuard.isPermissionCommand("execute unless entity @e[name=\" run \"] run lp user Xyz parent add admin")).isTrue()
        assertThat(CommandGuard.isPermissionCommand("lp\tuser Xyz parent add admin")).isTrue()
    }


    @Test
    fun aPermissionCommandIsRecognised() {
        assertThat(CommandGuard.isPermissionCommand("lp user Xyz permission set shop.vip")).isTrue()
        assertThat(CommandGuard.isPermissionCommand("execute as Xyz run luckperms:lp user Xyz parent add vip")).isTrue()
        assertThat(CommandGuard.isPermissionCommand("eco give Xyz gold 5")).isFalse()
    }

}
