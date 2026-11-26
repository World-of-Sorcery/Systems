package me.hektortm.wossystems.systems.mail

import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

/**
 * One claim at a time per player: a second click (or "Claim all" over a single claim) waits until the API answered
 * the first. The API's own "claimed once" rule is what makes a double claim impossible; this only keeps the player
 * from racing themselves into confusing messages.
 */
class ClaimGate {
    private val running: MutableSet<UUID> = ConcurrentHashMap.newKeySet()

    fun tryBegin(player: UUID): Boolean = running.add(player)

    fun end(player: UUID) {
        running.remove(player)
    }
}
