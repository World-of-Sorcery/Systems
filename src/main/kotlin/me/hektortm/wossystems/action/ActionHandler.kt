package me.hektortm.wossystems.action

import me.hektortm.wosCore.Utils
import me.hektortm.wosCore.discord.DiscordLog
import me.hektortm.wosCore.discord.DiscordLogger
import me.hektortm.wosCore.net.ServerConnect
import me.hektortm.wossystems.WoSSystems
import me.hektortm.wossystems.database.DAOHub
import me.hektortm.wossystems.placeholder.Maths
import me.hektortm.wossystems.placeholder.PlaceholderResolver
import me.hektortm.wossystems.systems.chat.NetworkStaffAlerts
import me.hektortm.wossystems.systems.cscreens.CscreenRules
import me.hektortm.wossystems.systems.debug.DebugFormat
import me.hektortm.wossystems.systems.interactions.model.InteractionKey
import me.hektortm.wossystems.systems.timers.TimerActions
import me.hektortm.wossystems.util.Operations
import net.kyori.adventure.text.Component
import net.kyori.adventure.text.event.ClickCallback
import net.kyori.adventure.text.event.ClickEvent
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer
import org.bukkit.Bukkit
import org.bukkit.ChatColor
import org.bukkit.entity.Player
import java.time.Duration
import java.util.Locale
import java.util.function.Function
import java.util.logging.Level
import java.util.regex.Pattern

/**
 * Parses and executes action strings for the interaction, GUI, dialog, and
 * loot-table systems.
 *
 * Action strings use a keyword-based DSL, for example:
 * `send_message &aHello!`, `sudo warp home`,
 * `cooldown give @p my_cooldown %local%`, `eco give @p coins 100`.
 * Unknown strings that do not match any keyword are dispatched as console
 * commands.
 *
 * A hard-coded [COMMAND_BLACKLIST] prevents players from abusing
 * `sudo` to run dangerous commands. Violations are logged to the audit
 * log and to Discord.
 *
 * @param hub the DAO hub used to access cooldown and economy persistence
 */
class ActionHandler(private val hub: DAOHub) {
    private val plugin: WoSSystems = WoSSystems.getPlugin(WoSSystems::class.java)
    private val resolver: PlaceholderResolver = plugin.placeholderResolver

    /** Categorises the origin of an action execution for audit-log purposes. */
    enum class SourceType(val type: String) {
        INTERACTION("interaction"),
        GUI("gui"),
        DIALOG("dialog"),
        CSCREEN("cscreen"),
        CRECIPE("crecipe"),
        LOOTTABLE("loottable"),
        QUEST("quest"),
        MAIL("mail"),
        SPELL("spell"),
        TIMER("timer"),
    }

    /**
     * Iterates through each action string and executes it for the given player.
     *
     * Supported action keywords (first token):
     * - `send_message` — sends a colour-formatted chat message; `[text](interaction:id)`,
     *   `[text](action:command)` and `[text](url:link)` make a part of it clickable
     * - `sudo` — dispatches a command as the player, checked against the blacklist
     * - `wait <time>` — runs the rest of the list later (`500ms`, `2s`, `40t`; a bare number is ms)
     * - `empty_line` — sends a blank chat line
     * - `cooldown give|remove @p <id> [%local%]` — starts / removes a cooldown; `%local%`: only at
     *   the bound block / NPC (`key`)
     * - `send_actionbar` — sends an action-bar message
     * - `send_title` — sends a title/subtitle pair (delimiter `-s`)
     * - `play_sound <sound> <volume> <pitch>` — plays a sound at the player's location
     * - `eco give|take|set|reset @p <currency> <amount>` — changes the player's balance (logged with this source)
     * - `close_gui` — closes the player's open inventory
     * - `background <glyph|default>` — changes the background of the GUI the player has open
     * - `server connect @p <hub|backend|staging|live>` — sends the player to that server through the proxy
     *   (an unknown server is logged and skipped)
     * - anything else — dispatched as a console command (async for [SourceType.DIALOG])
     *
     * Placeholders ([PlaceholderResolver]) are filled in first, in every action.
     *
     * @param sourceID the specific source identifier (interaction/GUI/dialog ID)
     * @param key      the [InteractionKey] scoping local cooldowns; may be `null` when not applicable
     */
    fun executeActions(player: Player, actions: List<String>, sourceType: SourceType, sourceID: String?, key: InteractionKey?) {
        executeActions(player, actions, sourceType, sourceID, key, null)
    }

