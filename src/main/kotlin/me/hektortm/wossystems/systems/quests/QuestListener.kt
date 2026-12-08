package me.hektortm.wossystems.systems.quests

import me.hektortm.wossystems.systems.citems.CitemManager
import net.citizensnpcs.api.event.NPCRightClickEvent
import org.aselstudios.luxdialoguesapi.Events.DialogueAnsweredEvent
import org.aselstudios.luxdialoguesapi.Events.DialogueStopEvent
import org.bukkit.entity.Player
import org.bukkit.event.EventHandler
import org.bukkit.event.EventPriority
import org.bukkit.event.Listener
import org.bukkit.event.block.Action
import org.bukkit.event.entity.EntityPickupItemEvent
import org.bukkit.event.player.PlayerInteractEvent
import org.bukkit.event.player.PlayerJoinEvent
import org.bukkit.event.player.PlayerQuitEvent
import org.bukkit.inventory.EquipmentSlot

/**
 * Loads a player's runs at login and saves them at logout, and reports the
 * events that come straight from the server, Citizens and LuxDialogues
 * (the other systems report through [QuestHooks]).
 */
class QuestListener(private val engine: QuestEngine) : Listener {

    @EventHandler
    fun onJoin(event: PlayerJoinEvent) {
        engine.load(event.player)
    }

    @EventHandler
    fun onQuit(event: PlayerQuitEvent) {
        engine.unload(event.player)
    }

    @EventHandler(priority = EventPriority.MONITOR)
    fun onNpc(event: NPCRightClickEvent) {
        engine.report(event.clicker, "npc", "right_click", mapOf("npc" to event.npc.id.toString()))
    }

    @EventHandler
    fun onDialogEnd(event: DialogueStopEvent) {
        val player: Player? = event.player
        val dialogue = event.dialogue
        if (player == null || dialogue == null) return
        engine.report(player, "dialog", "finished", mapOf("dialog" to dialogue.dialogueID))
    }

    @EventHandler
    fun onDialogAnswer(event: DialogueAnsweredEvent) {
        val player: Player? = event.player
        val dialogue = event.dialogue
        val answer = event.answer
        if (player == null || dialogue == null || answer == null) return
        engine.report(player, "dialog", "answer_picked", mapOf("dialog" to dialogue.dialogueID, "answer" to answer.answerID.toString()))
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    fun onPickup(event: EntityPickupItemEvent) {
        val p = event.entity as? Player ?: return
        if (!engine.hasRuns(p)) return // nothing can wait for it: the item isn't read
        val id = CitemManager.citemIdOf(event.item.itemStack)
        if (id != null) engine.report(p, "citem", "obtained", mapOf("citem" to id))
    }

    @EventHandler(priority = EventPriority.MONITOR)
    fun onUse(event: PlayerInteractEvent) {
        if (event.hand != EquipmentSlot.HAND) return
        if (event.action != Action.RIGHT_CLICK_AIR && event.action != Action.RIGHT_CLICK_BLOCK) return
        if (!engine.hasRuns(event.player)) return // nothing can wait for it: the item isn't read
        val id = CitemManager.citemIdOf(event.item)
        if (id != null) engine.report(event.player, "citem", "used", mapOf("citem" to id))
    }
}
