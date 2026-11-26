package me.hektortm.wossystems.systems.bugs

import io.papermc.paper.dialog.Dialog
import io.papermc.paper.dialog.DialogResponseView
import io.papermc.paper.registry.data.dialog.ActionButton
import io.papermc.paper.registry.data.dialog.DialogBase
import io.papermc.paper.registry.data.dialog.action.DialogAction
import io.papermc.paper.registry.data.dialog.body.DialogBody
import io.papermc.paper.registry.data.dialog.input.DialogInput
import io.papermc.paper.registry.data.dialog.input.SingleOptionDialogInput
import io.papermc.paper.registry.data.dialog.input.TextDialogInput
import io.papermc.paper.registry.data.dialog.type.DialogType
import me.hektortm.wosCore.Utils
import me.hektortm.wossystems.WoSSystems
import net.kyori.adventure.text.Component
import net.kyori.adventure.text.event.ClickCallback
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer
import org.bukkit.Bukkit
import org.bukkit.Location
import org.bukkit.command.Command
import org.bukkit.command.CommandExecutor
import org.bukkit.command.CommandSender
import org.bukkit.entity.Player
import java.util.Locale
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

/**
 * /bug: files a bug report from the game on a dialog screen: a title, what
 * happened and how to make it happen again in the player's own words, plus
 * how bad and how often (dropdowns). Players aren't asked which system it's
 * in: they can't know, staff sort that in the portal. Send checks the
 * answers: anything missing reopens the dialog with the problems listed and
 * the answers kept. The player's location is added, and the report goes to
 * wos-api, which lists it in the portal and posts it to Discord. Texts: lang
 * file "bugs".
 */
@Suppress("UnstableApiUsage") // Paper's dialog API
class BugCommand(private val plugin: WoSSystems) : CommandExecutor {

    private val lastSent: MutableMap<UUID, Long> = ConcurrentHashMap()

    override fun onCommand(sender: CommandSender, command: Command, label: String, args: Array<String>): Boolean {
        if (sender !is Player) {
            sender.sendMessage("Only players can report bugs in game (staff: use the portal).")
            return true
        }
        if (onCooldown(sender)) {
            msg(sender, "cooldown")
            return true
        }
        sender.showDialog(dialog(sender, BugReportForm(), listOf()))
        return true
    }

    private fun onCooldown(player: Player): Boolean {
        val last = lastSent[player.uniqueId]
        return last != null && System.currentTimeMillis() - last < COOLDOWN_MS
    }

    // ── the dialog ──────────────────────────────────────────────────────────────

    /** The form, filled with `form`'s answers and, after a failed send, what's missing. */
    private fun dialog(player: Player, form: BugReportForm, problems: List<String>): Dialog {
        val body = ArrayList<DialogBody>()
        body.add(DialogBody.plainMessage(text(lang("dialog.intro")), 300))
        if (problems.isNotEmpty()) {
            body.add(DialogBody.plainMessage(text(lang("dialog.problems").replace("%problems%", problems.joinToString(", "))), 300))
        }
        val inputs: List<DialogInput> = listOf(
            textField("title", "field.title", form.title, BugReportForm.MAX_TITLE, false),
            textField("what", "field.what", form.what, BugReportForm.MAX_TEXT, true),
            textField("steps", "field.steps", form.steps, BugReportForm.MAX_TEXT, true),
            dropdown(
                "severity", "field.severity", BugReportForm.SEVERITIES.keys.toList(),
                BugReportForm.SEVERITIES.values.toList(), form.severity,
            ),
            dropdown(
                "frequency", "field.frequency", BugReportForm.FREQUENCIES.keys.toList(),
                BugReportForm.FREQUENCIES.values.toList(), form.frequency,
            ),
        )

        val send = ActionButton.builder(text(lang("button.send")))
            .action(DialogAction.customClick({ response, _ -> submit(player, response) }, ONCE))
            .build()
        val cancel = ActionButton.builder(text(lang("button.cancel"))).build() // no action: closes

        return Dialog.create { factory ->
            factory.empty()
                .base(
                    DialogBase.builder(text(lang("dialog.title")))
                        .canCloseWithEscape(true)
                        .body(body)
                        .inputs(inputs)
                        .build(),
                )
                .type(DialogType.confirmation(send, cancel))
        }
    }

