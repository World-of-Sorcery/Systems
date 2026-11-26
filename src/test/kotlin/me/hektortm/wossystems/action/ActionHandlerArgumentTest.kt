package me.hektortm.wossystems.action

import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test

class ActionHandlerArgumentTest {

    @Test
    fun takesWhatFollowsTheKeyword() {
        assertThat(ActionHandler.argument("send_message &aHi", "send_message")).isEqualTo("&aHi")
        assertThat(ActionHandler.argument("send_title &6Hi -s &7there", "send_title")).isEqualTo("&6Hi -s &7there")
    }

    @Test
    fun keepsTheKeywordWhenItAppearsInTheText() {
        // The old replace("send_message ", "") also cut it out of the message itself.
        assertThat(ActionHandler.argument("send_message type send_message to test", "send_message"))
            .isEqualTo("type send_message to test")
    }

    @Test
    fun aWaitIsReadInTicks() {
        assertThat(ActionHandler.waitTicks("wait 3000")).isEqualTo(60) // a bare number is milliseconds
        assertThat(ActionHandler.waitTicks("wait 500ms")).isEqualTo(10)
        assertThat(ActionHandler.waitTicks("wait 2s")).isEqualTo(40)
        assertThat(ActionHandler.waitTicks("wait 1.5s")).isEqualTo(30)
        assertThat(ActionHandler.waitTicks("wait 5t")).isEqualTo(5)
        assertThat(ActionHandler.waitTicks("wait 10")).isEqualTo(1) // shorter than a tick: one tick
    }

    @Test
    fun aWaitWithoutAReadableTimeWaitsNothing() {
        assertThat(ActionHandler.waitTicks("wait")).isZero()
        assertThat(ActionHandler.waitTicks("wait soon")).isZero()
        assertThat(ActionHandler.waitTicks("wait -5s")).isZero()
    }

    @Test
    fun otherActionsAreNotAWait() {
        assertThat(ActionHandler.waitTicks("waitlist add @p")).isEqualTo(-1)
        assertThat(ActionHandler.waitTicks("send_message wait 5")).isEqualTo(-1)
    }

    @Test
    fun sudoBlocksACommandByItsNameOnly() {
        assertThat(ActionHandler.isBlockedCommand("op Xyz")).isTrue()
        assertThat(ActionHandler.isBlockedCommand("/OP Xyz")).isTrue()
        assertThat(ActionHandler.isBlockedCommand("minecraft:gamemode creative")).isTrue()
        // The old check looked for "op" anywhere, which stopped all of these.
        assertThat(ActionHandler.isBlockedCommand("shop")).isFalse()
        assertThat(ActionHandler.isBlockedCommand("gui open Xyz bank")).isFalse()
        assertThat(ActionHandler.isBlockedCommand("warp top")).isFalse()
    }

    @Test
    fun sudoBlocksRightsServerAndBanCommands() {
        for (command in listOf(
            "deop Xyz", "lp user Xyz permission set *", "luckperms:lp user Xyz parent add admin",
            "stop", "reload confirm", "whitelist off", "ban Xyz", "kick Xyz", "gmsp", "function evil:run",
        )) {
            assertThat(ActionHandler.isBlockedCommand(command)).`as`(command).isTrue()
        }
    }

    @Test
    fun sudoLooksBehindExecuteRun() {
        assertThat(ActionHandler.isBlockedCommand("execute as @a run op Xyz")).isTrue()
        assertThat(ActionHandler.isBlockedCommand("execute at @s run execute as @a run minecraft:op Xyz")).isTrue()
        assertThat(ActionHandler.isBlockedCommand("execute in minecraft:the_nether run tp Xyz 0 64 0")).isFalse()
        assertThat(ActionHandler.isBlockedCommand("execute if entity @s")).isFalse()
    }

    @Test
    fun theConsoleRefusesOperatorAndServerCommandsOnly() {
        for (command in listOf("op Xyz", "minecraft:deop Xyz", "stop", "restart", "reload", "rl", "whitelist off", "execute as Xyz run op Xyz")) {
            assertThat(ActionHandler.isBlockedConsoleCommand(command)).`as`(command).isTrue()
        }
        // What content needs the console for stays allowed.
        for (command in listOf(
            "lp user Xyz permission set shop.vip", "eco give Xyz gold 5", "gamemode creative Xyz",
            "gui open Xyz shop", "execute in minecraft:the_nether run tp Xyz 0 64 0", "kick Xyz",
        )) {
            assertThat(ActionHandler.isBlockedConsoleCommand(command)).`as`(command).isFalse()
        }
    }

