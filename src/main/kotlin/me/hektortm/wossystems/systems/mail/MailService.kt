package me.hektortm.wossystems.systems.mail

import me.hektortm.wosCore.Utils
import me.hektortm.wosCore.WoSCore
import me.hektortm.wossystems.WoSSystems
import me.hektortm.wossystems.action.ActionHandler
import me.hektortm.wossystems.database.DAOHub
import me.hektortm.wossystems.systems.citems.CitemManager
import me.hektortm.wossystems.systems.citems.StashListener
import me.hektortm.wossystems.systems.mail.MailRules.StackNeed
import me.hektortm.wossystems.systems.mail.model.Mail
import me.hektortm.wossystems.systems.quests.QuestHooks
import net.kyori.adventure.text.event.ClickEvent
import org.bukkit.Bukkit
import org.bukkit.Sound
import org.bukkit.entity.Player
import org.bukkit.event.EventHandler
import org.bukkit.event.Listener
import org.bukkit.event.player.PlayerJoinEvent
import org.bukkit.inventory.ItemStack
import java.util.ArrayDeque
import java.util.Deque
import java.util.UUID
import java.util.concurrent.CompletableFuture

/**
 * The mailbox in game: opening it, letters, claiming (claim in the API first, then give: spec "Claiming"), claim all,
 * deleting, and the notices on join and when mail arrives. Every API call runs off the server thread; what touches
 * the game runs on it.
 */
class MailService(private val plugin: WoSSystems, hub: DAOHub, private val client: MailClient) : Listener {

    private val items = MailItems(hub, plugin.logger)
    private val gui = MailboxGui(this, items, { lang(it) }, { text -> plugin.placeholderResolver.resolvePlaceholders(text, null) ?: "" })
    private val letters = LetterDialog(items, { lang(it) }, { text, p -> plugin.placeholderResolver.resolvePlaceholders(text, p) ?: "" })
    private val gate = ClaimGate()
    private val sendBox: SendBox = SendBox(
        { recipient, sender, subject, body, attachments -> client.sendPlayerMail(recipient, sender, subject, body, attachments) },
        { stack -> Stacks.attachment(stack, CitemManager.citemIdOf(stack)) },
        { StashListener.isUnstashable(it) },
        { p, back -> plugin.itemDelivery.give(p, back, "Package returned") },
        { main(it) },
        { p, key, replacements -> Utils.success(p, "mail", key, *replacements) },
        { System.currentTimeMillis() },
    ).texts { lang(it) }

    @Volatile
    private var settings: MailSettings = MailSettings.parse(null)

    /** The player-mail chest and dialog (a listener of its own). */
    fun sendBox(): SendBox = sendBox

    fun gui(): MailboxGui = gui

    fun lang(key: String): String = plugin.langManager.getMessage("mail", key) ?: key

    private fun main(task: Runnable) {
        Bukkit.getScheduler().runTask(plugin, task)
    }

    /** Loads the look from the API (at start and on the "mail" webhook). */
    fun reloadSettings() {
        client.settings().thenAccept { json -> settings = MailSettings.parse(json) }
            .exceptionally { e ->
                plugin.logger.warning("[Mail] settings not loaded: " + e.message)
                null
            }
    }

    // ─── opening ───

    /** Opens a mailbox (the viewer's own, or read-only someone else's). */
    fun open(viewer: Player, owner: UUID, ownerName: String, readOnly: Boolean, page: Int) {
        client.list(owner, null, SHOWN).whenComplete { box, err ->
            main {
                if (!viewer.isOnline) return@main
                if (err != null) {
                    Utils.error(viewer, "mail", "error.unavailable")
                    return@main
                }
                if (box.items.isEmpty() && !readOnly) Utils.success(viewer, "mail", "box.empty")
                gui.open(viewer, owner, ownerName, readOnly, page, box.items, settings)
            }
        }
    }

    fun reopen(viewer: Player, h: MailboxGui.Holder) {
        open(viewer, h.owner, h.ownerName, h.readOnly, h.page)
    }

    fun openLetter(viewer: Player, h: MailboxGui.Holder, m: Mail) {
        viewer.closeInventory()
        if (!h.readOnly && !m.read()) client.read(h.owner, m.id)
        viewer.showDialog(
            letters.build(viewer, m, settings, h.readOnly, object : LetterDialog.Actions {
                override fun claim() {
                    claimOne(viewer, m) { reopen(viewer, h) }
                }

                override fun delete() {
                    askDelete(viewer, h, m)
                }

                override fun back() {
                    reopen(viewer, h)
                }
            }),
        )
    }

