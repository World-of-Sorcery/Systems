package me.hektortm.wossystems.systems.cscreens

import io.papermc.paper.dialog.Dialog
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
import me.hektortm.wossystems.condition.ConditionType
import me.hektortm.wossystems.database.DAOHub
import me.hektortm.wossystems.systems.cscreens.model.Cscreen
import me.hektortm.wossystems.systems.debug.DebugFormat
import net.kyori.adventure.text.Component
import net.kyori.adventure.text.event.ClickCallback
import net.kyori.adventure.text.event.ClickEvent
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer
import org.bukkit.Material
import org.bukkit.entity.Player
import org.bukkit.inventory.ItemStack
import java.time.Duration
import org.bukkit.plugin.java.JavaPlugin

/**
 * Turns a custom screen into one of Minecraft's dialogs for one player: the
 * elements whose conditions the player meets, with the placeholders filled in
 * for them. An element the server can't build (an unknown material, an input
 * without a usable key …) is left out with a warning in the server log; the
 * rest of the screen still shows.
 */
internal class CscreenBuilder(private val hub: DAOHub, private val manager: CscreenManager) {

    /** An input that is on the screen, for reading its value out of a click. */
    @JvmRecord
    data class ShownInput(val key: String, val settings: CscreenSettings.Input)

    private val plugin: WoSSystems = JavaPlugin.getPlugin(WoSSystems::class.java)

    fun build(screen: Cscreen, player: Player): Dialog {
        val debug: MutableList<String>? = if (plugin.debugMode.isOn(player)) ArrayList() else null
        debug?.add(DebugFormat.header("cscreen", screen.id, screen.type))

        val body = passing(screen, "body", screen.body, player, debug)
            .mapNotNull { e -> attempt(screen, "body", e.id) { body(e.settings, player) } }

        val shown = ArrayList<ShownInput>()
        val inputs = ArrayList<DialogInput>()
        val keys = HashSet<String>()
        for (e in passing(screen, "input", screen.inputs, player, debug)) {
            val key = e.settings.key
            if (!CscreenRules.validKey(key) || !keys.add(key)) {
                warn(screen, "input", e.id, "its key '$key' is empty, used twice or holds something other than letters, digits and _")
                continue
            }
            val built = attempt(screen, "input", e.id) { input(e.settings, player) }
            if (built == null) {
                keys.remove(key)
                continue
            }
            inputs.add(built)
            shown.add(ShownInput(key, e.settings))
        }

        val buttons = passing(screen, "button", screen.buttons, player, debug)
        val layout = CscreenRules.layout(screen.type, buttons, buttons.map { it.settings.exit })
        val staysOpen = screen.settings.afterAction == "none"

        val main = layout.buttons.mapNotNull { e -> attempt(screen, "button", e.id) { button(screen, e, player, shown, staysOpen) } }
        val exitElement = layout.exit
        val exit = if (exitElement == null) null else attempt(screen, "button", exitElement.id) { button(screen, exitElement, player, shown, staysOpen) }

        debug?.forEach { player.sendMessage(it) }

        val base = DialogBase.builder(text(screen.title, player))
            .externalTitle(text(screen.settings.externalTitle.ifBlank { screen.title }, player))
            .canCloseWithEscape(screen.settings.canCloseWithEscape)
            .pause(false)
            .afterAction(afterAction(screen.settings.afterAction))
            .body(body)
            .inputs(inputs)
            .build()
        val type = type(screen, player, main, exit)
        return Dialog.create { factory -> factory.empty().base(base).type(type) }
    }

    // ── which elements show ─────────────────────────────────────────────────────

    /** The elements whose conditions the player meets; in debug mode the others are listed with their conditions. */
    private fun <T> passing(screen: Cscreen, kind: String, elements: List<Cscreen.Element<T>>, player: Player, debug: MutableList<String>?): List<Cscreen.Element<T>> {
        val out = ArrayList<Cscreen.Element<T>>()
        for (e in elements) {
            val conditions = hub.conditionDAO.getConditions(ConditionType.CSCREEN, screen.id + ":" + kind + ":" + e.id)
            val met = conditions.count { plugin.conditionHandler.evaluate(player, it, null) }
            if (CscreenRules.shows(e.matchtype, conditions.size, met)) {
                out.add(e)
                continue
            }
            if (debug == null) continue
            debug.add(DebugFormat.note(kind + " " + e.id + " not shown: needs " + if ("one".equals(e.matchtype, ignoreCase = true)) "one of these" else "all of these"))
            for (c in conditions) {
                debug.add(
                    DebugFormat.condition(
                        c.name, c.value, c.parameter,
                        plugin.conditionHandler.evaluate(player, c, null), plugin.conditionHandler.actual(player, c, null),
                    ),
                )
            }
        }
        return out
    }