    /**
     * As [executeActions].
     *
     * @param detail what in the source the actions belong to (an interaction's
     *               row, a GUI's slot and click), shown to a player in debug mode
     */
    fun executeActions(player: Player, actions: List<String>, sourceType: SourceType, sourceID: String?, key: InteractionKey?, detail: String?) {
        executeActions(player, actions, sourceType, sourceID, key, detail, null)
    }

    /**
     * As [executeActions], for the commands of a custom screen's button.
     *
     * @param inputs what the player typed and picked on the screen, by input key:
     *               `{input.<key>}` in an action becomes that value. The values are
     *               put in after the placeholders, so they are never read as one. Null
     *               when the actions are not a screen's.
     */
    fun executeActions(
        player: Player,
        actions: List<String>,
        sourceType: SourceType,
        sourceID: String?,
        key: InteractionKey?,
        detail: String?,
        inputs: Map<String, String>?,
    ) {
        val debugging = plugin.debugMode.isOn(player)
        if (debugging) player.sendMessage(DebugFormat.header(sourceType.type, sourceID, detail, key?.key))
        run(player, actions, 0, sourceType, sourceID, key, debugging, inputs)
    }

    /**
     * Runs the actions from `from` on. A `wait` stops here and
     * schedules the rest for later (never by sleeping: this is the server thread).
     */
    @Suppress("DEPRECATION") // sendTitle / sendActionBar with legacy texts, as before
    private fun run(
        player: Player,
        actions: List<String>,
        from: Int,
        sourceType: SourceType,
        sourceID: String?,
        key: InteractionKey?,
        debugging: Boolean,
        inputs: Map<String, String>?,
    ) {
        for (i in from until actions.size) {
            // Strip surrounding quotes that may be stored in the DB
            var cmd = actions[i].trim { it <= ' ' }
            if (cmd.startsWith("\"") && cmd.endsWith("\"") && cmd.length >= 2) {
                cmd = cmd.substring(1, cmd.length - 1)
            }
            val written = cmd
            // Calculations again once the inputs are in: {{input.amount} * 2}.
            cmd = Maths.fill(CscreenRules.fillInputs(resolver.resolvePlaceholders(cmd, player, key), inputs))!!
            val parsedCommand = cmd.replace("@p", player.name)
            if (debugging) player.sendMessage(DebugFormat.command(written, parsedCommand))
            // "mail send {leaderboard.uuid:b:3} gold" with no third place must not run with the player word missing.
            if (hasEmptyLeaderboardTarget(written) { token -> resolver.resolvePlaceholders(token, player, key) }) {
                plugin.writeLog("ActionHandler", Level.WARNING, "skipped (a leaderboard rank in it is empty): $written")
                plugin.debugMode.tell(player, DebugFormat.note("skipped: a leaderboard rank in it is empty"))
                continue
            }
            if (cmd.startsWith("send_message")) {
                val message = argument(cmd, "send_message")
                if (ClickableMessage.hasLinks(message)) {
                    player.sendMessage(clickable(player, message, sourceType, sourceID, key))
                } else {
                    player.sendMessage(Utils.parseColorCodeString(message))
                }
                continue
            }
            val wait = waitTicks(cmd)
            if (wait >= 0) {
                if (wait == 0L) {
                    plugin.writeLog("ActionHandler", Level.WARNING, "wait action without a readable time (e.g. 'wait 2s'): $cmd")
                    continue
                }
                val next = i + 1
                Bukkit.getScheduler().runTaskLater(plugin, Runnable {
                    if (player.isOnline) run(player, actions, next, sourceType, sourceID, key, debugging, inputs)
                }, wait)
                return
            }
            if (cmd == "sudo" || cmd.startsWith("sudo ")) {
                // The command as the player types it, without the slash (and with @p as their name).
                var command = argument(parsedCommand, "sudo")
                if (command.startsWith("/")) command = command.substring(1)
                if (command.isBlank()) {
                    plugin.writeLog("ActionHandler", Level.WARNING, "sudo action missing argument: $cmd")
                    continue
                }
                if (!mayRun(player, command, true, sourceType.type + " " + sourceID)) return
                val asPlayer = command
                Bukkit.getScheduler().runTask(plugin, Runnable { Bukkit.dispatchCommand(player, asPlayer) })
                continue
            }
            if (cmd.startsWith("empty_line")) {
                // A space, not "": the server still sends an empty line, but newer clients
                // (and ViaVersion for them) show nothing for it.
                player.sendMessage(" ")
                continue
            }
            // cooldown give|remove @p <id> [%local%]
            if (cmd == "cooldown" || cmd.startsWith("cooldown ")) {
                val cooldown = cooldownAction(cmd)
                if (cooldown == null) {
                    plugin.writeLog("ActionHandler", Level.WARNING, "cooldown action must be 'cooldown give|remove @p <id> [%local%]': $cmd")
                } else {
                    runCooldown(player, cooldown, key)
                }
                continue
            }
            // timer start|stop|cancel @p <id>
            if (cmd == "timer" || cmd.startsWith("timer ")) {
                val timer = timerAction(cmd)
                if (timer == null) {
                    plugin.writeLog("ActionHandler", Level.WARNING, "timer action must be 'timer start|stop|cancel @p <id>': $cmd")
                } else {
                    TimerActions.run(hub.timerDAO, player, timer.verb, timer.id, key)
                }
                continue
            }
            // leaderboard lock|unlock|reset|end <id>: sent off the main thread, the list goes on at once.
            if (cmd == "leaderboard" || cmd.startsWith("leaderboard ")) {
                val board = leaderboardAction(cmd)
                if (board == null) {
                    plugin.writeLog("ActionHandler", Level.WARNING, "leaderboard action must be 'leaderboard lock|unlock|reset|end <id>': $cmd")
                } else if (!plugin.leaderboardActions.run(board.verb, board.id)) {
                    plugin.writeLog("ActionHandler", Level.WARNING, "leaderboard action for an unknown leaderboard: " + board.id)
                    plugin.debugMode.tell(player, DebugFormat.note("unknown leaderboard " + board.id))
                }
                continue
            }
            if (cmd.startsWith("send_actionbar")) {
                player.sendActionBar(Utils.parseColorCodeString(argument(cmd, "send_actionbar")))
                continue
            }
            if (cmd.startsWith("send_title")) {
                val parts = argument(cmd, "send_title").split(" -s ", limit = 2)
                val subtitle = if (parts.size > 1) parts[1] else ""
                player.sendTitle(Utils.parseColorCodeString(parts[0]), Utils.parseColorCodeString(subtitle), 10, 70, 20)
                continue
            }
            if (cmd.startsWith("play_sound")) {
                val parts = splitWords(cmd)
                if (parts.size < 4) {
                    plugin.writeLog("ActionHandler", Level.WARNING, "play_sound action missing arguments: $cmd")
                    continue
                }
                val soundName = parts[1]
                val volume = java.lang.Float.parseFloat(parts[2])
                val pitch = java.lang.Float.parseFloat(parts[3])
                player.playSound(player.location, soundName, volume, pitch)
                continue
            }
            if (cmd.startsWith("eco")) {
                val parts = splitWords(cmd)
                if (parts.size < 5) {
                    plugin.writeLog("ActionHandler", Level.WARNING, "eco action missing arguments: $cmd")
                    continue
                }
                // eco give|take|set|reset @p <currency> <amount> — applied to the acting
                // player and logged with this interaction/dialog as the source.
                val actionType = parts[1]
                val currency = parts[3]
                val amount = Integer.parseInt(parts[4])
                val op = when (actionType.lowercase(Locale.ROOT)) {
                    "give" -> Operations.GIVE
                    "take" -> Operations.TAKE
                    "set" -> Operations.SET
                    "reset" -> Operations.RESET
                    else -> null
                }
                if (op == null) {
                    plugin.writeLog("ActionHandler", Level.WARNING, "unknown eco action: $cmd")
                    continue
                }
                plugin.ecoManager.modifyCurrency(player.uniqueId, currency, amount.toLong(), op, sourceType.type, sourceID)
                continue
            }
            if (cmd.startsWith("close_gui")) {
                player.closeInventory()
                continue
            }
            // server connect <player|@p> <server>: ask the proxy to move the acting player.
            // Not a console command, so it does not go through mayRun.
            if (ServerConnectAction.isServerAction(cmd)) {
                val connect = ServerConnectAction.parse(cmd)
                if (connect == null) {
                    plugin.writeLog("ActionHandler", Level.WARNING, "server action must be 'server connect <player|@p> <hub|backend|staging|live>': $cmd")
                } else if (Bukkit.isPrimaryThread()) {
                    ServerConnect.send(player, connect.server)
                } else {
                    // Dialog actions can run off the main thread; a plugin message must go out on it.
                    Bukkit.getScheduler().runTask(plugin, Runnable { ServerConnect.send(player, connect.server) })
                }
                continue
            }

            // background <glyph|default>: change the open GUI's background. Not a console command.
            if (cmd == "background" || cmd.startsWith("background ")) {
                val glyph = argument(cmd, "background").trim { it <= ' ' }
                if (glyph.isEmpty()) {
                    plugin.writeLog("ActionHandler", Level.WARNING, "background action needs a glyph id or 'default': $cmd")
                } else if (Bukkit.isPrimaryThread()) {
                    plugin.guiManager.setBackground(player, glyph)
                } else {
                    Bukkit.getScheduler().runTask(plugin, Runnable { plugin.guiManager.setBackground(player, glyph) })
                }
                continue
            }

            if (!mayRun(player, parsedCommand, false, sourceType.type + " " + sourceID)) return
            if (sourceType == SourceType.DIALOG) {
                Bukkit.getScheduler().runTask(plugin, Runnable { Bukkit.dispatchCommand(Bukkit.getConsoleSender(), parsedCommand) })
            } else {
                Bukkit.dispatchCommand(Bukkit.getConsoleSender(), parsedCommand)
            }
        }
    }

