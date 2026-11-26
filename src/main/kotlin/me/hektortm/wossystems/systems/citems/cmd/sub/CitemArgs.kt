package me.hektortm.wossystems.systems.citems.cmd.sub

/** The arguments of giving and removing custom items: `<player> <id> [amount]`. */
object CitemArgs {

    /** The amount (1 when left out), or null when the arguments are no `<player> <id> [amount]`. */
    @JvmStatic
    fun amount(args: Array<String>): Int? {
        if (args.size < 2 || args.size > 3) return null
        if (args.size == 2) return 1
        return args[2].toIntOrNull()
    }
}