    // ── the screen's type ───────────────────────────────────────────────────────

    private fun type(screen: Cscreen, player: Player, main: List<ActionButton>, exit: ActionButton?): DialogType {
        val s = screen.settings
        return when (screen.type) {
            "confirmation" -> {
                val yes = main.getOrNull(0) ?: plain(lang("button.yes"), screen, player)
                val no = main.getOrNull(1) ?: plain(lang("button.no"), screen, player)
                DialogType.confirmation(yes, no)
            }
            "links" -> DialogType.serverLinks(exit, s.columns, s.buttonWidth)
            "list" -> buttons(screenButtons(screen, player), exit, s.columns) // a button screen whose buttons open the listed screens
            "buttons" -> buttons(main, exit, s.columns)
            else -> if (main.isEmpty()) DialogType.notice() else DialogType.notice(main[0])
        }
    }

    /** One button per listed screen that exists, labelled with that screen's short title. */
    private fun screenButtons(screen: Cscreen, player: Player): List<ActionButton> {
        val out = ArrayList<ActionButton>()
        for (id in screen.settings.screens) {
            val target = hub.cscreenDAO.getCscreen(id)
            if (target == null) {
                plugin.logger.warning("[Cscreens] " + screen.id + " lists the screen '" + id + "', which does not exist")
                continue
            }
            val label = target.settings.externalTitle.ifBlank { target.title }
            out.add(
                ActionButton.builder(text(label.ifBlank { id }, player))
                    .width(screen.settings.buttonWidth)
                    .action(DialogAction.customClick({ _, _ -> manager.open(player, id) }, options(false)))
                    .build(),
            )
        }
        return out
    }

    // ── elements ────────────────────────────────────────────────────────────────

    private fun body(s: CscreenSettings.Body, player: Player): DialogBody {
        if (!s.item) return DialogBody.plainMessage(text(s.text, player), s.width)

        val stack: ItemStack
        if (s.citem) {
            val citem = hub.citemDAO.getCitem(s.citemId) ?: throw IllegalArgumentException("no custom item '" + s.citemId + "'")
            stack = plugin.citemManager.personalize(citem.clone(), player)
        } else {
            val material = Material.matchMaterial(s.material)
            if (material == null || !material.isItem || material.isAir) throw IllegalArgumentException("no item '" + s.material + "'")
            stack = ItemStack(material)
        }
        stack.amount = minOf(s.amount, maxOf(1, stack.maxStackSize))
        val item = DialogBody.item(stack)
            .showDecorations(s.showDecorations).showTooltip(s.showTooltip).width(s.width).height(s.height)
        if (s.description.isNotBlank()) item.description(DialogBody.plainMessage(text(s.description, player)))
        return item.build()
    }

    private fun input(s: CscreenSettings.Input, player: Player): DialogInput {
        val label = text(s.label, player)
        return when (s.kind) {
            "boolean" -> DialogInput.bool(s.key, label).initial(s.initialOn).onTrue(s.onTrue).onFalse(s.onFalse).build()
            "option" -> {
                require(s.options.isNotEmpty()) { "it has no options" }
                val entries = s.options.map { SingleOptionDialogInput.OptionEntry.create(it.id, text(it.label, player), it.initial) }
                DialogInput.singleOption(s.key, label, entries).width(s.width).labelVisible(s.labelVisible).build()
            }
            "number" -> {
                val range = DialogInput.numberRange(s.key, label, s.start, s.end)
                    .width(s.width).labelFormat(s.labelFormat).initial(s.initialNumber)
                if (s.step > 0) range.step(s.step)
                range.build()
            }
            else -> {
                var initial = plugin.placeholderResolver.resolvePlaceholders(s.initial, player)!!
                if (initial.length > s.maxLength) initial = initial.substring(0, s.maxLength)
                val field = DialogInput.text(s.key, label)
                    .width(s.width).labelVisible(s.labelVisible).initial(initial).maxLength(s.maxLength)
                if (s.multiline) field.multiline(TextDialogInput.MultilineOptions.create(s.maxLines, s.height))
                field.build()
            }
        }
    }