    fun button(viewer: Player, h: MailboxGui.Holder, name: String) {
        when (name) {
            "prev" -> open(viewer, h.owner, h.ownerName, h.readOnly, h.page - 1)
            "next" -> open(viewer, h.owner, h.ownerName, h.readOnly, h.page + 1)
            "claim_all" -> claimAll(viewer, h)
            "delete_read" -> deleteRead(viewer, h)
            else -> viewer.closeInventory()
        }
    }

    // ─── claiming ───

    /** Refuses on the hub, without room, or while another claim runs; null when the claim may go to the API. */
    private fun refusal(p: Player, m: Mail): String? {
        if (!MailRules.claimAllowedHere(WoSCore.identity().tag())) return "claim.hub"
        val give = items.attachments(m, ArrayList())
        val storage = p.inventory.storageContents
        if (!MailRules.fits(needs(give, storage), emptySlots(storage))) return "claim.no-room"
        return null
    }

    private fun claimOne(p: Player, m: Mail, after: Runnable) {
        val refused = refusal(p, m)
        if (refused != null) {
            val need = MailRules.slotsNeeded(needs(items.attachments(m, ArrayList()), p.inventory.storageContents))
            Utils.success(p, "mail", refused, "%count%", need.toString())
            after.run()
            return
        }
        claim(p, m).thenAccept { main(after) }
    }

    /** Claims in the API, then gives; completes true when the mail was claimed now. */
    private fun claim(p: Player, m: Mail): CompletableFuture<Boolean> {
        val id = p.uniqueId
        if (!gate.tryBegin(id)) {
            Utils.success(p, "mail", "claim.busy")
            return CompletableFuture.completedFuture(false)
        }
        return client.claim(id, m.id).thenCompose { result ->
            val done = CompletableFuture<Boolean>()
            main {
                gate.end(id)
                when (MailRules.claimAnswer(p.isOnline, result)) {
                    MailRules.ClaimAnswer.GIVE -> done.complete(give(p, result.mail!!))
                    MailRules.ClaimAnswer.MAIL_BACK -> {
                        mailBack(p, result.mail!!)
                        done.complete(false)
                    }
                    MailRules.ClaimAnswer.ALREADY -> {
                        Utils.success(p, "mail", "claim.already")
                        done.complete(false)
                    }
                    else -> {
                        Utils.success(p, "mail", "claim.failed")
                        done.complete(false)
                    }
                }
            }
            done
        }
    }

    /**
     * The API claimed it, but the player left before the answer came: their items go back to their mailbox (one
     * overflow mail); the claim commands are not run, and the log says so.
     */
    private fun mailBack(p: Player, m: Mail) {
        val back = items.attachments(m, ArrayList())
        if (back.isNotEmpty()) plugin.itemDelivery.give(p, back, "Mail: " + m.subject)
        if (m.claimCommands.isNotEmpty()) {
            plugin.logger.warning("[Mail] " + p.name + " left while claiming mail " + m.id + ": items mailed back, claim commands not run")
        }
    }

    /** Gives a claimed mail's items and runs its claim effects (server thread). */
    private fun give(p: Player, m: Mail): Boolean {
        val missing = ArrayList<String>()
        val give = items.attachments(m, missing)
        // What fits goes in and counts as obtained; the rest (rare: room was checked) is mailed back.
        plugin.itemDelivery.give(p, give, "Mail: " + m.subject)
        for (what in missing) {
            Utils.success(p, "mail", if ("stack" == what) "claim.unreadable" else "claim.missing-citem", "%id%", what)
        }
        if (m.claimCommands.isNotEmpty()) {
            plugin.actionHandler.executeActions(p, m.claimCommands, ActionHandler.SourceType.MAIL, m.presetId ?: "mail:" + m.id, null)
        }
        QuestHooks.report(p, "mail", "claimed", mapOf("preset" to (m.presetId ?: "")))
        p.playSound(p.location, Sound.ENTITY_ITEM_PICKUP, 1f, 1f)
        Utils.success(p, "mail", "claim.done", "%subject%", m.subject)
        return true
    }

    /** Claims every unclaimed mail in order while it fits; stops at the first that doesn't. */
    private fun claimAll(p: Player, h: MailboxGui.Holder) {
        val queue: Deque<Mail> = ArrayDeque(h.mails.filter { it.claimable && !it.claimed() })
        p.closeInventory()
        claimNext(p, h, queue, 0)
    }

    private fun claimNext(p: Player, h: MailboxGui.Holder, queue: Deque<Mail>, claimed: Int) {
        val m = queue.poll()
        val refused = if (m == null) null else refusal(p, m)
        if (m == null || refused != null) {
            if (m != null && refused != null) {
                val need = MailRules.slotsNeeded(needs(items.attachments(m, ArrayList()), p.inventory.storageContents))
                Utils.success(p, "mail", refused, "%count%", need.toString())
            }
            Utils.success(p, "mail", "claim.all", "%count%", claimed.toString())
            reopen(p, h)
            return
        }
        claim(p, m).thenAccept { ok ->
            main { if (p.isOnline) claimNext(p, h, queue, if (ok) claimed + 1 else claimed) }
        }
    }