    @Test
    fun contentCannotSendEveryoneAway() {
        for (command in listOf("wos sendall hub", "systems:wos sendall live", "/wos sendall staging", "execute as Xyz run wos sendall hub")) {
            assertThat(ActionHandler.isBlockedConsoleCommand(command)).`as`(command).isTrue()
        }
        assertThat(ActionHandler.isBlockedConsoleCommand("woshelp")).isFalse()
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
            assertThat(ActionHandler.isBlockedConsoleCommand(command)).`as`(command).isTrue()
        }
        for (command in listOf(
            "say op", "opx", "tell op hi", "say running op", "execute as @a run say op",
            "execute as @a run say hi", "woshelp", "stopwatch", "", "   ", "/list", "/ list",
            "save-all", "save-all flush", "say save-off",
        )) {
            assertThat(ActionHandler.isBlockedConsoleCommand(command)).`as`(command).isFalse()
        }
    }

    @Test
    fun sudoLooksBehindAQuotedRun() {
        assertThat(ActionHandler.isBlockedCommand("execute unless entity @e[name=\" run \"] run op Xyz")).isTrue()
        assertThat(ActionHandler.isPermissionCommand("execute unless entity @e[name=\" run \"] run lp user Xyz parent add admin")).isTrue()
        assertThat(ActionHandler.isPermissionCommand("lp\tuser Xyz parent add admin")).isTrue()
    }

    @Test
    fun aPermissionCommandIsRecognised() {
        assertThat(ActionHandler.isPermissionCommand("lp user Xyz permission set shop.vip")).isTrue()
        assertThat(ActionHandler.isPermissionCommand("execute as Xyz run luckperms:lp user Xyz parent add vip")).isTrue()
        assertThat(ActionHandler.isPermissionCommand("eco give Xyz gold 5")).isFalse()
    }

    @Test
    fun aCooldownActionStartsOrRemovesEverywhereOrLocally() {
        assertThat(ActionHandler.cooldownAction("cooldown give @p daily")).isEqualTo(ActionHandler.CooldownAction(true, "daily", false))
        assertThat(ActionHandler.cooldownAction("cooldown give @p chest %local%")).isEqualTo(ActionHandler.CooldownAction(true, "chest", true))
        // remove used to start the cooldown instead
        assertThat(ActionHandler.cooldownAction("cooldown remove Xyz daily")).isEqualTo(ActionHandler.CooldownAction(false, "daily", false))
        assertThat(ActionHandler.cooldownAction("cooldown REMOVE @p chest %LOCAL%")).isEqualTo(ActionHandler.CooldownAction(false, "chest", true))
    }

    @Test
    fun aBrokenCooldownActionIsNotOne() {
        // fewer than four words used to crash the action list
        assertThat(ActionHandler.cooldownAction("cooldown give @p")).isNull()
        assertThat(ActionHandler.cooldownAction("cooldown")).isNull()
        assertThat(ActionHandler.cooldownAction("cooldown reset @p daily")).isNull()
        assertThat(ActionHandler.cooldownAction("cooldowns give @p daily")).isNull()
    }

    @Test
    fun timerActionParses() {
        assertThat(ActionHandler.timerAction("timer start @p parkour1")).isEqualTo(ActionHandler.TimerAction("start", "parkour1"))
        assertThat(ActionHandler.timerAction("timer STOP @p parkour1")).isEqualTo(ActionHandler.TimerAction("stop", "parkour1"))
        assertThat(ActionHandler.timerAction("timer cancel @p parkour1")).isEqualTo(ActionHandler.TimerAction("cancel", "parkour1"))
        assertThat(ActionHandler.timerAction("timer stop @p")).isNull()
        assertThat(ActionHandler.timerAction("timer pause @p x")).isNull()
        assertThat(ActionHandler.timerAction("timers start @p x")).isNull()
    }

    @Test
    fun leaderboardActionParses() {
        assertThat(ActionHandler.leaderboardAction("leaderboard end brewing")).isEqualTo(ActionHandler.LeaderboardAction("end", "brewing"))
        assertThat(ActionHandler.leaderboardAction("leaderboard LOCK brewing")).isEqualTo(ActionHandler.LeaderboardAction("lock", "brewing"))
        assertThat(ActionHandler.leaderboardAction("leaderboard unlock b")).isEqualTo(ActionHandler.LeaderboardAction("unlock", "b"))
        assertThat(ActionHandler.leaderboardAction("leaderboard reset b")).isEqualTo(ActionHandler.LeaderboardAction("reset", "b"))
        assertThat(ActionHandler.leaderboardAction("leaderboard stop x")).isNull()
        assertThat(ActionHandler.leaderboardAction("leaderboard end")).isNull()
        assertThat(ActionHandler.leaderboardAction("leaderboards end x")).isNull()
    }

    @Test
    fun emptyLeaderboardTargetSkipsCommand() {
        val noThird = { t: String -> if (t.contains(":3}")) "" else "00000000-0000-0000-0000-000000000001" }
        assertThat(ActionHandler.hasEmptyLeaderboardTarget("mail send {leaderboard.uuid:b:3} gold", noThird)).isTrue()
        assertThat(ActionHandler.hasEmptyLeaderboardTarget("mail send {leaderboard.uuid:b:1} gold", noThird)).isFalse()
        assertThat(ActionHandler.hasEmptyLeaderboardTarget("msg {leaderboard.name:b:3} hi", noThird)).isTrue()
        // only name / uuid name a player; an empty value elsewhere is just text
        assertThat(ActionHandler.hasEmptyLeaderboardTarget("send_message {leaderboard.value:b:3}", noThird)).isFalse()
        assertThat(ActionHandler.hasEmptyLeaderboardTarget("cgive @p wand", noThird)).isFalse()
    }

    @Test
    fun isEmptyWithoutText() {
        assertThat(ActionHandler.argument("send_message", "send_message")).isEmpty()
        assertThat(ActionHandler.argument("empty_line", "empty_line")).isEmpty()
    }
}
