package me.hektortm.wossystems.systems.cscreens

import io.papermc.paper.dialog.DialogResponseView
import me.hektortm.wosCore.Utils
import me.hektortm.wossystems.WoSSystems
import me.hektortm.wossystems.action.ActionHandler
import me.hektortm.wossystems.condition.ConditionType
import me.hektortm.wossystems.database.DAOHub
import me.hektortm.wossystems.placeholder.Maths
import me.hektortm.wossystems.systems.cscreens.model.Cscreen
import me.hektortm.wossystems.systems.debug.DebugFormat
import me.hektortm.wossystems.systems.quests.QuestHooks
import org.bukkit.Bukkit
import org.bukkit.entity.Player
import org.bukkit.plugin.java.JavaPlugin

/** Opens and closes custom screens for players and runs what their buttons do. */
class CscreenManager(private val hub: DAOHub) {

    private val plugin: WoSSystems = JavaPlugin.getPlugin(WoSSystems::class.java)
    private val builder = CscreenBuilder(hub, this)

    /** Shows the screen to the player; false if there is no screen with that id. */
    fun open(player: Player, id: String): Boolean {
        val screen = hub.cscreenDAO.getCscreen(id) ?: return false
        onMainThread {
            if (!player.isOnline) return@onMainThread
            try {
                player.showDialog(builder.build(screen, player))
                QuestHooks.report(player, "cscreen", "opened", mapOf("cscreen" to id))
            } catch (e: Exception) {
                // The server checks a dialog as a whole when it is created (e.g. a text wider than allowed).
                plugin.logger.warning("[Cscreens] " + id + " could not be shown to " + player.name + ": " + e)
            }
        }
        return true
    }

    /** Closes whatever screen the player has open. */
    fun close(player: Player) {
        onMainThread { player.closeDialog() }
    }

    /**
     * A click on a button with a command list: the commands run for the player
     * with the inputs' values available as `{input.<key>}`. Then the
     * button may open this screen again (built anew) or another screen.
     * First the button's conditions to click are checked, with the values: if
     * they fail, nothing runs and the player gets the button's message.
     */
    internal fun clicked(
        player: Player,
        screen: Cscreen,
        button: Cscreen.Element<CscreenSettings.Button>,
        inputs: List<CscreenBuilder.ShownInput>,
        response: DialogResponseView,
    ) {
        val values = values(inputs, response)
        onMainThread {
            if (!player.isOnline) return@onMainThread
            if (!mayClick(player, screen, button, values)) return@onMainThread
            buttonClicked(player, screen, button.id)
            plugin.actionHandler.executeActions(
                player, button.settings.commands, ActionHandler.SourceType.CSCREEN, screen.id, null,
                "button " + button.id, values,
            )
            if (values.isNotEmpty()) plugin.debugMode.tell(player, DebugFormat.note("inputs: $values"))
            then(player, screen, button)
        }
    }

    /**
     * Tells quests waiting for this button. Only buttons the server hears of
     * count: a link or copy button is handled by the client alone.
     */
    internal fun buttonClicked(player: Player, screen: Cscreen, buttonId: Int) {
        QuestHooks.report(player, "cscreen", "button_clicked", mapOf("cscreen" to screen.id, "button" to buttonId.toString()))
    }

    /** Whether the button's conditions to click pass with the values entered; if not, the player is told. */
    private fun mayClick(player: Player, screen: Cscreen, button: Cscreen.Element<CscreenSettings.Button>, values: Map<String, String>): Boolean {
        val conditions = hub.conditionDAO.getConditions(ConditionType.CSCREEN_CLICK, screen.id + ":button:" + button.id)
        if (conditions.isEmpty()) return true
        val debugging = plugin.debugMode.isOn(player)
        var met = 0
        for (c in conditions) {
            val ok = plugin.conditionHandler.evaluate(player, c, null, values)
            if (ok) met++
            if (debugging) {
                val shown = plugin.conditionHandler.filled(player, c, null, values)
                player.sendMessage(DebugFormat.condition(shown.name, shown.value, shown.parameter, ok, plugin.conditionHandler.actual(player, c, null, values)))
            }
        }
        if (CscreenRules.shows(button.settings.clickMatchtype, conditions.size, met)) return true

        plugin.debugMode.tell(player, DebugFormat.note("button " + button.id + ": conditions to click not met, nothing runs"))
        val refused = button.settings.refused
        if (refused.isBlank()) {
            Utils.error(player, "cscreens", "refused")
        } else {
            val text = Maths.fill(CscreenRules.fillInputs(plugin.placeholderResolver.resolvePlaceholders(refused, player), values))
            player.sendMessage(Utils.parseColorCodeString(text))
        }
        return false
    }

    /** What follows a button's commands: this screen again, another screen, or nothing (the screen's after-action). */
    private fun then(player: Player, screen: Cscreen, button: Cscreen.Element<CscreenSettings.Button>) {
        val s = button.settings
        val next = when (s.then) {
            "reopen" -> screen.id
            "open" -> plugin.placeholderResolver.resolvePlaceholders(s.thenScreen, player)
            else -> null
        }
        if (next == null || !player.isOnline) return
        if (!open(player, next)) {
            plugin.logger.warning("[Cscreens] " + screen.id + ": button " + button.id + " opens the screen '" + next + "' afterwards, which does not exist")
        }
    }

    private fun onMainThread(task: () -> Unit) {
        if (Bukkit.isPrimaryThread()) task() else Bukkit.getScheduler().runTask(plugin, Runnable { task() })
    }

    internal companion object {
        /** What the player typed and picked, by input key, cleaned for use in commands. */
        fun values(inputs: List<CscreenBuilder.ShownInput>, response: DialogResponseView): Map<String, String> {
            val out = LinkedHashMap<String, String>()
            for (input in inputs) {
                val s = input.settings
                val value = when (s.kind) {
                    "boolean" -> if (response.getBoolean(input.key) == true) s.onTrue else s.onFalse
                    "number" -> CscreenRules.number(response.getFloat(input.key) ?: s.initialNumber)
                    else -> response.getText(input.key)
                }
                out[input.key] = CscreenRules.clean(value)
            }
            return out
        }
    }
}