    private fun button(
        screen: Cscreen,
        element: Cscreen.Element<CscreenSettings.Button>,
        player: Player,
        inputs: List<ShownInput>,
        staysOpen: Boolean,
    ): ActionButton {
        val s = element.settings
        val button = ActionButton.builder(text(s.label.ifBlank { lang("button.ok") }, player)).width(s.width)
        if (s.tooltip.isNotBlank()) button.tooltip(text(s.tooltip, player))

        val target = plugin.placeholderResolver.resolvePlaceholders(s.target, player)!!
        when (s.action) {
            "screen" -> button.action(
                DialogAction.customClick({ _, _ ->
                    manager.buttonClicked(player, screen, element.id)
                    manager.open(player, target)
                }, options(staysOpen)),
            )
            "url" -> {
                require(target.startsWith("https://") || target.startsWith("http://")) { "'$target' is not a web address (https://…)" }
                button.action(DialogAction.staticAction(ClickEvent.openUrl(target)))
            }
            "copy" -> button.action(DialogAction.staticAction(ClickEvent.copyToClipboard(target)))
            "close" -> closing(button, screen, player, element.id)
            else -> button.action(
                DialogAction.customClick({ response, _ -> manager.clicked(player, screen, element, inputs, response) }, options(staysOpen)),
            )
        }
        return button.build()
    }

    /** A button that only closes the screen. */
    private fun plain(label: String, screen: Cscreen, player: Player): ActionButton =
        closing(ActionButton.builder(LegacyComponentSerializer.legacySection().deserialize(Utils.parseColorCodeString(label))), screen, player, null).build()

    /**
     * Makes the button close the screen. A button without an action closes it
     * only when the screen's after-action is "close"; on a screen that stays
     * open (or waits) the server has to close it. A button of the screen's own
     * (`buttonId` given) always tells the server, so quests hear of it.
     */
    private fun closing(button: ActionButton.Builder, screen: Cscreen, player: Player, buttonId: Int?): ActionButton.Builder {
        val closesItself = screen.settings.afterAction == "close"
        if (closesItself && buttonId == null) return button
        button.action(
            DialogAction.customClick({ _, _ ->
                if (buttonId != null) manager.buttonClicked(player, screen, buttonId)
                if (!closesItself) manager.close(player)
            }, options(true)),
        )
        return button
    }

    // ── helpers ─────────────────────────────────────────────────────────────────

    /** The built element, or null (with a warning) if the server refuses it. */
    private fun <T> attempt(screen: Cscreen, kind: String, id: Int, build: () -> T): T? =
        try {
            build()
        } catch (e: Exception) {
            warn(screen, kind, id, e.message ?: e.toString())
            null
        }

    private fun warn(screen: Cscreen, kind: String, id: Int, why: String) {
        plugin.logger.warning("[Cscreens] " + screen.id + ": " + kind + " " + id + " left out: " + why)
    }

    /** A text of the screen: placeholders filled in for the player, colour codes applied. */
    private fun text(raw: String?, player: Player): Component {
        val resolved = plugin.placeholderResolver.resolvePlaceholders(raw ?: "", player)
        return LegacyComponentSerializer.legacySection().deserialize(Utils.parseColorCodeString(resolved))
    }

    private fun lang(key: String): String = plugin.langManager.getMessage("cscreens", key)

    private companion object {
        /** How long after opening a screen its buttons still work. */
        val CLICK_LIFETIME: Duration = Duration.ofHours(1)

        /** A screen of buttons; Minecraft needs at least one, so without any it is a notice with the exit button. */
        fun buttons(buttons: List<ActionButton>, exit: ActionButton?, columns: Int): DialogType {
            if (buttons.isEmpty()) return if (exit == null) DialogType.notice() else DialogType.notice(exit)
            return DialogType.multiAction(buttons).exitAction(exit).columns(columns).build()
        }

        /** A click works once; on a screen that stays open after a click, every time. */
        fun options(repeat: Boolean): ClickCallback.Options =
            ClickCallback.Options.builder().uses(if (repeat) ClickCallback.UNLIMITED_USES else 1).lifetime(CLICK_LIFETIME).build()

        fun afterAction(name: String): DialogBase.DialogAfterAction =
            when (name) {
                "none" -> DialogBase.DialogAfterAction.NONE
                "wait_for_response" -> DialogBase.DialogAfterAction.WAIT_FOR_RESPONSE
                else -> DialogBase.DialogAfterAction.CLOSE
            }
    }
}
