package me.hektortm.wossystems.systems.mail

import io.papermc.paper.dialog.Dialog
import io.papermc.paper.registry.data.dialog.ActionButton
import io.papermc.paper.registry.data.dialog.DialogBase
import io.papermc.paper.registry.data.dialog.action.DialogAction
import io.papermc.paper.registry.data.dialog.input.DialogInput
import io.papermc.paper.registry.data.dialog.input.TextDialogInput
import io.papermc.paper.registry.data.dialog.type.DialogType
import me.hektortm.wossystems.WoSSystems
import me.hektortm.wossystems.systems.cscreens.CscreenRules
import me.hektortm.wossystems.systems.mail.model.MailAttachment
import net.kyori.adventure.text.Component
import net.kyori.adventure.text.event.ClickCallback
import org.bukkit.Bukkit
import org.bukkit.entity.Player
import org.bukkit.event.EventHandler
import org.bukkit.event.Listener
import org.bukkit.event.inventory.InventoryCloseEvent
import org.bukkit.event.player.PlayerQuitEvent
import org.bukkit.inventory.Inventory
import org.bukkit.inventory.InventoryHolder
import org.bukkit.inventory.ItemStack
import java.time.Duration
import java.util.UUID
import java.util.concurrent.CompletableFuture
import java.util.concurrent.ConcurrentHashMap
import java.util.function.Consumer
import java.util.function.Function
import java.util.function.LongSupplier
import java.util.function.Predicate

/**
 * Player mail (`/mail send <player>`): a one-row chest the sender fills, then a dialog for subject and
 * message, then Send or Cancel. The items leave the sender only into the API's mail: on any refusal or failure,
 * on Cancel, on closing the chest empty-handed or on quitting, every item goes back (overflow rules when full).
 * Unstashable items are refused (the chest already keeps them out); undroppable ones may be sent.
 */