    /** A `leaderboard` action: lock, unlock, reset or end a board (the realm's, not the player's). */
    @JvmRecord
    data class LeaderboardAction(val verb: String, val id: String)

    /** A `timer` action: start, stop or cancel the acting player's timer. */
    @JvmRecord
    data class TimerAction(val verb: String, val id: String)

    /** A `cooldown` action: start (give) or remove the cooldown, everywhere or only at this binding (local). */
    @JvmRecord
    data class CooldownAction(val give: Boolean, val id: String, val local: Boolean)

    /**
     * Starts or removes a cooldown. A local one belongs to the bound block or
     * NPC the actions run at, so it needs one (an interaction's actions; not a
     * GUI's). Starting runs the cooldown's start interaction, as the GUI's
     * cooldown field and `/cooldown give` do.
     */
    private fun runCooldown(player: Player, c: CooldownAction, key: InteractionKey?) {
        if (c.local && key == null) {
            plugin.writeLog("ActionHandler", Level.WARNING, "local cooldown " + c.id + " skipped: only an interaction's actions have a block / NPC to scope it to")
            plugin.debugMode.tell(player, DebugFormat.note("local cooldown skipped: no bound block / NPC here"))
            return
        }
        if (!c.give) {
            if (c.local) hub.cooldownDAO.removeLocalCooldown(player, c.id, key) else hub.cooldownDAO.removeCooldown(player, c.id)
            return
        }
        if (c.local) hub.cooldownDAO.giveLocalCooldown(player, c.id, key) else hub.cooldownDAO.giveCooldown(player, c.id)
        val start = hub.cooldownDAO.getCooldown(c.id)?.start_interaction
        if (!start.isNullOrBlank()) plugin.interactionManager.triggerInteraction(start, player, if (c.local) key else null)
    }

