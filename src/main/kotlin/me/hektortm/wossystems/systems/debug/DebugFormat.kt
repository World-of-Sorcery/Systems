package me.hektortm.wossystems.systems.debug

/**
 * The texts debug mode shows, without touching the server: the chat lines about
 * a list of commands that ran, the line added to a GUI item's lore, and the
 * label above a bound interaction.
 */
object DebugFormat {

    const val PREFIX = "§8[debug] "
    private const val SEPARATOR = " · "

    /**
     * The line above a list of commands: where they come from, e.g.
     * `interaction shop_keeper · row 2 · npc:12`. Empty details are left out.
     */
    @JvmStatic
    fun header(source: String?, id: String?, vararg details: String?): String {
        val out = StringBuilder(PREFIX).append("§e").append(source).append(' ').append(id).append("§7")
        for (detail in details) {
            if (!detail.isNullOrBlank()) out.append(SEPARATOR).append(detail)
        }
        return out.toString()
    }

    /**
     * One command: as written, and as it ran if filling in the placeholders
     * and `@p` changed it. Colour codes are shown, not applied.
     */
    @JvmStatic
    fun command(written: String, run: String): String {
        val line = PREFIX + "§7  " + visible(written)
        return if (written == run) line else line + " §8→ §f" + visible(run)
    }

    /** A remark under a header: a skipped row, where a click led … */
    @JvmStatic
    fun note(text: String?): String = PREFIX + "§7  " + text

    /**
     * One condition of a row and whether the player meets it: green ✔ or red ✘,
     * the condition as set up, and what it found for the player if known, e.g.
     * `✘ has_stats_greater_than kills 10 (is 6)`.
     */
    @JvmStatic
    fun condition(name: String?, value: String?, parameter: String?, met: Boolean, actual: String?): String {
        val out = StringBuilder(PREFIX).append(if (met) "§a  ✔ " else "§c  ✘ ").append(name)
        if (!value.isNullOrBlank()) out.append(' ').append(value)
        if (!parameter.isNullOrBlank()) out.append(' ').append(parameter)
        if (!actual.isNullOrBlank()) out.append(" §7(").append(actual).append(')')
        return out.toString()
    }

    /** The lore line of a GUI item: which slot it is and which of the slot's configs shows. */
    @JvmStatic
    fun guiItem(slot: Int, config: String?): String = "§8slot $slot${SEPARATOR}config $config"

    /** The label above a bound block / NPC: the interaction and what it is bound to. */
    @JvmStatic
    fun label(interactionId: String?, binding: String?): String = "§e$interactionId\n§7$binding"

    private fun visible(text: String): String = text.replace('§', '&')
}