    /** A dropdown whose first entry is "pick one" (id [NONE]); `current` is preselected. */
    private fun dropdown(key: String, labelKey: String, ids: List<String>, labels: List<String>, current: String): SingleOptionDialogInput {
        val entries = ArrayList<SingleOptionDialogInput.OptionEntry>()
        entries.add(SingleOptionDialogInput.OptionEntry.create(NONE, text(lang("option.pick")), !ids.contains(current)))
        for (i in ids.indices) {
            entries.add(SingleOptionDialogInput.OptionEntry.create(optionId(ids[i]), Component.text(labels[i]), ids[i] == current))
        }
        return DialogInput.singleOption(key, text(lang(labelKey)), entries).width(300).build()
    }

    private fun textField(key: String, labelKey: String, current: String, maxLength: Int, multiline: Boolean): TextDialogInput {
        val b = DialogInput.text(key, text(lang(labelKey))).initial(current).maxLength(maxLength).width(300)
        if (multiline) b.multiline(TextDialogInput.MultilineOptions.create(4, null))
        return b.build()
    }

    // ── sending ─────────────────────────────────────────────────────────────────

    private fun submit(player: Player, response: DialogResponseView) {
        val form = BugReportForm()
        form.title = response.getText("title") ?: ""
        form.what = response.getText("what") ?: ""
        form.steps = response.getText("steps") ?: ""
        form.severity = fromOptionId(BugReportForm.SEVERITIES.keys.toList(), response.getText("severity"))
        form.frequency = fromOptionId(BugReportForm.FREQUENCIES.keys.toList(), response.getText("frequency"))

        val problems = form.problems()
        if (problems.isNotEmpty()) {
            player.showDialog(dialog(player, form, problems)) // again, answers kept
            return
        }
        if (onCooldown(player)) {
            msg(player, "cooldown")
            return
        }
        lastSent[player.uniqueId] = System.currentTimeMillis()

        val body = form.body(location(player.location))
        body["player_uuid"] = player.uniqueId.toString()
        body["player_name"] = player.name
        msg(player, "sending")
        Bukkit.getScheduler().runTaskAsynchronously(plugin, Runnable {
            val id: String
            try {
                val created = plugin.core.api.send("POST", "/v1/server/bugs", body)
                id = created.asJsonObject.get("id").asString
            } catch (e: Exception) {
                plugin.logger.warning("[Bugs] report from " + player.name + " not sent: " + e.message)
                lastSent.remove(player.uniqueId) // let them try again right away
                Bukkit.getScheduler().runTask(plugin, Runnable { msg(player, "failed") })
                return@Runnable
            }
            Bukkit.getScheduler().runTask(plugin, Runnable { player.sendMessage(text(lang("sent").replace("%id%", id))) })
        })
    }

    // ── texts ───────────────────────────────────────────────────────────────────

    private fun msg(player: Player, key: String) {
        player.sendMessage(text(lang(key)))
    }

    private fun lang(key: String): String = plugin.langManager.getMessage("bugs", key)

    companion object {
        private const val COOLDOWN_MS = 60 * 1000L
        private const val NONE = "none" // the "pick one" entry of a dropdown

        private val ONCE: ClickCallback.Options = ClickCallback.Options.builder().uses(1).build()

        /** Option ids must be simple: "GUIs" → "guis", "Time & events" → "time_events". */
        @JvmStatic
        fun optionId(value: String): String =
            value.lowercase(Locale.ROOT).replace(Regex("[^a-z0-9]+"), "_").replace(Regex("^_|_\$"), "")

        /** The option's value for a picked id ("" for "pick one" or an unknown id). */
        @JvmStatic
        fun fromOptionId(values: List<String>, id: String?): String {
            if (id == null) return ""
            return values.firstOrNull { optionId(it) == id } ?: ""
        }

        @JvmStatic
        fun location(l: Location): String {
            val world = l.world ?: return ""
            return String.format("%s %d %d %d", world.name, l.blockX, l.blockY, l.blockZ)
        }

        private fun text(message: String): Component =
            LegacyComponentSerializer.legacySection().deserialize(Utils.parseColorCodeString(message))
    }
}