    /**
     * A message with clickable parts ([ClickableMessage]). A part keeps
     * the colours active before it. The click is handled here on the server (no
     * command the player would need a permission for, and none they can forge);
     * it works once unless set to repeat, for [CLICK_LIFETIME], and not
     * after the player logged out.
     */
    @Suppress("DEPRECATION") // ChatColor.getLastColors: the legacy colour codes the texts use
    private fun clickable(player: Player, message: String, sourceType: SourceType, sourceID: String?, key: InteractionKey?): Component {
        var out: Component = Component.empty()
        var colours = ""
        for (part in ClickableMessage.parse(message)) {
            val text = colours + Utils.parseColorCodeString(part.text)
            val piece = LegacyComponentSerializer.legacySection().deserialize(text)
            val link = part.link
            val click = if (link == null) null else clickEvent(player, link, sourceType, sourceID, key)
            out = out.append(if (click == null) piece else piece.clickEvent(click))
            colours = ChatColor.getLastColors(text)
        }
        return out
    }

    /** What clicking the link does; null if it can't do anything (a link that isn't a web address). */
    private fun clickEvent(player: Player, link: ClickableMessage.Link, sourceType: SourceType, sourceID: String?, key: InteractionKey?): ClickEvent? {
        if (link.kind == ClickableMessage.Kind.URL) {
            val url = link.target
            return if (url.startsWith("https://") || url.startsWith("http://")) ClickEvent.openUrl(url) else null
        }
        val options = ClickCallback.Options.builder()
            .uses(if (link.repeat) ClickCallback.UNLIMITED_USES else 1)
            .lifetime(CLICK_LIFETIME)
            .build()
        return ClickEvent.callback({
            if (Bukkit.getPlayer(player.uniqueId) !== player) return@callback // logged out since
            if (link.kind == ClickableMessage.Kind.INTERACTION) {
                plugin.interactionManager.triggerInteraction(link.target, player, key)
            } else {
                executeActions(player, listOf(link.target), sourceType, sourceID, key, "chat click")
            }
        }, options)
    }

