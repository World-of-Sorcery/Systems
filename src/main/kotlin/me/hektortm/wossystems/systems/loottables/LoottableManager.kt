package me.hektortm.wossystems.systems.loottables

import me.hektortm.wosCore.Utils
import me.hektortm.wossystems.WoSSystems
import me.hektortm.wossystems.action.ActionHandler
import me.hektortm.wossystems.database.DAOHub
import me.hektortm.wossystems.systems.interactions.model.InteractionKey
import me.hektortm.wossystems.systems.loottables.model.LoottableItemType
import me.hektortm.wossystems.systems.quests.QuestHooks
import me.hektortm.wossystems.systems.quests.QuestPlaces
import org.bukkit.Location
import org.bukkit.OfflinePlayer
import org.bukkit.command.CommandSender
import org.bukkit.entity.Player
import org.bukkit.plugin.java.JavaPlugin

/** Rolls a loot table for a player and gives what was drawn. */
class LoottableManager(private val hub: DAOHub) {
    private val plugin: WoSSystems = JavaPlugin.getPlugin(WoSSystems::class.java)
    private val actionHandler: ActionHandler = plugin.actionHandler

    /** Whether no loot table has this id. */
    fun unknown(id: String?): Boolean = hub.loottablesDAO.getLoottable(id) == null

    /**
     * Draws one item of the table and gives it to the (online) player. [key] is the block / NPC the
     * roll runs at (an interaction's `loottable trigger @p <id>`): a drop lands there; without one,
     * at the player's feet.
     */
    fun triggerLoottable(player: OfflinePlayer, source: CommandSender?, id: String, key: InteractionKey? = null) {
        val lt = hub.loottablesDAO.getLoottable(id)!!
        val item = lt.getRandom()
        QuestHooks.report(player.uniqueId, "loottable", "opened", mapOf("loottable" to id))
        val value = item.value
        val p = player as Player
        when (item.type) {
            LoottableItemType.DIALOG -> hub.dialogDAO.showDialog(value!!, source, p)
            LoottableItemType.CITEM -> plugin.citemManager.giveCitem(source, p, value, item.parameter)
            LoottableItemType.GUI -> plugin.guiManager.openGUI(p, value)
            LoottableItemType.INTERACTION -> plugin.interactionManager.triggerInteraction(value, p, null)
            LoottableItemType.COMMAND -> actionHandler.executeActions(p, listOfNotNull(value), ActionHandler.SourceType.LOOTTABLE, id, null)
            LoottableItemType.MESSAGE -> actionHandler.executeActions(p, listOf("send_message " + value.orEmpty()), ActionHandler.SourceType.LOOTTABLE, id, null)
            LoottableItemType.DROP -> drop(p, source, value, item.parameter, dropSpot(p, key))
        }
    }

    /** Drops the custom item on the ground; only [p] can pick it up. */
    private fun drop(p: Player, source: CommandSender?, citemId: String?, amount: Int, at: Location) {
        val stack = plugin.citemManager.personalize(hub.citemDAO.getCitem(citemId), p)
        if (stack == null) {
            Utils.error(source ?: p, "loottables", "error.item", "%id%", citemId.orEmpty())
            return
        }
        stack.amount = amount.coerceAtLeast(1)
        val spot = if (at.world == null) p.location else at
        spot.world.dropItem(spot, stack) { drop ->
            drop.owner = p.uniqueId
            drop.setCanMobPickup(false)
        }
    }

    /** On top of the bound block, at the NPC's feet, or (no binding / not found) at the player's feet. */
    private fun dropSpot(p: Player, key: InteractionKey?): Location {
        val at = QuestPlaces.ofKey(key?.key) ?: return p.location
        return if (key!!.key.startsWith("block:")) at.add(0.5, 1.0, 0.5) else at
    }
}