    // ─── deleting ───

    private fun askDelete(p: Player, h: MailboxGui.Holder, m: Mail) {
        if (m.claimable && !m.claimed()) {
            p.showDialog(letters.confirmDelete({ delete(p, h, m) }, { reopen(p, h) }))
            return
        }
        delete(p, h, m)
    }

    private fun delete(p: Player, h: MailboxGui.Holder, m: Mail) {
        client.delete(h.owner, m.id).whenComplete { _, err ->
            main {
                Utils.success(p, "mail", if (err == null) "delete.done" else "error.unavailable")
                reopen(p, h)
            }
        }
    }

    private fun deleteRead(p: Player, h: MailboxGui.Holder) {
        val calls = h.mails.filter { MailRules.status(it) == "claimed" || MailRules.status(it) == "read" }.map { client.delete(h.owner, it.id) }
        val n = calls.size
        CompletableFuture.allOf(*calls.toTypedArray()).whenComplete { _, _ ->
            main {
                Utils.success(p, "mail", "delete.read-done", "%count%", n.toString())
                reopen(p, h)
            }
        }
    }

    // ─── player mail ───

    /** `/mail send <player>`: the package chest for that player (who must have joined, and isn't the sender). */
    fun startPackage(sender: Player, recipient: String) {
        val online = Bukkit.getPlayerExact(recipient)
        val uuid = if (online != null) CompletableFuture.completedFuture(online.uniqueId) else client.uuidOf(recipient)
        uuid.whenComplete { id, err ->
            main {
                if (!sender.isOnline) return@main
                when {
                    err != null -> Utils.error(sender, "mail", "send.unknown", "%player%", recipient)
                    id == sender.uniqueId -> Utils.error(sender, "mail", "send.self")
                    else -> sendBox.open(sender, id, online?.name ?: recipient)
                }
            }
        }
    }

    // ─── notices ───

    /** The "player_mail" webhook: the player got mail while online. */
    fun arrived(uuid: String) {
        val player = try {
            Bukkit.getPlayer(UUID.fromString(uuid))
        } catch (e: IllegalArgumentException) {
            return
        } ?: return
        client.list(player.uniqueId, null, 1).thenAccept { box ->
            main {
                if (!player.isOnline || box.items.isEmpty()) return@main
                val newest = box.items[0]
                Utils.success(player, "mail", "notice.arrived", "%sender%", MailRules.senderLine(newest, lang("box.server")), "%subject%", newest.subject)
                player.playSound(player.location, Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 1f, 1.2f)
                if (box.unclaimed >= MailRules.LIMIT) Utils.success(player, "mail", "notice.full", "%count%", box.unclaimed.toString())
            }
        }
    }

    /** On join: "You have N new mail", clickable, when there is some (after the session had time to load). */
    @EventHandler
    fun onJoin(e: PlayerJoinEvent) {
        val p = e.player
        Bukkit.getScheduler().runTaskLater(plugin, Runnable {
            if (!p.isOnline) return@Runnable
            client.list(p.uniqueId, null, 0).thenAccept { box ->
                main {
                    val count = maxOf(box.unread, box.unclaimed)
                    if (count <= 0 || !p.isOnline) return@main
                    p.sendMessage(MailItems.text(lang("notice.join").replace("%count%", count.toString())).clickEvent(ClickEvent.runCommand("/mail")))
                }
            }
        }, 40L)
    }

    companion object {
        /** How many of the newest mails a mailbox shows (pages over them). */
        private const val SHOWN = 200

        /** Free storage slots and what the claim's items need (similar items merged). */
        @JvmStatic
        fun needs(give: List<ItemStack>, storage: Array<ItemStack?>): List<StackNeed> {
            val kinds = ArrayList<ItemStack>()
            val amounts = ArrayList<Int>()
            for (g in give) {
                var at = -1
                for (i in kinds.indices) if (kinds[i].isSimilar(g)) at = i
                if (at < 0) {
                    kinds.add(g)
                    amounts.add(g.amount)
                } else {
                    amounts[at] = amounts[at] + g.amount
                }
            }
            return kinds.mapIndexed { i, k ->
                val max = k.maxStackSize
                val room = storage.sumOf { s -> if (s != null && !s.type.isAir && s.isSimilar(k) && s.amount < max) max - s.amount else 0 }
                StackNeed(amounts[i], max, room)
            }
        }

        @JvmStatic
        fun emptySlots(storage: Array<ItemStack?>): Int = storage.count { it == null || it.type.isAir }
    }
}
