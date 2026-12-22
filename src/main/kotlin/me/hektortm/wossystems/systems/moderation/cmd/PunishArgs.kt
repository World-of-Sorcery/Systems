package me.hektortm.wossystems.systems.moderation.cmd

import me.hektortm.wossystems.systems.moderation.EntryKind
import me.hektortm.wossystems.systems.moderation.PunishTime

/** What was typed after /note, /warn, /kick, /mute or /ban. */
sealed interface PunishArgs {
    data class Ok(val player: String, val time: PunishTime?, val reason: String) : PunishArgs
    data object Usage : PunishArgs

    /** A mute or ban whose second word is no time: refused, there is no silent default. */
    data class BadTime(val given: String) : PunishArgs

    companion object {
        /** `<player> <reason…>`; a mute or ban `<player> <time|perm> <reason…>`. */
        fun parse(kind: EntryKind, args: Array<String>): PunishArgs {
            if (args.size < 2) return Usage
            if (kind != EntryKind.MUTE && kind != EntryKind.BAN) return Ok(args[0], null, args.drop(1).joinToString(" "))
            val time = PunishTime.parse(args[1]) ?: return BadTime(args[1])
            return if (args.size < 3) Usage else Ok(args[0], time, args.drop(2).joinToString(" "))
        }
    }
}
