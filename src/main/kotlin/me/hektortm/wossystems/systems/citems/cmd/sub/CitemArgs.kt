package me.hektortm.wossystems.systems.citems.cmd.sub

import me.hektortm.wossystems.systems.citems.CitemValues
import me.hektortm.wossystems.util.Operations
import java.util.Locale

/** The arguments of giving, removing and changing the values of custom items. */
object CitemArgs {

    /** `/citem value` read: what to do, to whom, which item and value, by how much (0 for reset). */
    data class ValueArgs(val op: Operations, val player: String, val citem: String, val name: String, val amount: Long)

    /** `/citem remove` read: how many, and the value rules a copy must all meet (empty: any copy). */
    data class RemoveArgs(val amount: Int, val rules: List<CitemValues.Rule>)

    private val OPS = mapOf(
        "add" to Operations.GIVE, "take" to Operations.TAKE, "set" to Operations.SET, "reset" to Operations.RESET,
    )

    /** The amount (1 when left out), or null when the arguments are no `<player> <id> [amount]`. */
    fun amount(args: Array<String>): Int? {
        if (args.size < 2 || args.size > 3) return null
        if (args.size == 2) return 1
        return args[2].toIntOrNull()
    }

    /**
     * `<add|take|set|reset> <player> <id> <value> [amount]` (the words after `value`): reset takes
     * no amount, the others need one. Null when the arguments are no such line.
     */
    fun value(args: Array<String>): ValueArgs? {
        if (args.size < 4) return null
        val op = OPS[args[0].lowercase(Locale.ROOT)] ?: return null
        val amount = if (op == Operations.RESET) {
            if (args.size != 4) return null
            0L
        } else {
            if (args.size != 5) return null
            args[4].toLongOrNull() ?: return null
        }
        return ValueArgs(op, args[1], args[2], args[3], amount)
    }

    /**
     * `<player> <id> [amount] [<value><op><number>[,…]]`: rules need the amount before them; several
     * are joined with commas (`classes>=5,exams>=2`). Null when the arguments are no such line.
     */
    fun remove(args: Array<String>): RemoveArgs? {
        if (args.size == 4) {
            val amount = args[2].toIntOrNull() ?: return null
            return RemoveArgs(amount, CitemValues.parseRules(args[3]) ?: return null)
        }
        return RemoveArgs(amount(args) ?: return null, emptyList())
    }
}
