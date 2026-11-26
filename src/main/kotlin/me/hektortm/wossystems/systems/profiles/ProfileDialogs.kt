package me.hektortm.wossystems.systems.profiles

import io.papermc.paper.dialog.Dialog
import io.papermc.paper.registry.data.dialog.ActionButton
import io.papermc.paper.registry.data.dialog.DialogBase
import io.papermc.paper.registry.data.dialog.action.DialogAction
import io.papermc.paper.registry.data.dialog.action.DialogActionCallback
import io.papermc.paper.registry.data.dialog.body.DialogBody
import io.papermc.paper.registry.data.dialog.input.DialogInput
import io.papermc.paper.registry.data.dialog.input.TextDialogInput
import io.papermc.paper.registry.data.dialog.type.DialogType
import me.hektortm.wosCore.Utils
import me.hektortm.wossystems.WoSSystems
import me.hektortm.wossystems.database.DAOHub
import me.hektortm.wossystems.systems.chat.ChatManager
import me.hektortm.wossystems.systems.chat.NicknameManager
import me.hektortm.wossystems.systems.citems.Keys
import me.hektortm.wossystems.systems.cosmetic.model.CosmeticType
import me.hektortm.wossystems.systems.regions.RegionHandler
import net.kyori.adventure.text.Component
import net.kyori.adventure.text.event.ClickCallback
import net.kyori.adventure.text.event.ClickEvent
import net.kyori.adventure.text.format.NamedTextColor
import net.kyori.adventure.text.format.TextDecoration
import org.bukkit.Material
import org.bukkit.Statistic
import org.bukkit.entity.Player
import org.bukkit.inventory.ItemStack
import org.bukkit.inventory.meta.SkullMeta
import org.bukkit.persistence.PersistentDataType
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * The player profile, shown as Paper dialogs: [open] shows someone's
 * profile (from `/profile` or clicking a name in chat), and your own
 * profile has an "Edit Profile" button for the bio and item showcase.
 *
 * **To change the info lines, edit [rows].** Each row is a label
 * plus a function that turns the viewed player into the value; rows are shown
 * top to bottom in list order, and a row whose value is `null` is skipped.
 * The other sections (header, bio, showcase, buttons) are built in [profile].
 *
 * Showcase slots: everyone gets [DEFAULT_SLOTS]; the permission
 * `profile.showcase.<n>` raises that to `n` (up to [MAX_SLOTS]).
 * Only custom items can be showcased — a slot stores the citem id.
 */
@Suppress("UnstableApiUsage") // Paper's dialog API
class ProfileDialogs(private val hub: DAOHub, private val nickManager: NicknameManager) {

    /** One "Label: value" line. Return `null` from `value` to hide the row. */
    private data class Row(val label: String, val value: (Player) -> Component?)

    // ── Edit here ────────────────────────────────────────────────────────

    private fun rows(): List<Row> = listOf(
        Row("Username") { p -> Component.text(p.name) },
        Row("Location") { p -> Utils.parseColorCodes(RegionHandler.getRegionDisplayName(p)) },
        Row("Gold") { p -> Component.text(hub.economyDAO.getPlayerCurrency(p.uniqueId, "gold"), NamedTextColor.YELLOW) },
        Row("Joined") { p -> if (p.firstPlayed == 0L) null else Component.text(DATE.format(Instant.ofEpochMilli(p.firstPlayed))) },
        Row("Playtime") { p -> Component.text(playtime(p)) },
    )

    // ── Opening ──────────────────────────────────────────────────────────

    /** Shows `target`'s profile to `viewer`. */
    fun open(viewer: Player, target: Player) {
        viewer.showDialog(profile(viewer, target))
    }

    /** Shows the edit dialog for the viewer's own profile. */
    fun openEditor(player: Player) {
        player.showDialog(editor(player))
    }

    // ── Profile ──────────────────────────────────────────────────────────

