package me.hektortm.wossystems.systems.cosmetic

import io.papermc.paper.dialog.Dialog
import io.papermc.paper.registry.data.dialog.ActionButton
import io.papermc.paper.registry.data.dialog.DialogBase
import io.papermc.paper.registry.data.dialog.action.DialogAction
import io.papermc.paper.registry.data.dialog.body.DialogBody
import io.papermc.paper.registry.data.dialog.type.DialogType
import me.hektortm.wosCore.Utils
import me.hektortm.wossystems.database.DAOHub
import me.hektortm.wossystems.placeholder.PlaceholderResolver
import me.hektortm.wossystems.systems.cosmetic.model.CosmeticType
import net.kyori.adventure.text.Component
import net.kyori.adventure.text.event.ClickCallback
import net.kyori.adventure.text.event.ClickEvent
import net.kyori.adventure.text.event.HoverEvent
import net.kyori.adventure.text.format.NamedTextColor
import net.kyori.adventure.text.format.TextDecoration
import org.bukkit.entity.Player
import java.util.Locale

/**
 * The cosmetic menu, as a single Paper dialog.
 *
 * The page tabs (Titles, Badges) are clickable text at the top; below them
 * a 5-wide button grid holds "None" plus the cosmetics of that type the player owns — including ones
 * granted by a permission node. Clicking a cosmetic equips it and reopens the
 * dialog on the same tab.
 *
 * @param hub the DAO hub used to access cosmetic and player data
 */
class CosmeticManager(private val hub: DAOHub, private val placeholderResolver: PlaceholderResolver) {

    private data class Tab(val type: CosmeticType, val label: String, val singular: String)

    /** Opens the menu on the first tab (Titles). */
    fun open(p: Player) {
        open(p, TABS[0].type)
    }

    /** Opens the menu on the tab for `type`. */
    fun open(p: Player, type: CosmeticType) {
        p.showDialog(menu(p, tab(type)))
    }

    private fun menu(p: Player, current: Tab): Dialog {
        val equippedId = hub.cosmeticsDAO.getCurrentCosmeticId(p, current.type)

        val cosmetics = ArrayList<ActionButton>()
        for (id in owned(p, current.type)) {
            val display = hub.cosmeticsDAO.getCosmeticDisplay(current.type, id) ?: continue // definition was deleted
            cosmetics.add(cosmeticButton(p, current, id, display, id == equippedId))
        }

        // Dialogs always draw text above the buttons, so the page tabs are clickable text
        // at the top and the button grid below holds only the cosmetics.
        val body = ArrayList<DialogBody>()
        body.add(DialogBody.plainMessage(tabBar(p, current), TAB_BAR_WIDTH))
        if (cosmetics.isEmpty()) {
            body.add(DialogBody.plainMessage(Component.text("You don't have any " + current.label.lowercase(Locale.ROOT) + " yet.", NamedTextColor.GRAY)))
        }

        val buttons = ArrayList<ActionButton>()
        if (cosmetics.isNotEmpty()) {
            buttons.add(noneButton(p, current, equippedId == null))
            buttons.addAll(cosmetics)
        }

        val close = ActionButton.builder(Component.text("Close")).build()
        val title = Component.text("Cosmetics \u203A ", NamedTextColor.GOLD).append(Component.text(current.label, NamedTextColor.YELLOW))
        return Dialog.create { factory ->
            factory.empty()
                .base(
                    DialogBase.builder(title)
                        .canCloseWithEscape(true)
                        .body(body)
                        .build(),
                )
                .type(
                    if (buttons.isEmpty()) {
                        DialogType.notice(close) // a multi-action dialog needs at least one button
                    } else {
                        DialogType.multiAction(buttons).columns(GRID_COLUMNS).exitAction(close).build()
                    },
                )
        }
    }

    /** `[▶ Titles ◀]   [Badges]` — the active page is gold, the others clickable. */
    private fun tabBar(p: Player, current: Tab): Component {
        var bar = Component.empty()
        for ((i, tab) in TABS.withIndex()) {
            if (i > 0) bar = bar.append(Component.text("     "))
            val label = tab.label.lowercase(Locale.ROOT)
            bar = if (tab == current) {
                bar.append(
                    Component.text("[ " + tab.label + " ]", NamedTextColor.YELLOW).decorate(TextDecoration.BOLD)
                        .hoverEvent(HoverEvent.showText(Component.text("You are viewing your $label", NamedTextColor.GRAY))),
                )
            } else {
                bar.append(
                    Component.text("[" + tab.label + "]", NamedTextColor.GRAY)
                        .hoverEvent(HoverEvent.showText(Component.text("Show your $label", NamedTextColor.AQUA)))
                        .clickEvent(ClickEvent.callback({ open(p, tab.type) }, CALLBACK_OPTIONS)),
                )
            }
        }
        return bar
    }

