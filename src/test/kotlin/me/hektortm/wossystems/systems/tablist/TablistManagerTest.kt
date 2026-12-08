package me.hektortm.wossystems.systems.tablist

import net.kyori.adventure.text.Component
import org.bukkit.Bukkit
import org.bukkit.entity.Player
import org.bukkit.plugin.Plugin
import org.bukkit.plugin.PluginManager
import org.bukkit.scoreboard.Scoreboard
import org.bukkit.scoreboard.ScoreboardManager
import org.bukkit.scoreboard.Team
import org.junit.jupiter.api.Test
import org.mockito.ArgumentMatchers.any
import org.mockito.ArgumentMatchers.anyInt
import org.mockito.ArgumentMatchers.anyString
import org.mockito.MockedStatic
import org.mockito.Mockito.mock
import org.mockito.Mockito.mockStatic
import org.mockito.Mockito.times
import org.mockito.Mockito.verify
import org.mockito.Mockito.`when`
import java.util.UUID

/** The tab list every 5 seconds: only what changed is sent. */
class TablistManagerTest {

    private fun player(name: String): Player {
        val p = mock(Player::class.java)
        `when`(p.name).thenReturn(name)
        `when`(p.uniqueId).thenReturn(UUID.randomUUID())
        return p
    }

    /** Bukkit with these players online, no LuckPerms (every rank is NONE) and one scoreboard. */
    private fun server(bukkit: MockedStatic<Bukkit>, vararg online: Player) {
        val plugins = mock(PluginManager::class.java)
        `when`(plugins.isPluginEnabled(anyString())).thenReturn(false)
        bukkit.`when`<PluginManager> { Bukkit.getPluginManager() }.thenReturn(plugins)
        bukkit.`when`<Collection<Player>> { Bukkit.getOnlinePlayers() }.thenReturn(listOf(*online))
        val board = mock(Scoreboard::class.java)
        `when`(board.registerNewTeam(anyString())).thenAnswer { mock(Team::class.java) }
        for (p in online) `when`(p.scoreboard).thenReturn(board)
        val boards = mock(ScoreboardManager::class.java)
        `when`(boards.mainScoreboard).thenReturn(board)
        bukkit.`when`<ScoreboardManager> { Bukkit.getScoreboardManager() }.thenReturn(boards)
    }

    @Test
    fun anUnchangedPlayerIsSentNothingTheSecondTime() {
        val steve = player("Steve")
        mockStatic(Bukkit::class.java).use { bukkit ->
            server(bukkit, steve)
            val tab = TablistManager(mock(Plugin::class.java), Nametags())
            tab.refresh()
            tab.refresh()
            verify(steve, times(1)).playerListName(any(Component::class.java))
            verify(steve, times(1)).playerListOrder = anyInt()
            verify(steve, times(1)).sendPlayerListHeaderAndFooter(any(Component::class.java), any(Component::class.java))
        }
    }

    @Test
    fun unchangedNametagsDoNotWalkTheScoreboardsAgain() {
        val steve = player("Steve")
        mockStatic(Bukkit::class.java).use { bukkit ->
            server(bukkit, steve)
            val tab = TablistManager(mock(Plugin::class.java), Nametags())
            tab.refresh()
            tab.refresh()
            bukkit.verify({ Bukkit.getScoreboardManager() }, times(1))
        }
    }

    @Test
    fun aNewPlayerCountIsSentToEveryone() {
        val steve = player("Steve")
        val alex = player("Alex")
        mockStatic(Bukkit::class.java).use { bukkit ->
            server(bukkit, steve)
            val tab = TablistManager(mock(Plugin::class.java), Nametags())
            tab.refresh()
            server(bukkit, steve, alex)
            tab.refresh()
            verify(steve, times(2)).sendPlayerListHeaderAndFooter(any(Component::class.java), any(Component::class.java))
            verify(steve, times(1)).playerListName(any(Component::class.java))
        }
    }
}
