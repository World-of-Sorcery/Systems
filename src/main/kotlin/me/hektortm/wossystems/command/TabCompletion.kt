package me.hektortm.wossystems.command

import org.bukkit.command.CommandSender
import java.util.Locale
import java.util.function.Function

/**
 * Tab completion for every command: the sub-command names the sender may use, then the
 * arguments the chosen sub-command declares ([SubCommand.arguments]).
 *
 * A command class implements `TabCompleter` and passes its sub-command map to
 * [complete] (map form); a command without sub-commands passes its arguments to
 * [complete] (list form).
 */
object TabCompletion {

    /** More than this is not sent to the client; typing further narrows the list. */
    const val MAX_SUGGESTIONS = 60

    @Volatile
    private var source: Function<String, Collection<String>?> = Function { listOf() }

    /** Sets where content ids come from (the content stores); called once when the plugin starts. */
    @JvmStatic
    fun contentSource(source: Function<String, Collection<String>?>) {
        this.source = source
    }

    @JvmStatic
    fun contentIds(type: String): Collection<String> = source.apply(type) ?: listOf()

    /** For a command with sub-commands; `args` is what Bukkit hands to the completer. */
    @JvmStatic
    fun complete(subCommands: Map<String, SubCommand>, sender: CommandSender, args: Array<String>): List<String> {
        if (args.isEmpty()) return listOf()
        if (args.size == 1) {
            val names = ArrayList<String>()
            for ((key, value) in subCommands) {
                if (allowed(sender, value)) names.add(key)
            }
            return matching(names, args[0])
        }
        val subCommand = subCommands[args[0].lowercase(Locale.ROOT)]
        if (subCommand == null || !allowed(sender, subCommand)) return listOf()
        return complete(subCommand.arguments(), sender, args, 1)
    }

    /** For a command without sub-commands: `arguments` are its arguments in order. */
    @JvmStatic
    fun complete(arguments: List<TabArg>, sender: CommandSender, args: Array<String>): List<String> =
        complete(arguments, sender, args, 0)

    private fun complete(arguments: List<TabArg>, sender: CommandSender, args: Array<String>, skipped: Int): List<String> {
        val index = args.size - 1 - skipped
        if (index < 0 || index >= arguments.size) return listOf()
        return matching(arguments[index].options(sender), args[args.size - 1])
    }

    private fun allowed(sender: CommandSender, subCommand: SubCommand): Boolean {
        val permission = subCommand.permission
        return permission == null || sender.hasPermission(permission.permission)
    }

    /** The options that start with the typed text (any case), sorted, at most [MAX_SUGGESTIONS]. */
    @JvmStatic
    fun matching(options: Collection<String?>, typed: String): List<String> {
        val start = typed.lowercase(Locale.ROOT)
        val found = ArrayList<String>()
        for (option in options) {
            if (option != null && option.lowercase(Locale.ROOT).startsWith(start)) {
                found.add(option)
            }
        }
        found.sortWith(String.CASE_INSENSITIVE_ORDER)
        return if (found.size > MAX_SUGGESTIONS) ArrayList(found.subList(0, MAX_SUGGESTIONS)) else found
    }
}