    private fun profile(viewer: Player, target: Player): Dialog {
        val own = viewer.uniqueId == target.uniqueId
        val body = ArrayList<DialogBody>()

        // Header: head with title + badge beside it.
        body.add(
            DialogBody.item(head(target))
                .description(DialogBody.plainMessage(header(target)))
                .showTooltip(false)
                .build(),
        )

        body.add(DialogBody.plainMessage(lines(target)))

        val bio = hub.profileDAO.getBio(target.uniqueId)
        if (bio != null) {
            body.add(DialogBody.plainMessage(Component.text("“$bio”", NamedTextColor.WHITE).decorate(TextDecoration.ITALIC)))
        }

        val showcase = showcaseItems(target)
        if (showcase.isNotEmpty() || own) {
            body.add(DialogBody.plainMessage(Component.text("── Showcase ──", NamedTextColor.GOLD)))
        }
        for (item in showcase) {
            body.add(
                DialogBody.item(item)
                    .description(DialogBody.plainMessage(item.effectiveName()))
                    .showTooltip(true)
                    .build(),
            )
        }
        if (showcase.isEmpty() && own) {
            body.add(DialogBody.plainMessage(Component.text("Nothing showcased yet — use Edit Profile.", NamedTextColor.GRAY)))
        }

        val buttons = ArrayList<ActionButton>()
        if (own) {
            buttons.add(button("Edit Profile", "Change your bio and showcase") { _, _ -> openEditor(viewer) })
        } else {
            buttons.add(
                ActionButton.builder(Component.text("Add Friend"))
                    .tooltip(Component.text("Send " + target.name + " a friend request"))
                    .action(DialogAction.staticAction(ClickEvent.runCommand("/friend add " + target.name)))
                    .build(),
            )
        }

        return Dialog.create { factory ->
            factory.empty()
                .base(
                    DialogBase.builder(title(target))
                        .canCloseWithEscape(true)
                        .body(body)
                        .build(),
                )
                .type(
                    DialogType.multiAction(buttons)
                        .columns(buttons.size)
                        .exitAction(ActionButton.builder(Component.text("Close")).build())
                        .build(),
                )
        }
    }

    /** As in chat: the LuckPerms prefix and the nickname (or name). */
    private fun title(target: Player): Component {
        val nick = nickManager.getNickname(target)
        val name = nick?.replace("_", " ") ?: target.name
        return Utils.parseColorCodes(ChatManager.withPrefix(target, name))
    }

    /** Title and badge cosmetics, shown beside the head. */
    private fun header(target: Player): Component {
        val title = cosmetic(target, CosmeticType.TITLE)
        val badge = cosmetic(target, CosmeticType.BADGE)
        if (title == null && badge == null) return Component.text(target.name, NamedTextColor.GRAY)

        var text: Component = Component.empty()
        if (title != null) text = text.append(title)
        if (title != null && badge != null) text = text.append(Component.newline())
        if (badge != null) text = text.append(Component.text("Badge: ", LABEL_COLOR)).append(badge)
        return text
    }

    private fun lines(target: Player): Component {
        var text: Component = Component.empty()
        var first = true
        for (row in rows()) {
            val value = row.value(target) ?: continue
            if (!first) text = text.append(Component.newline())
            text = text.append(Component.text(row.label + ": ", LABEL_COLOR)).append(value)
            first = false
        }
        return text
    }

    // ── Editor ───────────────────────────────────────────────────────────

    private fun editor(player: Player): Dialog {
        val bio = hub.profileDAO.getBio(player.uniqueId)
        val showcase: Map<Int, String> = hub.profileDAO.getShowcase(player.uniqueId)
        val slots = allowedSlots(player)

        val bioInput = DialogInput.text("bio", Component.text("About me"))
            .initial(bio ?: "")
            .maxLength(BIO_MAX_LENGTH)
            .width(300)
            .multiline(TextDialogInput.MultilineOptions.create(4, null))
            .build()

        // Every button also saves the bio, so typing then clicking a slot never loses text.
        val buttons = ArrayList<ActionButton>()
        buttons.add(
            button("Save", "Save your bio and go back") { response, _ ->
                saveBio(player, response.getText("bio"))
                open(player, player)
            },
        )
        for (s in 0 until slots) {
            val current = citem(showcase[s])
            val label = Component.text("Slot " + (s + 1) + ": ")
                .append(current?.effectiveName() ?: Component.text("Empty", NamedTextColor.GRAY))
            buttons.add(
                ActionButton.builder(label)
                    .tooltip(Component.text("Hold a custom item to showcase it here, or click with an empty hand to clear"))
                    .width(200)
                    .action(
                        DialogAction.customClick({ response, _ ->
                            saveBio(player, response.getText("bio"))
                            setSlotFromHand(player, s)
                            openEditor(player)
                        }, CALLBACK_OPTIONS),
                    )
                    .build(),
            )
        }

        return Dialog.create { factory ->
            factory.empty()
                .base(
                    DialogBase.builder(Component.text("Edit Profile"))
                        .canCloseWithEscape(true)
                        .body(
                            listOf(
                                DialogBody.plainMessage(
                                    Component.text(
                                        "Showcase: hold a custom item and click a slot. Click with an empty hand to clear it. " +
                                            "You have " + slots + " slot" + (if (slots == 1) "" else "s") + ".",
                                        NamedTextColor.GRAY,
                                    ),
                                ),
                            ),
                        )
                        .inputs(listOf(bioInput))
                        .build(),
                )
                .type(
                    DialogType.multiAction(buttons)
                        .columns(1)
                        .exitAction(button("Back", "Back without saving the bio") { _, _ -> open(player, player) })
                        .build(),
                )
        }
    }

