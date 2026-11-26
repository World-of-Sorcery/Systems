package me.hektortm.wossystems.systems.resourcepack

import org.bukkit.event.player.PlayerResourcePackStatusEvent.Status

/** Pure rules for the resource pack: what to do with a client's answer, and which clients are too old. */
object PackRules {

    /** The first protocol version of Minecraft 1.21.8, the oldest client the pack supports. */
    const val MIN_PROTOCOL = 772

    enum class Outcome { NONE, KICK_DECLINED, KICK_FAILED, LOG_FAILED }

    /**
     * What to do with a client's answer. A failure kicks only for the join request (the player
     * has no pack yet); a failed refresh is logged and the player keeps the pack they have.
     *
     * @param joinRequest true while the player has not loaded the pack since joining
     */
    @JvmStatic
    fun onStatus(status: Status?, joinRequest: Boolean): Outcome =
        when (status) {
            null -> Outcome.NONE
            Status.DECLINED -> Outcome.KICK_DECLINED
            Status.FAILED_DOWNLOAD, Status.INVALID_URL, Status.FAILED_RELOAD, Status.DISCARDED ->
                if (joinRequest) Outcome.KICK_FAILED else Outcome.LOG_FAILED
            else -> Outcome.NONE
        }

    /** True for a known protocol below 1.21.8; an unknown protocol (zero or negative) is let through. */
    @JvmStatic
    fun tooOld(protocol: Int): Boolean = protocol > 0 && protocol < MIN_PROTOCOL
}
