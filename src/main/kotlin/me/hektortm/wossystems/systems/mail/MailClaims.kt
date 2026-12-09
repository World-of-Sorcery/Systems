package me.hektortm.wossystems.systems.mail

import me.hektortm.wosCore.Utils
import me.hektortm.wosCore.WoSCore
import me.hektortm.wossystems.WoSSystems
import me.hektortm.wossystems.action.ActionHandler
import me.hektortm.wossystems.systems.mail.MailRules.StackNeed
import me.hektortm.wossystems.systems.mail.model.Mail
import me.hektortm.wossystems.systems.quests.QuestHooks
import org.bukkit.Sound
import org.bukkit.entity.Player
import org.bukkit.inventory.ItemStack
import java.util.ArrayDeque
import java.util.Deque
import java.util.concurrent.CompletableFuture

/**
 * Claiming mail (spec "Claiming"): the claim goes to the API first, and only a mail the API answered is given.
 * One claim at a time per player ([ClaimGate]); nothing is claimed on the hub or without room for all of it; a
 * player who left before the answer gets the items back by mail. Claim all goes through the mails in order and
 * stops at the first that doesn't fit.
 *
 * @param main   runs a task on the server thread
 * @param reopen opens the mailbox again where it was
 */
class MailClaims(
    private val plugin: WoSSystems,
    private val client: MailClient,
    private val items: MailItems,
    private val main: (Runnable) -> Unit,
    private val reopen: (Player, MailboxGui.Holder) -> Unit,
) {
    private val gate = ClaimGate()

    /** Refuses on the hub, without room, or while another claim runs; null when the claim may go to the API. */
    private fun refusal(p: Player, m: Mail): String? {
        if (!MailRules.claimAllowedHere(WoSCore.identity().tag())) return "claim.hub"
        val give = items.attachments(m, p.uniqueId, p, ArrayList())
        val storage = p.inventory.storageContents
        if (!MailRules.fits(needs(give, storage), emptySlots(storage))) return "claim.no-room"
        return null
    }

    fun claimOne(p: Player, m: Mail, after: Runnable) {
        val refused = refusal(p, m)
        if (refused != null) {
            val need = MailRules.slotsNeeded(needs(items.attachments(m, p.uniqueId, p, ArrayList()), p.inventory.storageContents))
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
        val back = items.attachments(m, p.uniqueId, null, ArrayList())
        if (back.isNotEmpty()) plugin.itemDelivery.give(p, back, "Mail: " + m.subject)
        if (m.claimCommands.isNotEmpty()) {
            plugin.logger.warning("[Mail] " + p.name + " left while claiming mail " + m.id + ": items mailed back, claim commands not run")
        }
    }

    /** Gives a claimed mail's items and runs its claim effects (server thread). */
    private fun give(p: Player, m: Mail): Boolean {
        val missing = ArrayList<String>()
        val give = items.attachments(m, p.uniqueId, p, missing)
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
    fun claimAll(p: Player, h: MailboxGui.Holder) {
        val queue: Deque<Mail> = ArrayDeque(h.mails.filter { it.claimable && !it.claimed() })
        p.closeInventory()
        claimNext(p, h, queue, 0)
    }

    private fun claimNext(p: Player, h: MailboxGui.Holder, queue: Deque<Mail>, claimed: Int) {
        val m = queue.poll()
        val refused = if (m == null) null else refusal(p, m)
        if (m == null || refused != null) {
            if (m != null && refused != null) {
                val need = MailRules.slotsNeeded(needs(items.attachments(m, p.uniqueId, p, ArrayList()), p.inventory.storageContents))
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

    companion object {
        /** Free storage slots and what the claim's items need (similar items merged). */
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

        fun emptySlots(storage: Array<ItemStack?>): Int = storage.count { it == null || it.type.isAir }
    }
}
