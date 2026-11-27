package me.hektortm.wossystems.systems.quests.cmd

import me.hektortm.wosCore.Utils
import me.hektortm.wossystems.command.SubCommand
import me.hektortm.wossystems.command.TabArg
import me.hektortm.wossystems.permission.Permissions
import me.hektortm.wossystems.systems.quests.QuestEngine
import org.bukkit.Bukkit
import org.bukkit.command.CommandSender
import org.bukkit.entity.Player
import java.util.Locale

/** The sub-commands of `/quest`. */
internal object QuestSubs {

    /** `/quest start <player> <id>`: staff and content (`quest start @p <id>` runs as the console). */
    class Start(private val engine: QuestEngine) : SubCommand() {
        override val name = "start"
        override val permission: Permissions? = Permissions.QUEST_ADMIN_START
        override fun arguments(): List<TabArg> = listOf(TabArg.PLAYER, TabArg.content("quests"))

        override fun execute(sender: CommandSender, args: Array<String>) {
            if (args.size < 2) {
                Utils.info(sender, "quests", "error.usage.start")
                return
            }
            val target = Bukkit.getPlayer(args[0])
            if (target == null) {
                Utils.error(sender, "quests", "error.offline", "%player%", args[0])
                return
            }
            val result = engine.start(target, args[1], null)
            if (result == QuestEngine.Start.STARTED) {
                if (sender is Player) Utils.info(sender, "quests", "started-for", "%quest%", engine.title(args[1]), "%player%", target.name)
                return
            }
            // Told to the player too: the console runs this for content (an NPC, a GUI button).
            val key = "error.start." + result.name.lowercase(Locale.ROOT)
            Utils.error(target, "quests", key, "%quest%", engine.title(args[1]))
            if (sender !== target && sender is Player) Utils.error(sender, "quests", key, "%quest%", engine.title(args[1]))
        }
    }

    /** `/quest cancel`: stops the running sequence (its items are given back). */
    class Cancel(private val engine: QuestEngine) : SubCommand() {
        override val name = "cancel"
        override val permission: Permissions? = null

        override fun execute(sender: CommandSender, args: Array<String>) {
            if (sender !is Player) {
                Utils.error(sender, "quests", "error.player-only")
                return
            }
            val seq = engine.runningSequence(sender)
            if (seq == null || !engine.cancel(sender, seq.questId)) {
                Utils.error(sender, "quests", "error.no-sequence")
                return
            }
            Utils.info(sender, "quests", "sequence.cancelled", "%quest%", engine.title(seq.questId))
        }
    }

    /** `/quest abandon <id>`: gives up a repeatable quest (it can be started again). */
    class Abandon(private val engine: QuestEngine) : SubCommand() {
        override val name = "abandon"
        override val permission: Permissions? = null
        override fun arguments(): List<TabArg> = listOf(TabArg.content("quests"))

        override fun execute(sender: CommandSender, args: Array<String>) {
            if (sender !is Player) {
                Utils.error(sender, "quests", "error.player-only")
                return
            }
            if (args.isEmpty()) {
                Utils.info(sender, "quests", "error.usage.abandon")
                return
            }
            val run = engine.runsOf(sender)[args[0]]
            val def = engine.published().firstOrNull { it.id == args[0] }
            if (run == null || !run.running) {
                Utils.error(sender, "quests", "error.not-active", "%quest%", engine.title(args[0]))
                return
            }
            if (def != null && !def.sequence && !def.repeatable()) {
                Utils.error(sender, "quests", "error.cannot-abandon", "%quest%", engine.title(args[0]))
                return
            }
            engine.cancel(sender, args[0])
            Utils.info(sender, "quests", "abandoned", "%quest%", engine.title(args[0]))
        }
    }

    /** `/quest status`: the player's running quests and sequences. */
    class Status(private val engine: QuestEngine) : SubCommand() {
        override val name = "status"
        override val permission: Permissions? = null

        override fun execute(sender: CommandSender, args: Array<String>) {
            if (sender !is Player) {
                Utils.error(sender, "quests", "error.player-only")
                return
            }
            val runs = engine.runsOf(sender).values.filter { it.running }
            if (runs.isEmpty()) {
                Utils.info(sender, "quests", "status.none")
                return
            }
            Utils.info(sender, "quests", "status.header")
            for (r in runs) {
                Utils.info(sender, "quests", if (r.sequence) "status.sequence" else "status.quest", "%quest%", engine.title(r.questId))
            }
        }
    }

    /** `/quest reset <player> <id>`: staff — stops the run and lets the quest be done again. */
    class Reset(private val engine: QuestEngine) : SubCommand() {
        override val name = "reset"
        override val permission: Permissions? = Permissions.QUEST_ADMIN_START
        override fun arguments(): List<TabArg> = listOf(TabArg.PLAYER, TabArg.content("quests"))

        override fun execute(sender: CommandSender, args: Array<String>) {
            if (args.size < 2) {
                Utils.info(sender, "quests", "error.usage.reset")
                return
            }
            val target = Bukkit.getPlayer(args[0])
            if (target == null) {
                Utils.error(sender, "quests", "error.offline", "%player%", args[0])
                return
            }
            engine.reset(target, args[1])
            Utils.info(sender, "quests", "reset", "%quest%", engine.title(args[1]), "%player%", target.name)
        }
    }
}
