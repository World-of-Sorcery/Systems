package me.hektortm.wossystems.systems.moderation.cmd

import me.hektortm.wosCore.Utils
import me.hektortm.wosCore.api.ApiException
import me.hektortm.wossystems.permission.PermissionUtil
import me.hektortm.wossystems.permission.Permissions
import me.hektortm.wossystems.systems.moderation.ModerationClient
import me.hektortm.wossystems.systems.moderation.ModerationEntry
import org.bukkit.command.CommandSender
import org.bukkit.command.ConsoleCommandSender
import org.bukkit.command.RemoteConsoleCommandSender
import org.bukkit.entity.Player
import java.util.UUID
import java.util.concurrent.CompletableFuture
import java.util.concurrent.Executor
import java.util.logging.Logger

/** What the moderation commands share: who may use them, finding the player, the API's answer and its errors. */
class ModerationCalls(
    val client: ModerationClient,
    private val apply: (ModerationEntry) -> Unit,
    private val uuidOf: (String) -> CompletableFuture<UUID>,
    private val onMain: Executor,
    private val log: Logger,
) {

    /** Staff with the node, or the console. A command block is neither: nobody would stand behind its punishment. */
    fun mayUse(sender: CommandSender, node: Permissions): Boolean {
        if (sender !is Player && sender !is ConsoleCommandSender && sender !is RemoteConsoleCommandSender) {
            Utils.error(sender, LANG, "error.sender")
            return false
        }
        return PermissionUtil.hasPermission(sender, node)
    }

    /** Writes an entry about the named player, applies it here and confirms it to the sender with `done`. */
    fun write(sender: CommandSender, playerName: String, done: String, call: (UUID, UUID?) -> CompletableFuture<ModerationEntry>) {
        val actor = (sender as? Player)?.uniqueId
        withPlayer(sender, playerName, "error.unsure", { call(it, actor) }) { entry ->
            apply(entry)
            Utils.success(sender, LANG, done, "%player%", entry.playerName, "%id%", entry.id.toString())
        }
    }

    /** Finds the player (anyone who ever joined), asks the API, and hands its answer over on the main thread. `noAnswer`: the text without one. */
    fun <T> withPlayer(sender: CommandSender, playerName: String, noAnswer: String, call: (UUID) -> CompletableFuture<T>, then: (T) -> Unit) {
        uuidOf(playerName).thenCompose(call).whenComplete { answer, err ->
            onMain.execute { if (err == null) then(answer) else failed(sender, playerName, noAnswer, err) }
        }
    }

    private fun failed(sender: CommandSender, playerName: String, noAnswer: String, err: Throwable) {
        val api = generateSequence(err) { it.cause }.filterIsInstance<ApiException>().firstOrNull()
        val code = api?.code()?.takeIf { it in KNOWN_ERRORS }
        if (code == null) log.warning("[Moderation] a command about $playerName failed: ${api?.message ?: err}")
        val key = when {
            code != null -> "error.$code"
            api != null && api.status() in 400..499 -> "error.failed"
            else -> noAnswer // it may have been done all the same
        }
        Utils.error(sender, LANG, key, "%player%", playerName)
    }

    companion object {
        const val LANG = "moderation"

        /** The API's refusals that have a text of their own. */
        val KNOWN_ERRORS = setOf(
            "player_not_found", "player_exempt", "self_punish", "self_revoke", "would_shorten", "not_active", "reason_too_long", "invalid_duration", "luckperms_unavailable",
        )
    }
}
