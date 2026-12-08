package me.hektortm.wossystems.systems.loottables

import me.hektortm.wossystems.WoSSystems
import me.hektortm.wossystems.action.ActionHandler
import me.hektortm.wossystems.database.DAOHub
import me.hektortm.wossystems.systems.loottables.model.LoottableItemType
import me.hektortm.wossystems.systems.quests.QuestHooks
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

    /** Draws one item of the table and gives it to the (online) player. */
    fun triggerLoottable(player: OfflinePlayer, source: CommandSender?, id: String) {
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
        }
    }
}
