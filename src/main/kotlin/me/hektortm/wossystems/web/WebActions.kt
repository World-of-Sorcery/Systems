package me.hektortm.wossystems.web

import me.hektortm.wossystems.WoSSystems
import me.hektortm.wossystems.database.DAOHub
import me.hektortm.wossystems.systems.quests.QuestEngine
import org.bukkit.Bukkit
import org.bukkit.entity.Player
import java.util.UUID

/**
 * What the AdminPortal's "do it in game" buttons do: give a custom item, open
 * a GUI, run an interaction, show a dialog, roll a loot table or start a quest,
 * for the portal user's own (online) player. Called on the main thread by
 * [WebhookServer]'s /api/action.
 */
class WebActions(private val plugin: WoSSystems, private val hub: DAOHub) {

    /** The HTTP status for the portal, a machine-readable code and a message to show. */
    @JvmRecord
    data class Result(val status: Int, val code: String, val message: String) {
        companion object {
            @JvmStatic
            fun ok(message: String): Result = Result(200, "ok", message)

            @JvmStatic
            fun notFound(what: String, id: String): Result = Result(404, "not_found", "No $what '$id'")
        }
    }

    fun run(action: String, id: String, amount: Int, playerUuid: UUID): Result {
        val player = Bukkit.getPlayer(playerUuid) ?: return Result(409, "player_offline", "You are not online on the server")

        return when (action) {
            "citem" -> giveCitem(player, id, amount)
            "gui" -> openGui(player, id)
            "interaction" -> runInteraction(player, id)
            "dialog" -> showDialog(player, id)
            "loottable" -> rollLoottable(player, id)
            "quest" -> startQuest(player, id)
            "cscreen" -> openCscreen(player, id)
            else -> Result(400, "unknown_action", "Unknown action '$action'")
        }
    }

    private fun giveCitem(player: Player, id: String, amount: Int): Result {
        if (hub.citemDAO.getCitem(id) == null) return Result.notFound("custom item", id)
        plugin.citemManager.giveCitem(Bukkit.getConsoleSender(), player, id, amount)
        return Result.ok("Gave you $amount× $id")
    }

    private fun openGui(player: Player, id: String): Result {
        if (hub.guiDAO.getGUIbyId(id) == null) return Result.notFound("GUI", id)
        plugin.guiManager.openGUI(player, id)
        return Result.ok("Opened GUI $id")
    }

    private fun runInteraction(player: Player, id: String): Result {
        if (hub.interactionDAO.getInteractionByID(id) == null) return Result.notFound("interaction", id)
        plugin.interactionManager.triggerInteraction(id, player, null)
        return Result.ok("Ran interaction $id")
    }

    private fun showDialog(player: Player, id: String): Result {
        if (java.lang.Boolean.TRUE == plugin.dialogueApi.isInDialogue(player)) {
            return Result(409, "busy", "You are already in a dialog")
        }
        if (!hub.dialogDAO.exists(id)) return Result.notFound("dialog", id)
        if (!hub.dialogDAO.showDialog(id, null, player)) return Result(409, "empty", "Dialog $id has no pages")
        return Result.ok("Showing dialog $id")
    }

    private fun rollLoottable(player: Player, id: String): Result {
        if (hub.loottablesDAO.getLoottable(id) == null) return Result.notFound("loot table", id)
        plugin.lootTableManager.triggerLoottable(player, Bukkit.getConsoleSender(), id)
        return Result.ok("Rolled loot table $id")
    }

    private fun openCscreen(player: Player, id: String): Result {
        if (!plugin.cscreenManager.open(player, id)) return Result.notFound("custom screen", id)
        return Result.ok("Opened screen $id")
    }

    private fun startQuest(player: Player, id: String): Result {
        val result = plugin.questEngine!!.start(player, id, null)
        if (result == QuestEngine.Start.UNKNOWN) return Result.notFound("published quest", id)
        if (result != QuestEngine.Start.STARTED) {
            return Result(409, "not_started", "Quest " + id + " was not started: " + result.name.lowercase())
        }
        return Result.ok("Started quest $id")
    }
}
