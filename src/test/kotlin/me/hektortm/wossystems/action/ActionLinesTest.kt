package me.hektortm.wossystems.action

import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test

class ActionLinesTest {

    @Test
    fun takesWhatFollowsTheKeyword() {
        assertThat(ActionLines.argument("send_message &aHi", "send_message")).isEqualTo("&aHi")
        assertThat(ActionLines.argument("send_title &6Hi -s &7there", "send_title")).isEqualTo("&6Hi -s &7there")
    }

    @Test
    fun keepsTheKeywordWhenItAppearsInTheText() {
        // The old replace("send_message ", "") also cut it out of the message itself.
        assertThat(ActionLines.argument("send_message type send_message to test", "send_message"))
            .isEqualTo("type send_message to test")
    }

    @Test
    fun aWaitIsReadInTicks() {
        assertThat(ActionLines.waitTicks("wait 3000")).isEqualTo(60) // a bare number is milliseconds
        assertThat(ActionLines.waitTicks("wait 500ms")).isEqualTo(10)
        assertThat(ActionLines.waitTicks("wait 2s")).isEqualTo(40)
        assertThat(ActionLines.waitTicks("wait 1.5s")).isEqualTo(30)
        assertThat(ActionLines.waitTicks("wait 5t")).isEqualTo(5)
        assertThat(ActionLines.waitTicks("wait 10")).isEqualTo(1) // shorter than a tick: one tick
    }

    @Test
    fun aWaitWithoutAReadableTimeWaitsNothing() {
        assertThat(ActionLines.waitTicks("wait")).isZero()
        assertThat(ActionLines.waitTicks("wait soon")).isZero()
        assertThat(ActionLines.waitTicks("wait -5s")).isZero()
    }

    @Test
    fun otherActionsAreNotAWait() {
        assertThat(ActionLines.waitTicks("waitlist add @p")).isEqualTo(-1)
        assertThat(ActionLines.waitTicks("send_message wait 5")).isEqualTo(-1)
    }

    @Test
    fun aCooldownActionStartsOrRemovesEverywhereOrLocally() {
        assertThat(ActionLines.cooldownAction("cooldown give @p daily")).isEqualTo(ActionLines.CooldownAction(true, "daily", false))
        assertThat(ActionLines.cooldownAction("cooldown give @p chest %local%")).isEqualTo(ActionLines.CooldownAction(true, "chest", true))
        // remove used to start the cooldown instead
        assertThat(ActionLines.cooldownAction("cooldown remove Xyz daily")).isEqualTo(ActionLines.CooldownAction(false, "daily", false))
        assertThat(ActionLines.cooldownAction("cooldown REMOVE @p chest %LOCAL%")).isEqualTo(ActionLines.CooldownAction(false, "chest", true))
    }

    @Test
    fun aGlobalCooldownNeedsNoPlayer() {
        val boss = ActionLines.CooldownAction(true, "global_boss", false)
        assertThat(ActionLines.cooldownAction("cooldown give global_boss")).isEqualTo(boss)
        assertThat(ActionLines.cooldownAction("cooldown give @p global_boss")).isEqualTo(boss)
        assertThat(ActionLines.cooldownAction("cooldown remove global_boss %local%")).isEqualTo(ActionLines.CooldownAction(false, "global_boss", true))
        assertThat(ActionLines.cooldownAction("cooldown give global_bob daily")).isEqualTo(ActionLines.CooldownAction(true, "daily", false)) // a player's name
        assertThat(ActionLines.cooldownAction("cooldown give daily")).isNull()
    }

    @Test
    fun aLoottableTriggerForTheActingPlayerIsRolledAsAnAction() {
        assertThat(ActionLines.loottableTrigger("loottable trigger @p Chest_1", "Alex")).isEqualTo("chest_1")
        assertThat(ActionLines.loottableTrigger("loottable TRIGGER alex box", "Alex")).isEqualTo("box")
    }