    /** Unequips the current cosmetic of this tab's type. */
    private fun noneButton(p: Player, tab: Tab, selected: Boolean): ActionButton {
        val singular = tab.singular.lowercase(Locale.ROOT)
        val label = if (selected) {
            Component.text("\u2714 ", NamedTextColor.GREEN).append(Component.text("None", NamedTextColor.GRAY))
        } else {
            Component.text("None", NamedTextColor.GRAY)
        }
        val tooltip = if (selected) {
            Component.text("No $singular equipped", NamedTextColor.RED)
        } else {
            Component.text("Click to unequip your $singular", NamedTextColor.AQUA)
        }
        return ActionButton.builder(label)
            .width(BUTTON_WIDTH)
            .tooltip(tooltip)
            .action(
                DialogAction.customClick({ _, _ ->
                    if (!selected) {
                        hub.cosmeticsDAO.unequipCosmetic(p, tab.type)
                        p.sendMessage(Component.text("You have unequipped your $singular.", NamedTextColor.GREEN))
                    }
                    open(p, tab.type)
                }, CALLBACK_OPTIONS),
            )
            .build()
    }

    /** One cosmetic: the tooltip shows the full name, description and obtained date; click to equip. */
    private fun cosmeticButton(p: Player, tab: Tab, id: String, display: String, equipped: Boolean): ActionButton {
        val name = Utils.parseColorCodes(placeholderResolver.resolvePlaceholders(display, p))
        val label = if (equipped) Component.text("\u2714 ", NamedTextColor.GREEN).append(name) else name

        // Long names get cut off on a narrow button, so the tooltip starts with the full name.
        var tooltip = name.append(Component.newline())
            .append(Utils.parseColorCodes(placeholderResolver.resolvePlaceholders(hub.cosmeticsDAO.getCosmeticDescription(tab.type, id), p)))
        val obtained = hub.cosmeticsDAO.getPlayerObtainedTime(p, id)
        if (!obtained.isNullOrEmpty()) {
            tooltip = tooltip.append(Component.newline()).append(Component.text("Obtained $obtained", NamedTextColor.GOLD))
        }
        tooltip = tooltip.append(Component.newline()).append(Component.newline()).append(
            if (equipped) Component.text("Currently equipped", NamedTextColor.RED) else Component.text("Click to equip", NamedTextColor.AQUA),
        )

        return ActionButton.builder(label)
            .width(BUTTON_WIDTH)
            .tooltip(tooltip)
            .action(
                DialogAction.customClick({ _, _ ->
                    if (!equipped) equip(p, tab, id, display)
                    open(p, tab.type)
                }, CALLBACK_OPTIONS),
            )
            .build()
    }

    private fun equip(p: Player, tab: Tab, id: String, display: String) {
        // Re-check at click time: the dialog may be stale (e.g. the cosmetic was taken since).
        if (!owned(p, tab.type).contains(id)) return
        hub.cosmeticsDAO.equipCosmetic(p, tab.type, id)
        Utils.success(p, "cosmetics", "equipped", "%type%", tab.singular, "%display%", Utils.parseColorCodeString(display))
    }

    /** Owned cosmetics of `type`, plus any the player gets through a permission node. */
    private fun owned(p: Player, type: CosmeticType): List<String> {
        val ids = LinkedHashSet(hub.cosmeticsDAO.getPlayerCosmetics(p, type))
        for ((id, node) in hub.cosmeticsDAO.getPermissionCosmetics(type)) {
            if (id != null && node.isNotBlank() && p.hasPermission(node)) ids.add(id)
        }
        return ArrayList(ids)
    }

    private companion object {
        /** Page order and labels. */
        val TABS = listOf(
            Tab(CosmeticType.TITLE, "Titles", "Title"),
            Tab(CosmeticType.BADGE, "Badges", "Badge"),
        )

        /** Cosmetic grid: buttons per row. */
        const val GRID_COLUMNS = 5
        const val BUTTON_WIDTH = 90

        /** Wide enough that the tab bar stays on one line. */
        const val TAB_BAR_WIDTH = 400

        /** Menu buttons stay clickable while the dialog is open, however often it is reopened. */
        val CALLBACK_OPTIONS: ClickCallback.Options = ClickCallback.Options.builder().uses(ClickCallback.UNLIMITED_USES).build()

        fun tab(type: CosmeticType): Tab = TABS.firstOrNull { it.type == type } ?: TABS[0]
    }
}