    private fun saveBio(player: Player, bio: String?) {
        val current = hub.profileDAO.getBio(player.uniqueId)
        val next = bio?.trim() ?: ""
        if (next != (current ?: "")) {
            hub.profileDAO.setBio(player.uniqueId, next)
        }
    }

    private fun setSlotFromHand(player: Player, slot: Int) {
        val held = player.inventory.itemInMainHand
        if (held.type == Material.AIR) {
            hub.profileDAO.clearShowcaseSlot(player.uniqueId, slot)
            return
        }
        val id = if (held.hasItemMeta()) held.itemMeta.persistentDataContainer.get(Keys.ID.get(), PersistentDataType.STRING) else null
        if (id == null || !hub.citemDAO.citemExists(id)) {
            player.sendMessage(Component.text("Only custom items can be showcased.", NamedTextColor.RED))
            return
        }
        hub.profileDAO.setShowcaseSlot(player.uniqueId, slot, id)
    }

    // ── Helpers ──────────────────────────────────────────────────────────

    /** Showcased items in slot order; slots beyond the player's allowance or with deleted citems are skipped. */
    private fun showcaseItems(target: Player): List<ItemStack> {
        val slots = allowedSlots(target)
        val items = ArrayList<ItemStack>()
        hub.profileDAO.getShowcase(target.uniqueId).forEach { (slot, id) ->
            val item = if (slot < slots) citem(id) else null
            if (item != null) items.add(item)
        }
        return items
    }

    /** The custom item with the placeholders that need no player filled in (its tooltip shows); null if unknown. */
    private fun citem(id: String?): ItemStack? =
        if (id == null) null else WoSSystems.getInstance().citemManager.personalize(hub.citemDAO.getCitem(id), null)

    private fun cosmetic(p: Player, type: CosmeticType): Component? {
        val value = hub.cosmeticsDAO.getCurrentCosmetic(p, type) ?: return null
        return Utils.parseColorCodes(value)
    }

    companion object {
        const val DEFAULT_SLOTS = 1
        const val MAX_SLOTS = 5
        private const val BIO_MAX_LENGTH = 150
        private val LABEL_COLOR: NamedTextColor = NamedTextColor.GRAY
        private val DATE: DateTimeFormatter =
            DateTimeFormatter.ofPattern("dd MMM yyyy", Locale.ENGLISH).withZone(ZoneId.systemDefault())

        /** Dialog buttons may be clicked more than once (e.g. reopening via chat history). */
        private val CALLBACK_OPTIONS: ClickCallback.Options =
            ClickCallback.Options.builder().uses(ClickCallback.UNLIMITED_USES).build()

        /** Slots from `profile.showcase.<n>` (highest wins), else [DEFAULT_SLOTS]. */
        @JvmStatic
        fun allowedSlots(player: Player): Int {
            for (n in MAX_SLOTS downTo DEFAULT_SLOTS + 1) {
                if (player.hasPermission("profile.showcase.$n")) return n
            }
            return DEFAULT_SLOTS
        }

        private fun button(label: String, tooltip: String, onClick: DialogActionCallback): ActionButton =
            ActionButton.builder(Component.text(label))
                .tooltip(Component.text(tooltip))
                .action(DialogAction.customClick(onClick, CALLBACK_OPTIONS))
                .build()

        private fun playtime(p: Player): String {
            val minutes = p.getStatistic(Statistic.PLAY_ONE_MINUTE).toLong() / 20 / 60 // the statistic counts ticks
            val hours = minutes / 60
            return if (hours > 0) hours.toString() + "h " + (minutes % 60) + "m" else minutes.toString() + "m"
        }

        private fun head(target: Player): ItemStack {
            val head = ItemStack(Material.PLAYER_HEAD)
            head.editMeta(SkullMeta::class.java) { meta -> meta.owningPlayer = target }
            return head
        }
    }
}
