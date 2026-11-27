package me.hektortm.wossystems.systems.quests

import org.bukkit.entity.Player
import org.bukkit.event.block.Action
import org.bukkit.event.player.PlayerInteractEvent
import org.bukkit.inventory.EquipmentSlot
import org.junit.jupiter.api.Test
import org.mockito.Mockito.mock
import org.mockito.Mockito.never
import org.mockito.Mockito.times
import org.mockito.Mockito.verify
import org.mockito.Mockito.`when`

/** A right-click by a player without a quest leaves before reading the item in hand. */
class QuestListenerTest {

    private fun rightClick(p: Player): PlayerInteractEvent {
        val event = mock(PlayerInteractEvent::class.java)
        `when`(event.hand).thenReturn(EquipmentSlot.HAND)
        `when`(event.action).thenReturn(Action.RIGHT_CLICK_AIR)
        `when`(event.player).thenReturn(p)
        return event
    }

    @Test
    fun withoutARunTheItemIsNotRead() {
        val p = mock(Player::class.java)
        val engine = mock(QuestEngine::class.java) // hasRuns answers false
        val event = rightClick(p)
        QuestListener(engine).onUse(event)
        verify(event, never()).item
    }

    @Test
    fun withARunTheItemIsRead() {
        val p = mock(Player::class.java)
        val engine = mock(QuestEngine::class.java)
        `when`(engine.hasRuns(p)).thenReturn(true)
        val event = rightClick(p)
        QuestListener(engine).onUse(event)
        verify(event, times(1)).item
    }
}
