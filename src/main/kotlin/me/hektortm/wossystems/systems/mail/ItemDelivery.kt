package me.hektortm.wossystems.systems.mail

import me.hektortm.wossystems.systems.mail.model.MailAttachment
import me.hektortm.wossystems.systems.quests.QuestHooks
import org.bukkit.Location
import org.bukkit.entity.Player
import org.bukkit.inventory.ItemStack
import java.util.UUID
import java.util.concurrent.CompletableFuture
import java.util.function.Consumer
import java.util.function.Function
import java.util.logging.Logger

/**
 * How the plugin hands items to a player (spec: "a full inventory goes to the mail"): what fits goes into the
 * inventory, the rest into one overflow mail. If the mail can't be written (the API is down), the rest drops at the
 * player's feet as it always did. Every give of the server goes through here; picking items up stays vanilla.
 *
 * @param attach     turns a leftover into a stack attachment ([Stacks.attachment])
 * @param citemOf    the custom item id of a stack, or null (for the quest event)
 * @param mainThread runs a task on the server thread
 */
class ItemDelivery(
    private val mail: Overflow,
    private val attach: Function<ItemStack, MailAttachment>,
    private val citemOf: Function<ItemStack, String?>,
    private val mainThread: Consumer<Runnable>,
    private val notice: Notice,
    private val log: Logger,
) {
    /** Writes an overflow mail; completes false when it gave up. */
    fun interface Overflow {
        fun overflow(player: UUID, reason: String, items: List<MailAttachment>): CompletableFuture<Boolean>
    }

    /** Tells the player something (a lang/mail.yml key with a count). */
    fun interface Notice {
        fun send(player: Player, key: String, count: Int)
    }

    fun give(p: Player, stack: ItemStack, reason: String) {
        give(p, listOf(stack), reason)
    }

    /** Gives the stacks; what doesn't fit goes to the mail with `reason` as its subject. */
    fun give(p: Player, stacks: List<ItemStack>, reason: String) {
        if (stacks.isEmpty()) return
        // A player who already left: their inventory object is no longer saved, so all of it goes to the mail.
        val leftover = HashMap<Int, ItemStack>()
        if (p.isOnline) {
            val before = IntArray(stacks.size) { stacks[it].amount } // addItem lowers the amounts of what is left over
            leftover.putAll(p.inventory.addItem(*stacks.toTypedArray()))
            for (id in obtained(stacks, before, leftover, citemOf)) {
                QuestHooks.report(p, "citem", "obtained", mapOf("citem" to id))
            }
        } else {
            stacks.forEachIndexed { i, s -> leftover[i] = s }
        }
        if (leftover.isEmpty()) return
        val rest = ArrayList(leftover.values)
        val items = rest.map { attach.apply(it) }
        val where = p.location
        mail.overflow(p.uniqueId, MailRules.overflowSubject(reason), items)
            .exceptionally { false }
            .thenAccept { ok -> mainThread.accept(Runnable { afterOverflow(p, rest, where, ok) }) }
    }

    private fun afterOverflow(p: Player, leftOver: List<ItemStack>, where: Location?, ok: Boolean) {
        var rest = leftOver
        if (ok) {
            if (p.isOnline) notice.send(p, "overflow.notice", rest.size)
            return
        }
        log.warning("[Mail] overflow failed for " + p.name + ": " + rest.size + " stack(s) dropped instead")
        val at = if (p.isOnline) p.location else where
        if (p.isOnline) rest = ArrayList(p.inventory.addItem(*rest.toTypedArray()).values)
        val world = at?.world
        if (world != null) for (s in rest) world.dropItemNaturally(at, s)
        if (p.isOnline) notice.send(p, "overflow.dropped", rest.size)
    }

    companion object {
        /**
         * The custom items that went into the inventory, at least in part (citem.obtained; mailed ones count when
         * claimed). `before` holds each stack's amount from before addItem.
         */
        @JvmStatic
        fun obtained(stacks: List<ItemStack>, before: IntArray, leftover: Map<Int, ItemStack>, citemOf: Function<ItemStack, String?>): Set<String> {
            val obtained = LinkedHashSet<String>()
            for (i in stacks.indices) {
                val left = leftover[i]
                if (left != null && left.amount >= before[i]) continue // nothing of it fitted
                val id = citemOf.apply(stacks[i])
                if (id != null) obtained.add(id)
            }
            return obtained
        }
    }
}