    /**
     * Whether a command that content (a GUI, an interaction, a quest …) holds
     * may run for this player. A blacklisted command is refused and recorded
     * where it is still found later: the server log and Discord's warning
     * channel, and staff online who get warnings see it. A permission command
     * run by the console is allowed (content may grant permissions) but logged.
     *
     * @param asPlayer true if the player runs it (sudo), false for the console
     * @param source   where the command is set up, e.g. `"gui bank"`
     */
    fun mayRun(player: Player, command: String, asPlayer: Boolean, source: String): Boolean {
        val runner = if (asPlayer) "sudo" else "console"
        val who = player.name + " (" + player.uniqueId + ")" + if (player.isOp) ", an operator" else ""
        if (if (asPlayer) isBlockedCommand(command) else isBlockedConsoleCommand(command)) {
            val message = "Blocked $runner command '$command' for $who. It is set up in $source: remove it there."
            plugin.writeLog("ActionHandler", Level.WARNING, message)
            DiscordLogger.log(DiscordLog(Level.WARNING, plugin, "AH:command-blocked", message, null))
            val warning = player.name + " Tried to execute: " + command + " | Source: " + source
            plugin.logManager.sendWarning(warning)
            // Staff on the other servers see it too (no-op without Redis).
            NetworkStaffAlerts.publish(plugin.core.network(), warning)
            return false
        }
        if (!asPlayer && isPermissionCommand(command)) {
            val message = "Console permission command '$command' run for $who, set up in $source."
            plugin.writeLog("ActionHandler", Level.INFO, message)
            DiscordLogger.log(DiscordLog(Level.INFO, plugin, "AH:permission-command", message, null))
        }
        return true
    }