class SendBox(
    private val sender: Sender,
    private val attach: Function<ItemStack, MailAttachment>,
    private val unstashable: Predicate<ItemStack>,
    private val giveBack: GiveBack,
    private val mainThread: Consumer<Runnable>,
    private val notice: Notice,
    private val clock: LongSupplier,
    private val mutedNotice: (Player) -> Component?,
) : Listener {

    /** Sends the package; completes with null when sent, else the API's error code. */
    fun interface Sender {
        fun send(recipient: UUID, sender: UUID, subject: String, body: String, items: List<MailAttachment>): CompletableFuture<String?>
    }

    /** Gives items back to the sender (what doesn't fit is mailed back / dropped). */
    fun interface GiveBack {
        fun give(player: Player, items: List<ItemStack>)
    }

    /** A message from lang/mail.yml with replacement pairs. */
    fun interface Notice {
        fun send(player: Player, key: String, vararg replacements: String)
    }

    /** A filled package waiting for the dialog's answer. */
    private data class Held(val recipient: UUID, val recipientName: String, val items: List<ItemStack>)

    /** The open chest. */
    class Holder(val recipient: UUID, val recipientName: String) : InventoryHolder {
        lateinit var inv: Inventory

        override fun getInventory(): Inventory = inv
    }

    private val held: MutableMap<UUID, Held> = ConcurrentHashMap()
    private val lastSend: MutableMap<UUID, Long> = ConcurrentHashMap()
    private var lang: Function<String, String> = Function { it }

    /** Where the chest's and the dialog's texts come from (lang/mail.yml). */
    fun texts(lang: Function<String, String>): SendBox {
        this.lang = lang
        return this
    }

    // ─── the flow ───

    /** Opens the package chest (the recipient is known and not the sender). */
    fun open(p: Player, recipient: UUID, recipientName: String) {
        cancel(p) // a package still waiting goes back first
        val holder = Holder(recipient, recipientName)
        val inv = Bukkit.createInventory(holder, 9, MailItems.text(lang.apply("send.box-title").replace("%player%", recipientName)))
        holder.inv = inv
        p.openInventory(inv)
    }

    /** Takes the package out of the chest and holds it for the dialog. */
    fun hold(p: Player, recipient: UUID, recipientName: String, items: List<ItemStack>) {
        held[p.uniqueId] = Held(recipient, recipientName, java.util.List.copyOf(items))
    }

    /** Send: checks, then the API; every item comes back on a refusal or failure. */
    fun submit(p: Player, subject: String?, body: String?) {
        val h = held.remove(p.uniqueId) ?: return
        val muted = mutedNotice(p)
        if (muted != null) { // muted since the box was opened
            giveBack.give(p, h.items)
            p.sendMessage(muted)
            return
        }
        val now = clock.asLong
        val flags = h.items.map { unstashable.test(it) }
        val refused = MailRules.refusePlayerMail(false, true, flags, lastSend.getOrDefault(p.uniqueId, 0L), now)
        if (refused.isPresent) {
            giveBack.give(p, h.items)
            notice.send(
                p, refused.get(),
                "%seconds%", MailRules.cooldownLeftSeconds(lastSend.getOrDefault(p.uniqueId, 0L), now).toString(),
                "%item%", firstUnstashable(h.items), "%player%", h.recipientName,
            )
            return
        }
        var s = clean(subject, MailRules.MAX_SUBJECT)
        if (s.isBlank()) s = lang.apply("send.default-subject").replace("%player%", p.name)
        val items = h.items.map { attach.apply(it) }
        lastSend[p.uniqueId] = now
        sender.send(h.recipient, p.uniqueId, s, clean(body, MailRules.MAX_PLAYER_BODY), items)
            .exceptionally { "unavailable" }
            .thenAccept { error -> mainThread.accept(Runnable { answered(p, h, error) }) }
    }

    private fun answered(p: Player, h: Held, error: String?) {
        if (error == null) {
            notice.send(p, "send.done", "%player%", h.recipientName)
            return
        }
        lastSend.remove(p.uniqueId) // nothing was sent: no cooldown
        giveBack.give(p, h.items)
        when (error) {
            "mailbox_full" -> notice.send(p, "send.full", "%player%", h.recipientName)
            "player_not_found" -> notice.send(p, "send.unknown", "%player%", h.recipientName)
            else -> notice.send(p, "send.failed")
        }
    }

    private fun firstUnstashable(items: List<ItemStack>): String {
        val s = items.firstOrNull { unstashable.test(it) } ?: return ""
        val sum = Stacks.summary(s, null)
        return sum.name.ifEmpty { sum.material }
    }

    /** Cancel (also quitting, or the dialog going away): the package goes back. */
    fun cancel(p: Player) {
        val h = held.remove(p.uniqueId)
        if (h != null && h.items.isNotEmpty()) {
            giveBack.give(p, h.items)
            if (p.isOnline) notice.send(p, "send.returned")
        }
    }

    /** Another screen takes over, or the player leaves: an open chest is closed, and the package goes back. */
    fun putAway(p: Player) {
        if (p.openInventory.topInventory.holder is Holder) p.closeInventory() // onClose holds it
        cancel(p)
    }

    /**
     * The server stops: every package still waiting for its dialog goes back to its sender (the items live only in
     * memory until they are sent). `online` finds the sender; one who is gone already got theirs on quitting.
     */
    fun returnAll(online: Function<UUID, Player?>) {
        for (senderId in java.util.List.copyOf(held.keys)) {
            val h = held.remove(senderId)
            val p = online.apply(senderId)
            if (h == null || p == null || h.items.isEmpty()) continue
            try {
                giveBack.give(p, h.items)
            } catch (e: RuntimeException) {
                // Mid-shutdown no mail can be written: what doesn't fit drops at their feet.
                for (s in p.inventory.addItem(*h.items.toTypedArray()).values) p.world.dropItemNaturally(p.location, s)
            }
        }
    }

    // ─── the chest and the dialog ───

    @EventHandler
    fun onClose(e: InventoryCloseEvent) {
        val holder = e.inventory.holder as? Holder ?: return
        val p = e.player as? Player ?: return
        val items = e.inventory.contents.filterNotNull().filter { !it.type.isAir }
        e.inventory.clear()
        if (items.isEmpty()) return
        hold(p, holder.recipient, holder.recipientName, items)
        // The dialog opens a tick later: opening a screen inside the close event is not allowed.
        mainThread.accept(Runnable {
            Bukkit.getScheduler().runTask(WoSSystems.getInstance(), Runnable {
                if (p.isOnline && held.containsKey(p.uniqueId)) p.showDialog(dialog(p, holder.recipientName))
            })
        })
    }

    @EventHandler
    fun onQuit(e: PlayerQuitEvent) {
        putAway(e.player)
    }

    private fun dialog(p: Player, recipientName: String): Dialog {
        val send = ActionButton.builder(MailItems.text(lang.apply("send.button")))
            .action(
                DialogAction.customClick({ response, _ ->
                    mainThread.accept(Runnable { submit(p, response.getText("subject") ?: "", response.getText("message") ?: "") })
                }, ONCE),
            )
            .build()
        val cancel = ActionButton.builder(MailItems.text(lang.apply("send.cancel")))
            .action(DialogAction.customClick({ _, _ -> mainThread.accept(Runnable { cancel(p) }) }, ONCE))
            .build()
        return Dialog.create { factory ->
            factory.empty()
                .base(
                    DialogBase.builder(MailItems.text(lang.apply("send.dialog-title").replace("%player%", recipientName)))
                        // No closing with Escape: the package must be sent or taken back (Cancel).
                        .canCloseWithEscape(false)
                        .inputs(
                            listOf(
                                DialogInput.text("subject", MailItems.text(lang.apply("send.subject"))).maxLength(MailRules.MAX_SUBJECT).width(300).build(),
                                DialogInput.text("message", MailItems.text(lang.apply("send.message"))).maxLength(MailRules.MAX_PLAYER_BODY).width(300)
                                    .multiline(TextDialogInput.MultilineOptions.create(4, null)).build(),
                            ),
                        )
                        .build(),
                )
                .type(DialogType.confirmation(send, cancel))
        }
    }

    companion object {
        private val ONCE: ClickCallback.Options = ClickCallback.Options.builder().uses(1).lifetime(Duration.ofMinutes(10)).build()

        /** The typed text as custom screen inputs clean it (no § codes, no clickable links, no line breaks), cut. */
        fun clean(text: String?, max: Int): String {
            val s = CscreenRules.clean(text ?: "").trim { it <= ' ' }
            return if (s.length > max) s.substring(0, max) else s
        }
    }
}
