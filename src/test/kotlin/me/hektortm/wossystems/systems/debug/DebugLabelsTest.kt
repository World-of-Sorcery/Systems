package me.hektortm.wossystems.systems.debug

import me.hektortm.wossystems.systems.interactions.model.InteractionKey
import org.bukkit.Location
import org.bukkit.entity.Player
import org.junit.jupiter.api.Test
import org.mockito.Mockito.mock
import org.mockito.Mockito.never
import org.mockito.Mockito.verify
import org.mockito.Mockito.`when`
import java.util.UUID

/** The interaction pass asks for a label per binding and player every second: without debug mode that costs nothing. */
class DebugLabelsTest {

    @Test
    fun aPlayerWithoutDebugModeIsNotLookedAt() {
        val labels = DebugLabels(DebugMode())
        val player = mock(Player::class.java)
        `when`(player.uniqueId).thenReturn(UUID.randomUUID())

        labels.beginPass()
        labels.show(player, "shop", mock(InteractionKey::class.java), mock(Location::class.java), false, 0.0)
        labels.endPass()

        verify(player, never()).world
        verify(player, never()).location
    }
}