    @Test
    fun otherLoottableLinesStayConsoleCommands() {
        assertThat(ActionLines.loottableTrigger("loottable trigger Steve box", "Alex")).isNull() // another player
        assertThat(ActionLines.loottableTrigger("loottable chest 3 @p box", "Alex")).isNull()
        assertThat(ActionLines.loottableTrigger("loottable trigger @p", "Alex")).isNull()
        assertThat(ActionLines.loottableTrigger("loottables trigger @p box", "Alex")).isNull()
    }

    @Test
    fun aBrokenCooldownActionIsNotOne() {
        // fewer than four words used to crash the action list
        assertThat(ActionLines.cooldownAction("cooldown give @p")).isNull()
        assertThat(ActionLines.cooldownAction("cooldown")).isNull()
        assertThat(ActionLines.cooldownAction("cooldown reset @p daily")).isNull()
        assertThat(ActionLines.cooldownAction("cooldowns give @p daily")).isNull()
    }

    @Test
    fun timerActionParses() {
        assertThat(ActionLines.timerAction("timer start @p parkour1")).isEqualTo(ActionLines.TimerAction("start", "parkour1"))
        assertThat(ActionLines.timerAction("timer STOP @p parkour1")).isEqualTo(ActionLines.TimerAction("stop", "parkour1"))
        assertThat(ActionLines.timerAction("timer cancel @p parkour1")).isEqualTo(ActionLines.TimerAction("cancel", "parkour1"))
        assertThat(ActionLines.timerAction("timer stop @p")).isNull()
        assertThat(ActionLines.timerAction("timer pause @p x")).isNull()
        assertThat(ActionLines.timerAction("timers start @p x")).isNull()
    }

    @Test
    fun leaderboardActionParses() {
        assertThat(ActionLines.leaderboardAction("leaderboard end brewing")).isEqualTo(ActionLines.LeaderboardAction("end", "brewing"))
        assertThat(ActionLines.leaderboardAction("leaderboard LOCK brewing")).isEqualTo(ActionLines.LeaderboardAction("lock", "brewing"))
        assertThat(ActionLines.leaderboardAction("leaderboard unlock b")).isEqualTo(ActionLines.LeaderboardAction("unlock", "b"))
        assertThat(ActionLines.leaderboardAction("leaderboard reset b")).isEqualTo(ActionLines.LeaderboardAction("reset", "b"))
        assertThat(ActionLines.leaderboardAction("leaderboard stop x")).isNull()
        assertThat(ActionLines.leaderboardAction("leaderboard end")).isNull()
        assertThat(ActionLines.leaderboardAction("leaderboards end x")).isNull()
    }

    @Test
    fun emptyLeaderboardTargetSkipsCommand() {
        val noThird = { t: String -> if (t.contains(":3}")) "" else "00000000-0000-0000-0000-000000000001" }
        assertThat(ActionLines.hasEmptyLeaderboardTarget("mail send {leaderboard.uuid:b:3} gold", noThird)).isTrue()
        assertThat(ActionLines.hasEmptyLeaderboardTarget("mail send {leaderboard.uuid:b:1} gold", noThird)).isFalse()
        assertThat(ActionLines.hasEmptyLeaderboardTarget("msg {leaderboard.name:b:3} hi", noThird)).isTrue()
        // only name / uuid name a player; an empty value elsewhere is just text
        assertThat(ActionLines.hasEmptyLeaderboardTarget("send_message {leaderboard.value:b:3}", noThird)).isFalse()
        assertThat(ActionLines.hasEmptyLeaderboardTarget("cgive @p wand", noThird)).isFalse()
    }

    @Test
    fun isEmptyWithoutText() {
        assertThat(ActionLines.argument("send_message", "send_message")).isEmpty()
        assertThat(ActionLines.argument("empty_line", "empty_line")).isEmpty()
    }

}
