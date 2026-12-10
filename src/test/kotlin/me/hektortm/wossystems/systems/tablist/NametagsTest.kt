package me.hektortm.wossystems.systems.tablist

import net.kyori.adventure.text.Component
import net.kyori.adventure.text.format.NamedTextColor
import net.kyori.adventure.text.format.TextColor
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer
import org.assertj.core.api.Assertions.assertThat
import org.bukkit.Bukkit
import org.bukkit.scoreboard.Scoreboard
import org.bukkit.scoreboard.ScoreboardManager
import org.bukkit.scoreboard.Team
import org.junit.jupiter.api.Test
import org.mockito.ArgumentMatchers.anyString
import org.mockito.Mockito.mock
import org.mockito.Mockito.mockStatic
import org.mockito.Mockito.never
import org.mockito.Mockito.times
import org.mockito.Mockito.verify
import org.mockito.Mockito.`when`

class NametagsTest {

    private fun plain(c: Component): String = PlainTextComponentSerializer.plainText().serialize(c)

    @Test
    fun teamNamesSortLikeTheNames() {
        assertThat(Nametags.teamName("HektorTM")).isEqualTo("wos_hektortm")
        assertThat(Nametags.teamName("alice").compareTo(Nametags.teamName("Bob"))).isNegative()
    }

    @Test
    fun noPrefixIsAPlainWhiteName() {
        assertThat(Nametags.tagOf("", "Steve")).isEqualTo(Nametags.Tag.PLAIN)
        assertThat(Nametags.tagOf(null, "Steve")).isEqualTo(Nametags.Tag.PLAIN)
    }

    @Test
    fun thePrefixIsFollowedByASpaceAndTheNameTakesItsLastColour() {
        val tag = Nametags.tagOf("&8[&cDirector&8] &c", "HektorTM")
        assertThat(plain(tag.prefix)).isEqualTo("[Director]  ")
        assertThat(tag.color).isEqualTo(NamedTextColor.RED)
    }

    @Test
    fun aNameAfterAPrefixWithoutColourAtTheEndHasThePrefixColour() {
        assertThat(Nametags.tagOf("&6Wizard", "Steve").color).isEqualTo(NamedTextColor.GOLD)
    }

    @Test
    fun aHexColourBecomesTheNearestChatColour() {
        val tag = Nametags.tagOf("#ff5555Staff", "Steve")
        assertThat(tag.color).isEqualTo(NamedTextColor.RED)
    }

    @Test
    fun theSameRemoteNamesDoNotWalkTheScoreboardsAgain() {
        mockStatic(Bukkit::class.java).use { bukkit ->
            val board = mock(Scoreboard::class.java)
            `when`(board.registerNewTeam(anyString())).thenAnswer { mock(Team::class.java) }
            val boards = mock(ScoreboardManager::class.java)
            `when`(boards.mainScoreboard).thenReturn(board)
            bukkit.`when`<ScoreboardManager> { Bukkit.getScoreboardManager() }.thenReturn(boards)

            val tags = Nametags()
            tags.setRemote(setOf("Alex"))
            tags.setRemote(setOf("Alex"))
            bukkit.verify({ Bukkit.getScoreboardManager() }, times(1))
            tags.setRemote(setOf("Alex", "Bob"))
            bukkit.verify({ Bukkit.getScoreboardManager() }, times(2))
        }
    }

    /** A main scoreboard whose team for Steve is [team]; runs [body] with Bukkit mocked. */
    private fun withSteveTeam(team: Team, body: () -> Unit) {
        mockStatic(Bukkit::class.java).use { bukkit ->
            val board = mock(Scoreboard::class.java)
            `when`(board.getTeam("wos_steve")).thenReturn(team)
            val boards = mock(ScoreboardManager::class.java)
            `when`(boards.mainScoreboard).thenReturn(board)
            bukkit.`when`<ScoreboardManager> { Bukkit.getScoreboardManager() }.thenReturn(boards)
            body()
        }
    }

    @Test
    fun turningCollisionOffChangesTheTeamAtOnce() {
        val team = mock(Team::class.java)
        withSteveTeam(team) {
            val tags = Nametags()
            tags.setLocal(mapOf("Steve" to ""))
            verify(team).setOption(Team.Option.COLLISION_RULE, Team.OptionStatus.ALWAYS)

            tags.setCollides("Steve", false)
            verify(team).setOption(Team.Option.COLLISION_RULE, Team.OptionStatus.NEVER)
        }
    }

    @Test
    fun collisionSetBeforeThePlayerHasATeamIsUsedWhenItIsMade() {
        val team = mock(Team::class.java)
        withSteveTeam(team) {
            val tags = Nametags()
            tags.setCollides("Steve", false)
            tags.setLocal(mapOf("Steve" to ""))
            verify(team).setOption(Team.Option.COLLISION_RULE, Team.OptionStatus.NEVER)
            verify(team, never()).setOption(Team.Option.COLLISION_RULE, Team.OptionStatus.ALWAYS)
        }
    }

    @Test
    fun anUnchangedCollisionRuleIsNotSentAgain() {
        val team = mock(Team::class.java)
        `when`(team.getOption(Team.Option.COLLISION_RULE)).thenReturn(Team.OptionStatus.ALWAYS)
        withSteveTeam(team) {
            val tags = Nametags()
            tags.setLocal(mapOf("Steve" to ""))
            tags.setCollides("Steve", true)
            verify(team, never()).setOption(Team.Option.COLLISION_RULE, Team.OptionStatus.ALWAYS)
        }
    }

    @Test
    fun colourAtTheEndIsInheritedAndSkipsEmptyText() {
        val c = Component.text("a", NamedTextColor.BLUE)
            .append(Component.text("b"))
            .append(Component.text("", NamedTextColor.GREEN))
        assertThat(Nametags.colorAtEnd(c)).isEqualTo(NamedTextColor.BLUE as TextColor)
        assertThat(Nametags.colorAtEnd(Component.text("plain"))).isNull()
    }
}
