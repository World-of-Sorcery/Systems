package me.hektortm.wossystems.systems.quests

import me.hektortm.wossystems.WoSSystems
import me.hektortm.wossystems.database.DAOHub
import me.hektortm.wossystems.player.ApiWriter
import me.hektortm.wossystems.player.PlayerSession
import me.hektortm.wossystems.player.PlayerSessions
import org.assertj.core.api.Assertions.assertThat
import org.bukkit.entity.Player
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Test
import org.mockito.ArgumentMatchers.any
import org.mockito.ArgumentMatchers.anyString
import org.mockito.Mockito.mock
import org.mockito.Mockito.never
import org.mockito.Mockito.verify
import org.mockito.Mockito.`when`
import java.util.UUID

/**
 * "Reset my test progress" while the player is online: the runs the engine holds are the
 * deleted ones and must go without being saved (a save would write them back).
 */
class QuestEngineResetTest {

    @AfterEach
    fun uninstallHooks() {
        QuestHooks.install(null, null)
    }

    @Test
    fun resetDropsRunsWithoutSaving() {
        val plugin = mock(WoSSystems::class.java)
        val hub = mock(DAOHub::class.java)
        val store = mock(QuestStore::class.java)
        val writer = mock(ApiWriter::class.java)
        val sessions = mock(PlayerSessions::class.java)
        `when`(hub.questStore).thenReturn(store)
        `when`(store.writer).thenReturn(writer)
        `when`(hub.sessions).thenReturn(sessions)
        // The fresh session after the reset: no quests.
        `when`(sessions.get(PLAYER)).thenReturn(PlayerSession(PLAYER, "Tester"))
        val p = mock(Player::class.java)
        `when`(p.uniqueId).thenReturn(PLAYER)

        val engine = QuestEngine(plugin, hub)
        val old = QuestRun("fry", 2, "sequence")
        old.active.add("k")
        engine.runsOf(p)["fry"] = old
        assertThat(engine.runsOf(p)).containsKey("fry")

        engine.resetRuns(p)

        assertThat(engine.runsOf(p)).isEmpty()
        verify(writer, never()).put(anyString(), any())
        verify(writer, never()).post(anyString(), any())
    }

    private companion object {
        val PLAYER: UUID = UUID.fromString("0a0a0a0a-0000-0000-0000-000000000001")
    }
}
