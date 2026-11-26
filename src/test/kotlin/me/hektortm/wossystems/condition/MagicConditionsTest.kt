package me.hektortm.wossystems.condition

import me.hektortm.wossystems.systems.magic.MagicData
import me.hektortm.wossystems.systems.magic.MagicSystem
import org.assertj.core.api.Assertions.assertThat
import org.bukkit.entity.Player
import org.junit.jupiter.api.Test
import org.mockito.ArgumentMatchers.anyLong
import org.mockito.ArgumentMatchers.anyString
import org.mockito.Mockito.RETURNS_DEEP_STUBS
import org.mockito.Mockito.mock
import org.mockito.Mockito.`when`

/** What the magic conditions see of a player. */
class MagicConditionsTest {

    private val player = mock(Player::class.java)

    private fun withData(data: MagicData?): MagicConditions {
        val magic = mock(MagicSystem::class.java, RETURNS_DEEP_STUBS)
        `when`(magic.players().data(player)).thenReturn(data)
        return MagicConditions { magic }
    }

    @Test
    fun withoutMagicEveryHasFails() {
        val none = MagicConditions { null }
        assertThat(none.knows(player, "fire")).isFalse()
        assertThat(none.level(player, "fire")).isZero()
        assertThat(none.selected(player)).isNull()
        assertThat(none.cooldownMs(player, "fire")).isZero()
        assertThat(none.mana(player)).isZero()
        assertThat(none.hasWand(player)).isFalse()
        assertThat(none.holdsWand(player)).isFalse()
    }

    @Test
    fun withoutDataForThePlayerEveryHasFails() {
        val c = withData(null)
        assertThat(c.knows(player, "fire")).isFalse()
        assertThat(c.level(player, "fire")).isZero()
        assertThat(c.mana(player)).isZero()
    }

    @Test
    fun aKnownSpellHasItsLevelAnUnknownOneZero() {
        val data = mock(MagicData::class.java)
        `when`(data.knows("fire")).thenReturn(true)
        `when`(data.level("fire")).thenReturn(3)
        `when`(data.level("ice")).thenReturn(9) // not known: never read
        val c = withData(data)
        assertThat(c.knows(player, "fire")).isTrue()
        assertThat(c.level(player, "fire")).isEqualTo(3)
        assertThat(c.level(player, "ice")).isZero()
    }

    @Test
    fun selectedCooldownManaAndWandComeFromTheData() {
        val data = mock(MagicData::class.java)
        `when`(data.selected()).thenReturn("fire")
        `when`(data.cooldownLeft(anyString(), anyLong())).thenReturn(1500L)
        `when`(data.mana()).thenReturn(42.5)
        val c = withData(data)
        assertThat(c.selected(player)).isEqualTo("fire")
        assertThat(c.cooldownMs(player, "fire")).isEqualTo(1500L)
        assertThat(c.mana(player)).isEqualTo(42.5)
        assertThat(c.hasWand(player)).isFalse() // no wand in the data
    }
}
