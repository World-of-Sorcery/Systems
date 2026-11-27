package me.hektortm.wossystems.condition

import me.hektortm.wossystems.player.PlayerSession
import me.hektortm.wossystems.player.PlayerSessions
import me.hektortm.wossystems.systems.quests.QuestEngine
import me.hektortm.wossystems.systems.quests.QuestRun
import org.assertj.core.api.Assertions.assertThat
import org.bukkit.entity.Player
import org.junit.jupiter.api.Test
import org.mockito.Mockito.mock
import org.mockito.Mockito.`when`
import java.util.UUID

/** What the quest conditions see of a player. */
class QuestConditionsTest {

    private val player = mock(Player::class.java).also { `when`(it.uniqueId).thenReturn(UUID.randomUUID()) }

    private fun run(running: Boolean, vararg at: String): QuestRun {
        val r = mock(QuestRun::class.java)
        `when`(r.running).thenReturn(running)
        `when`(r.active).thenReturn(mutableSetOf(*at))
        return r
    }

    private fun conditions(runs: MutableMap<String, QuestRun>?, completed: Set<String> = setOf()): QuestConditions {
        val engine = runs?.let { m -> mock(QuestEngine::class.java).also { `when`(it.runsOf(player)).thenReturn(m) } }
        val sessions = mock(PlayerSessions::class.java)
        val session = PlayerSession(player.uniqueId, "Steve")
        session.completedQuests.addAll(completed)
        `when`(sessions.get(player.uniqueId)).thenReturn(session)
        return QuestConditions({ engine }, { sessions })
    }

    @Test
    fun beforeTheEngineStartedNobodyIsOnAQuest() {
        val c = conditions(null)
        assertThat(c.isOn(player, "q")).isFalse()
        assertThat(c.isOnStep(player, "q", "s")).isFalse()
        assertThat(c.steps(player, "q")).isEqualTo("not on it")
    }

    @Test
    fun aRunningRunIsOnItsQuestAndAtItsSteps() {
        val c = conditions(mutableMapOf("q" to run(true, "talk", "walk")))
        assertThat(c.isOn(player, "q")).isTrue()
        assertThat(c.isOn(player, "other")).isFalse()
        assertThat(c.isOnStep(player, "q", " walk ")).isTrue()
        assertThat(c.isOnStep(player, "q", "fly")).isFalse()
        assertThat(c.isOnStep(player, "q", " ")).isFalse()
        assertThat(c.steps(player, "q")).isEqualTo("at talk, walk")
    }

    @Test
    fun aFinishedRunIsNoLongerOnIt() {
        val c = conditions(mutableMapOf("q" to run(false, "talk")))
        assertThat(c.isOn(player, "q")).isFalse()
        assertThat(c.isOnStep(player, "q", "talk")).isFalse()
        assertThat(c.steps(player, "q")).isEqualTo("not on it")
        assertThat(conditions(mutableMapOf("q" to run(true))).steps(player, "q")).isEqualTo("on it, at no step")
    }

    @Test
    fun completionComesFromTheSession() {
        val c = conditions(mutableMapOf(), completed = setOf("done"))
        assertThat(c.completed(player, "done")).isTrue()
        assertThat(c.completed(player, "open")).isFalse()
    }
}