    companion object {
        // TODO: move to config.yml under 'blocked-commands' key for runtime configurability
        // Commands sudo never runs: a player with rights (an op, an admin) clicking the
        // item would otherwise hand them out without knowing.
        private val COMMAND_BLACKLIST = listOf(
            // operator and permissions (as PERMISSION_COMMANDS)
            "op", "deop", "lp", "luckperms", "lpb", "lpv", "perm", "perms", "permission", "permissions", "pex",
            // the server itself
            "stop", "restart", "reload", "rl", "whitelist", "save-off", "function",
            // bans and kicks
            "ban", "ban-ip", "pardon", "pardon-ip", "kick",
            // game modes
            "gamemode", "defaultgamemode", "gmc", "gms", "gma", "gmsp",
        )

        // Commands the console never runs for content: whoever may edit a GUI or an
        // interaction would otherwise hold the server. Content may still grant
        // permissions (PERMISSION_COMMANDS), which is logged. "wos" (wos sendall) is the
        // release run's: content must not empty a server. "save-off" / "save-on": an
        // unsaved live loses everything since at a crash, and a "save-on" on staging
        // during a release snapshot breaks the copy (the agent turns saving off for it).
        private val CONSOLE_BLACKLIST = listOf("op", "deop", "stop", "restart", "reload", "rl", "whitelist", "wos", "save-off", "save-on")
        private val PERMISSION_COMMANDS = listOf("lp", "luckperms", "lpb", "lpv", "perm", "perms", "permission", "permissions", "pex")

        /** A leaderboard token that names a player: `{leaderboard.name|uuid:<id>:<rank>}`. */
        private val LEADERBOARD_TARGET: Pattern = Pattern.compile("\\{leaderboard\\.(?:name|uuid):[A-Za-z0-9_.:/-]+}")

        /** How long a clickable part of a message can be clicked. */
        private val CLICK_LIFETIME: Duration = Duration.ofMinutes(10)

        private val WAIT_TIME: Pattern = Pattern.compile("(\\d+(?:\\.\\d+)?)(ms|s|t)?")
        private val WHITESPACE = Regex("\\s+")

        /** Java's `split("\\s+")`: trailing empty parts dropped (the action lines' length checks rely on it). */
        private fun splitWords(s: String): List<String> = s.split(WHITESPACE).dropLastWhile { it.isEmpty() }

        /**
         * Whether `written` names a player through a leaderboard rank that
         * `resolve` fills in as empty (nobody holds it). Such an action is skipped.
         */
        @JvmStatic
        fun hasEmptyLeaderboardTarget(written: String, resolve: Function<String, String?>): Boolean {
            if (!written.contains("{leaderboard.")) return false
            val m = LEADERBOARD_TARGET.matcher(written)
            while (m.find()) {
                val value = resolve.apply(m.group())
                if (value != null && value.isBlank()) return true
            }
            return false
        }

        /** `leaderboard lock|unlock|reset|end <id>` as an action, or null if it isn't one. */
        @JvmStatic
        fun leaderboardAction(cmd: String): LeaderboardAction? {
            val parts = splitWords(cmd.trim { it <= ' ' })
            if (parts.size < 3 || parts[0] != "leaderboard") return null
            val verb = parts[1].lowercase(Locale.ROOT)
            if (verb !in setOf("lock", "unlock", "reset", "end")) return null
            return LeaderboardAction(verb, parts[2])
        }

        /**
         * `timer start|stop|cancel @p <id>` as an action, or null if it isn't
         * one. The player word is ignored: it is always the acting player.
         */
        @JvmStatic
        fun timerAction(cmd: String): TimerAction? {
            val parts = splitWords(cmd.trim { it <= ' ' })
            if (parts.size < 4 || parts[0] != "timer") return null
            val verb = parts[1].lowercase(Locale.ROOT)
            if (verb != "start" && verb != "stop" && verb != "cancel") return null
            return TimerAction(verb, parts[3])
        }

        /**
         * `cooldown give|remove @p <id> [%local%]` as an action, or null if
         * it isn't one. The player word is ignored: it is always the acting player.
         */
        @JvmStatic
        fun cooldownAction(cmd: String): CooldownAction? {
            val parts = splitWords(cmd.trim { it <= ' ' })
            if (parts.size < 4 || parts[0] != "cooldown") return null
            val give = parts[1].equals("give", ignoreCase = true)
            if (!give && !parts[1].equals("remove", ignoreCase = true)) return null
            val local = parts.size > 4 && parts[4].equals("%local%", ignoreCase = true)
            return CooldownAction(give, parts[3], local)
        }

        /**
         * How long a `wait` action waits, in ticks (20 a second): `wait
         * 500ms`, `wait 2s`, `wait 40t`; a bare number is milliseconds.
         * At least one tick. 0 if the time can't be read, -1 if the action isn't a wait.
         */
        @JvmStatic
        fun waitTicks(cmd: String): Long {
            if (cmd != "wait" && !cmd.startsWith("wait ")) return -1
            val time = WAIT_TIME.matcher(argument(cmd, "wait").trim { it <= ' ' }.lowercase(Locale.ROOT))
            if (!time.matches()) return 0
            val amount = java.lang.Double.parseDouble(time.group(1))
            val ticks = when (time.group(2) ?: "ms") {
                "s" -> amount * 20
                "t" -> amount
                else -> amount / 50
            }
            return if (amount <= 0) 0 else maxOf(1L, Math.round(ticks))
        }

        /**
         * Whether `sudo` refuses a command: its name (without `/` or a
         * `namespace:`) is on the blacklist. Only the name counts, so
         * `shop` or `gui open` aren't caught by `op`. The command
         * behind an `execute … run` is checked too.
         */
        @JvmStatic
        fun isBlockedCommand(command: String): Boolean = isOneOf(command, COMMAND_BLACKLIST)

        /** Whether a command run by the console is refused: operator rights and the server itself. */
        @JvmStatic
        fun isBlockedConsoleCommand(command: String): Boolean = isOneOf(command, CONSOLE_BLACKLIST)

        /** Whether the command changes permissions (LuckPerms and the like). */
        @JvmStatic
        fun isPermissionCommand(command: String): Boolean = isOneOf(command, PERMISSION_COMMANDS)

        /**
         * Whether the command word, or the word after any `run` anywhere in the line (quoted or
         * not, so an `execute … run` can't hide one behind a quoted `" run "`), is one of
         * names, each without a leading `/` or a `namespace:`. Words are split at control
         * characters and Unicode spaces. A rare harmless line (`say run op`) is caught too.
         * The API's console has the same rule (api/internal/servers/blacklist.go): keep them in step.
         */
        private fun isOneOf(command: String, names: List<String>): Boolean {
            val words = words(command)
            words.removeIf { it == "/" } // a bare "/" is no word: in "/ op x" the command word is "op"
            for (i in words.indices) {
                if (i > 0 && commandName(words[i - 1]) != "run") continue
                if (names.contains(commandName(words[i]))) return true
            }
            return false
        }

        /** A word as a command name: lower case, without one leading `/` or a `namespace:`. */
        private fun commandName(word: String): String {
            var name = word.lowercase(Locale.ROOT)
            if (name.startsWith("/")) name = name.substring(1)
            return name.substring(name.lastIndexOf(':') + 1)
        }

        /** The words of a line, split at control characters and every kind of Unicode space. */
        private fun words(line: String): MutableList<String> {
            val out = ArrayList<String>()
            val word = StringBuilder()
            line.codePoints().forEach { c ->
                if (Character.isISOControl(c) || Character.isWhitespace(c) || Character.isSpaceChar(c)) {
                    if (word.isNotEmpty()) {
                        out.add(word.toString())
                        word.setLength(0)
                    }
                } else {
                    word.appendCodePoint(c)
                }
            }
            if (word.isNotEmpty()) out.add(word.toString())
            return out
        }

        /** What follows the action's keyword (`"send_message &aHi"` → `"&aHi"`). */
        @JvmStatic
        fun argument(cmd: String, keyword: String): String =
            if (cmd.length > keyword.length) cmd.substring(keyword.length).trimStart { Character.isWhitespace(it) } else ""
    }
}
