package me.hektortm.wossystems.systems.mail

import me.hektortm.wossystems.systems.mail.model.Mail
import java.util.Optional

/**
 * The mail system's server-free rules (spec 2026-11-06-mail-system-design.md): how much room a claim needs, how a
 * sender reads, a mail's status, why player mail is refused, where claiming works. Unit-tested.
 */
object MailRules {
    /** Unclaimed claimable mails a mailbox holds before player mail is refused (the API enforces it). */
    const val LIMIT = 100

    /** Stacks a player can put into one package. */
    const val PLAYER_STACKS = 9

    /** Time between two packages one player sends. */
    const val PLAYER_COOLDOWN_MS = 30_000L
    const val MAX_SUBJECT = 64
    const val MAX_PLAYER_BODY = 500

    /**
     * One kind of item a claim gives: how many, its stack size, and how many more of it the inventory's partial
     * stacks of the same item still take (they need no free slot). The caller groups similar items.
     */
    @JvmRecord
    data class StackNeed(val amount: Int, val maxStack: Int, val mergeRoom: Int)

    /** Free slots a claim needs. */
    @JvmStatic
    fun slotsNeeded(needs: List<StackNeed>): Int =
        needs.sumOf { n ->
            val rest = maxOf(0, n.amount - n.mergeRoom)
            val stack = maxOf(1, n.maxStack)
            (rest + stack - 1) / stack
        }

    /** True when every item of a claim fits: the claim never gives part of a mail. */
    @JvmStatic
    fun fits(needs: List<StackNeed>, emptySlots: Int): Boolean = slotsNeeded(needs) <= emptySlots

    /**
     * Who sent it, as the mailbox shows it: a player's name; the server as `serverWord`, or "<name> ·
     * <serverWord>" when staff gave the sender a name of its own.
     */
    @JvmStatic
    fun senderLine(m: Mail, serverWord: String): String {
        if ("player" == m.senderKind) return m.senderName
        val name = m.senderName.trim { it <= ' ' }
        if (name.isEmpty() || name.equals("server", ignoreCase = true) || name.equals(serverWord, ignoreCase = true)) return serverWord
        return "$name · $serverWord"
    }

    /** unclaimed / claimed for a claimable mail; new / read for a message. */
    @JvmStatic
    fun status(m: Mail): String =
        if (m.claimable) {
            if (m.claimed()) "claimed" else "unclaimed"
        } else {
            if (m.read()) "read" else "new"
        }

    /**
     * Why a package can't be sent (a key of lang/mail.yml), or empty: to oneself, to a player who never joined, an
     * unstashable item in it, nothing in it, or the sender's last package less than 30 s ago. Undroppable items may
     * be sent (the owner's choice, 2026-11-06).
     */
    @JvmStatic
    fun refusePlayerMail(self: Boolean, recipientKnown: Boolean, unstashable: List<Boolean>, lastSendMs: Long, nowMs: Long): Optional<String> =
        when {
            self -> Optional.of("send.self")
            !recipientKnown -> Optional.of("send.unknown")
            unstashable.isEmpty() -> Optional.of("send.empty")
            unstashable.contains(true) -> Optional.of("send.unstashable")
            lastSendMs > 0 && nowMs - lastSendMs < PLAYER_COOLDOWN_MS -> Optional.of("send.cooldown")
            else -> Optional.empty()
        }

    /** Seconds left of the sender's cooldown (at least 1 while it runs). */
    @JvmStatic
    fun cooldownLeftSeconds(lastSendMs: Long, nowMs: Long): Long {
        val left = PLAYER_COOLDOWN_MS - (nowMs - lastSendMs)
        return if (left <= 0) 0 else maxOf(1, (left + 999) / 1000)
    }

    /** What a claim's answer leads to. */
    enum class ClaimAnswer { GIVE, MAIL_BACK, ALREADY, FAILED }

    /**
     * GIVE the items; MAIL_BACK when the API claimed it but the player left meanwhile (their inventory is no longer
     * saved, so the items go back to the mailbox); ALREADY when it was claimed before; FAILED otherwise.
     */
    @JvmStatic
    fun claimAnswer(online: Boolean, r: MailClient.ClaimResult): ClaimAnswer {
        if (r.mail != null) return if (online) ClaimAnswer.GIVE else ClaimAnswer.MAIL_BACK
        return if ("mail_claimed" == r.error) ClaimAnswer.ALREADY else ClaimAnswer.FAILED
    }

    /** Items are per server; the hub's inventory isn't the game's, so nothing is claimed there. */
    @JvmStatic
    fun claimAllowedHere(serverTag: String): Boolean = !"hub".equals(serverTag, ignoreCase = true)

    /** The subject of an overflow mail: the reason, cut to 64 characters. */
    @JvmStatic
    fun overflowSubject(reason: String?): String {
        val s = reason?.trim { it <= ' ' } ?: ""
        if (s.isEmpty()) return "Inventory full"
        return if (s.length > MAX_SUBJECT) s.substring(0, MAX_SUBJECT) else s
    }
}
