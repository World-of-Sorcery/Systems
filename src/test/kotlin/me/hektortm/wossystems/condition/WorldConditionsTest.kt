package me.hektortm.wossystems.condition

import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.bukkit.NamespacedKey
import org.bukkit.World
import org.junit.jupiter.api.Test
import org.mockito.Mockito.mock
import org.mockito.Mockito.`when`

/** The weather, biome and time conditions. */
class WorldConditionsTest {

    private fun world(storm: Boolean = false, thunder: Boolean = false, time: Long = 0): World {
        val w = mock(World::class.java)
        `when`(w.hasStorm()).thenReturn(storm)
        `when`(w.isThundering).thenReturn(thunder)
        `when`(w.time).thenReturn(time)
        return w
    }

    @Test
    fun weatherReadsTheWorld() {
        assertThat(WorldConditions.weather(world(storm = true, thunder = true))).isEqualTo("thunder")
        assertThat(WorldConditions.weather(world(storm = true))).isEqualTo("rain")
        assertThat(WorldConditions.weather(world())).isEqualTo("clear")
    }

    @Test
    fun rainIsTrueDuringThunder() {
        val w = world(storm = true, thunder = true)
        assertThat(WorldConditions.weatherIs(w, "rain")).isTrue()
        assertThat(WorldConditions.weatherIs(w, "thunder")).isTrue()
        assertThat(WorldConditions.weatherIs(w, "clear")).isFalse()
    }

    @Test
    fun plainRainIsNoThunder() {
        val w = world(storm = true)
        assertThat(WorldConditions.weatherIs(w, "rain")).isTrue()
        assertThat(WorldConditions.weatherIs(w, "thunder")).isFalse()
    }

    /** Minecraft keeps the thunder flag apart from rain: set without rain, the sky is clear. */
    @Test
    fun thunderFlagWithoutRainIsClear() {
        val w = world(thunder = true)
        assertThat(WorldConditions.weather(w)).isEqualTo("clear")
        assertThat(WorldConditions.weatherIs(w, "thunder")).isFalse()
        assertThat(WorldConditions.weatherIs(w, "clear")).isTrue()
    }

    @Test
    fun weatherIgnoresCaseAndSpaces() {
        assertThat(WorldConditions.weatherIs(world(storm = true), " Rain ")).isTrue()
    }

    @Test
    fun unknownWeatherWordIsNull() {
        val w = world()
        assertThat(WorldConditions.weatherIs(w, "snow")).isNull()
        assertThat(WorldConditions.weatherIs(w, null)).isNull()
    }

    @Test
    fun biomeWithoutNamespaceIsMinecraft() {
        val here = NamespacedKey.minecraft("plains").toString()
        assertThat(WorldConditions.biomeIs(here, "plains")).isTrue()
        assertThat(WorldConditions.biomeIs(here, " MINECRAFT:Plains ")).isTrue()
        assertThat(WorldConditions.biomeIs(here, "desert")).isFalse()
        assertThat(WorldConditions.biomeIs(here, "")).isNull()
        assertThat(WorldConditions.biomeIs(here, null)).isNull()
    }

    @Test
    fun datapackBiomeByFullId() {
        val here = NamespacedKey("wos", "ashlands").toString()
        assertThat(WorldConditions.biomeIs(here, "wos:ashlands")).isTrue()
        assertThat(WorldConditions.biomeIs(here, "ashlands")).isFalse()
    }

    @Test
    fun timeBetweenPlainRange() {
        assertThat(WorldConditions.timeBetween(13000, 12000, 14000)).isTrue()
        assertThat(WorldConditions.timeBetween(11999, 12000, 14000)).isFalse()
        assertThat(WorldConditions.timeBetween(14001, 12000, 14000)).isFalse()
        assertThat(WorldConditions.timeBetween(12000, 12000, 14000)).isTrue()
        assertThat(WorldConditions.timeBetween(14000, 12000, 14000)).isTrue()
    }

    @Test
    fun timeBetweenWraps() {
        assertThat(WorldConditions.timeBetween(23000, 22000, 2000)).isTrue()
        assertThat(WorldConditions.timeBetween(1000, 22000, 2000)).isTrue()
        assertThat(WorldConditions.timeBetween(0, 22000, 2000)).isTrue()
        assertThat(WorldConditions.timeBetween(12000, 22000, 2000)).isFalse()
    }

    @Test
    fun tickIsTheTimeOfDay() {
        assertThat(WorldConditions.tick(world(time = 30000))).isEqualTo(6000)
        assertThat(WorldConditions.tick(world(time = 13450))).isEqualTo(13450)
    }

    @Test
    fun parseTickAcceptsWholeAndCalculatedNumbers() {
        assertThat(WorldConditions.parseTick("13000")).isEqualTo(13000)
        assertThat(WorldConditions.parseTick(" 13000.0 ")).isEqualTo(13000)
        assertThat(WorldConditions.parseTick("0")).isEqualTo(0)
        assertThat(WorldConditions.parseTick("23999")).isEqualTo(23999)
    }

    @Test
    fun parseTickRejectsOthers() {
        for (bad in listOf("24000", "-1", "abc", "", "NaN", null)) {
            assertThatThrownBy { WorldConditions.parseTick(bad) }.isInstanceOf(NumberFormatException::class.java)
        }
    }
}
