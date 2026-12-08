package me.hektortm.wossystems.systems.regions

import net.kyori.adventure.text.format.ShadowColor
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer
import org.assertj.core.api.Assertions.assertThat
import org.bukkit.entity.Player
import org.junit.jupiter.api.Test
import org.mockito.Mockito.mock
import org.mockito.Mockito.`when`
import java.util.UUID

class RegionBossBarTest {

    private fun player(): Player {
        val p = mock(Player::class.java)
        `when`(p.uniqueId).thenReturn(UUID.randomUUID())
        return p
    }

    @Test
    fun aRegionNameWithQuotesIsShown() {
        val bars = RegionBossBar()
        val p = player()
        bars.createBossBar(p)

        bars.updateBossBar(p, "The \"Inn\" \\ yard")

        val text = PlainTextComponentSerializer.plainText().serialize(bars.bar(p)!!.name())
        assertThat(text).contains("\"").contains("\\")
    }

    @Test
    fun theNameHasNoShadow() {
        val bars = RegionBossBar()
        val p = player()
        bars.createBossBar(p)

        bars.updateBossBar(p, "Inn")

        assertThat(bars.bar(p)!!.name().style().shadowColor()).isEqualTo(ShadowColor.shadowColor(0))
    }
}
