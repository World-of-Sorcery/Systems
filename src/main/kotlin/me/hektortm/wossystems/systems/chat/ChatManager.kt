package me.hektortm.wossystems.systems.chat

import io.papermc.paper.dialog.Dialog
import io.papermc.paper.registry.data.dialog.ActionButton
import io.papermc.paper.registry.data.dialog.DialogBase
import io.papermc.paper.registry.data.dialog.body.DialogBody
import io.papermc.paper.registry.data.dialog.type.DialogType
import me.hektortm.wosCore.Utils
import me.hektortm.wosCore.presence.PlayerRank
import me.hektortm.wossystems.database.DAOHub
import me.hektortm.wossystems.placeholder.PlaceholderResolver
import me.hektortm.wossystems.systems.cosmetic.model.CosmeticType
import me.hektortm.wossystems.systems.profiles.ProfileDialogs
import net.kyori.adventure.text.Component
import net.kyori.adventure.text.TextReplacementConfig
import net.kyori.adventure.text.event.ClickCallback
import net.kyori.adventure.text.event.ClickEvent
import net.kyori.adventure.text.event.HoverEvent
import net.kyori.adventure.text.format.NamedTextColor
import net.kyori.adventure.text.format.TextDecoration
import org.bukkit.Bukkit
import org.bukkit.Material
import org.bukkit.entity.Player
import org.bukkit.inventory.ItemStack
import java.util.regex.Pattern

/**
 * Global chat. There are no channels any more: every message goes to every
 * viewer of the chat event, rendered as `[badge] [prefix] name: message`, the prefix being the
 * sender's LuckPerms prefix and the name their nickname when they have one.
 *
 * - Clicking the sender's name opens their profile ([ProfileDialogs]).
 * - `[item]` in a message is replaced by the sender's held item;
 *   clicking it opens a dialog showing a snapshot of that item.
 */
class ChatManager(
    private val hub: DAOHub,
    private val nickManager: NicknameManager,
    private val placeholderResolver: PlaceholderResolver,
    private val profileDialogs: ProfileDialogs,
) {

    /**
     * Builds the full chat line for a message. Rendered once per message
     * (viewer-unaware), so the item snapshot and click events are shared by all viewers.
     */
    fun render(sender: Player, message: Component): Component {
        var line = Component.empty()
        val badge = badgeComponent(sender)
        if (badge != null) line = line.append(badge).append(Component.space())
        return line
            .append(nameComponent(sender))
            .append(Component.text(": ", NamedTextColor.GRAY))
            .append(withItem(sender, message).colorIfAbsent(NamedTextColor.WHITE))
    }

    /** The name the sender is shown under in chat (nickname if set). */
    fun displayName(player: Player): String = nickManager.getNickname(player)?.replace("_", " ") ?: player.name

    // ── Components ───────────────────────────────────────────────────────

    private fun badgeComponent(sender: Player): Component? {
        val badgeId = hub.cosmeticsDAO.getCurrentCosmeticId(sender, CosmeticType.BADGE) ?: return null
        val badge = Utils.parseColorCodes(placeholderResolver.resolvePlaceholders(hub.cosmeticsDAO.getCurrentCosmetic(sender, CosmeticType.BADGE), sender))
        val description = hub.cosmeticsDAO.getCosmeticDescription(CosmeticType.BADGE, badgeId)
        return if (description == null) badge else badge.hoverEvent(HoverEvent.showText(Utils.parseColorCodes(description)))
    }

    /** `[prefix ]name` — hover hints at the click, click opens the player dialog. */
    private fun nameComponent(sender: Player): Component {
        val name = displayName(sender)
        val shown = Utils.parseColorCodes(withPrefix(sender, name))
        val target = sender.uniqueId
        return shown
            .hoverEvent(
                HoverEvent.showText(
                    Component.text(sender.name, NamedTextColor.GRAY)
                        .append(Component.newline())
                        .append(Component.text("Click to view profile", NamedTextColor.AQUA)),
                ),
            )
            .clickEvent(
                ClickEvent.callback({ viewer ->
                    if (viewer !is Player) return@callback
                    val targetPlayer = Bukkit.getPlayer(target)
                    if (targetPlayer == null) {
                        viewer.sendMessage(Component.text("$name is no longer online.", NamedTextColor.GRAY))
                        return@callback
                    }
                    profileDialogs.open(viewer, targetPlayer)
                }, ClickCallback.Options.builder().uses(ClickCallback.UNLIMITED_USES).build()),
            )
    }

    /** Replaces every `[item]` in the message with the sender's held item. */
    private fun withItem(sender: Player, message: Component): Component {
        val held = sender.inventory.itemInMainHand
        if (held.type == Material.AIR) return message // nothing to show — leave "[item]" as typed

        // Snapshot now: the dialog must show the item as it was when the message was sent.
        val snapshot = held.clone()
        val itemName = snapshot.effectiveName()
        val dialog = itemDialog(sender, snapshot, itemName)

        val itemComponent = Component.text("[", NamedTextColor.GRAY)
            .append(itemName)
            .append(Component.text("]", NamedTextColor.GRAY))
            .hoverEvent(snapshot.asHoverEvent())
            .clickEvent(ClickEvent.showDialog(dialog))

        return message.replaceText(TextReplacementConfig.builder().match(ITEM_TOKEN).replacement(itemComponent).build())
    }

    private fun itemDialog(sender: Player, item: ItemStack, itemName: Component): Dialog {
        val title = Component.text(displayName(sender) + "'s Item")
        return Dialog.create { factory ->
            factory.empty()
                .base(
                    DialogBase.builder(title)
                        .canCloseWithEscape(true)
                        // No item description: that always sits to the right of the item.
                        // A separate text body stacks the name centred underneath instead.
                        .body(
                            listOf(
                                DialogBody.item(item).showTooltip(true).showDecorations(true).build(),
                                DialogBody.plainMessage(itemName.decoration(TextDecoration.ITALIC, false)),
                            ),
                        )
                        .build(),
                )
                .type(DialogType.notice(ActionButton.builder(Component.text("Close")).build()))
        }
    }

    companion object {
        private val ITEM_TOKEN: Pattern = Pattern.compile("[item]", Pattern.LITERAL)

        /** `name` after the player's LuckPerms prefix and a space; just `name` without a prefix. */
        @JvmStatic
        fun withPrefix(player: Player, name: String): String {
            val prefix = PlayerRank.of(player).prefix()
            return if (prefix.isEmpty()) name else "$prefix $name"
        }
    }
}
