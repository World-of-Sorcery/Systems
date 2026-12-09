package me.hektortm.wossystems.systems.mail

import io.papermc.paper.dialog.Dialog
import io.papermc.paper.registry.data.dialog.ActionButton
import io.papermc.paper.registry.data.dialog.DialogBase
import io.papermc.paper.registry.data.dialog.action.DialogAction
import io.papermc.paper.registry.data.dialog.body.DialogBody
import io.papermc.paper.registry.data.dialog.type.DialogType
import me.hektortm.wossystems.systems.mail.model.Mail
import me.hektortm.wossystems.systems.mail.model.MailAttachment
import net.kyori.adventure.text.Component
import net.kyori.adventure.text.event.ClickCallback
import org.bukkit.entity.Player
import org.bukkit.inventory.ItemStack
import java.time.Duration
import java.util.UUID
import java.util.function.BiFunction
import java.util.function.Function

/**
 * A letter: one mail as a native dialog (the dialog API custom screens use): subject, sender and date, the message
 * with the reader's placeholders filled in, the items, and Claim / Delete / Back. Before it is claimed the player
 * sees who sent it, when, and whether a player or the server did (spec item 18).
 */
class LetterDialog(
    private val items: MailItems,
    private val lang: Function<String, String>,
    private val placeholders: BiFunction<String, Player, String>,
) {

    /** What the letter's buttons do. */
    interface Actions {
        fun claim()

        fun delete()

        fun back()
    }

    /** The letter of mail `m` in `owner`'s mailbox, as `viewer` (the owner, or staff reading it) sees it. */
    fun build(viewer: Player, owner: UUID, m: Mail, s: MailSettings, readOnly: Boolean, actions: Actions): Dialog {
        val l = s.letter
        val body = ArrayList<DialogBody>()
        if (l.showSender) body.add(line("&7" + lang.apply("letter.from").replace("%sender%", "&f" + MailRules.senderLine(m, lang.apply("box.server")))))
        if (l.showDate) body.add(line("&7" + lang.apply("letter.received").replace("%date%", MailboxGui.date(m, s))))
        if (m.body.isNotBlank()) body.add(DialogBody.plainMessage(MailItems.text(placeholders.apply(m.body, viewer)), 300))
        if (l.showItems && m.attachments.isNotEmpty()) {
            body.add(line("&7" + lang.apply("letter.items")))
            for (a in m.attachments) body.add(itemBody(items.attachment(a, m, owner, viewer), a))
        }
        val buttons = ArrayList<ActionButton>()
        if (!readOnly && m.claimable && !m.claimed()) buttons.add(button(l.labels["claim"]) { actions.claim() })
        if (!readOnly) buttons.add(button(l.labels["delete"]) { actions.delete() })
        val back = button(l.labels["back"]) { actions.back() }
        return Dialog.create { factory ->
            factory.empty()
                .base(DialogBase.builder(MailItems.text(m.subject)).canCloseWithEscape(true).body(body).build())
                .type(
                    DialogType.multiAction(if (buttons.isEmpty()) listOf(back) else buttons)
                        .columns(maxOf(1, buttons.size))
                        .exitAction(back)
                        .build(),
                )
        }
    }

    /** "Delete this mail?" for an unclaimed one: its items and rewards are lost. */
    fun confirmDelete(yes: Runnable, no: Runnable): Dialog =
        Dialog.create { factory ->
            factory.empty()
                .base(DialogBase.builder(MailItems.text(lang.apply("delete.confirm"))).canCloseWithEscape(true).build())
                .type(DialogType.confirmation(button(lang.apply("delete.button")) { yes.run() }, button(lang.apply("delete.keep")) { no.run() }))
        }

    private fun itemBody(item: ItemStack?, a: MailAttachment): DialogBody {
        if (item == null) {
            val summary = a.summary
            val what = if (summary != null && summary.name.isNotEmpty()) summary.name else lang.apply("letter.unreadable")
            return line("&c" + what + if (a.kind == "stack") "" else " (" + a.id + ")")
        }
        return DialogBody.item(item)
            .description(DialogBody.plainMessage(item.effectiveName().append(Component.text(if (item.amount > 1) " ×" + item.amount else ""))))
            .showTooltip(true)
            .build()
    }

    private companion object {
        /** A letter's buttons work once and for ten minutes. */
        val ONCE: ClickCallback.Options = ClickCallback.Options.builder().uses(1).lifetime(Duration.ofMinutes(10)).build()

        fun line(text: String): DialogBody = DialogBody.plainMessage(MailItems.text(text), 300)

        fun button(label: String?, action: () -> Unit): ActionButton =
            ActionButton.builder(MailItems.text(label)).action(DialogAction.customClick({ _, _ -> action() }, ONCE)).build()
    }
}
