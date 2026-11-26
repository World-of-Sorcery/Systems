package me.hektortm.wossystems.systems.mail.cmd.sub

import me.hektortm.wosCore.Utils
import me.hektortm.wosCore.api.ApiException
import me.hektortm.wossystems.WoSSystems
import me.hektortm.wossystems.command.SubCommand
import me.hektortm.wossystems.command.TabArg
import me.hektortm.wossystems.permission.PermissionUtil
import me.hektortm.wossystems.permission.Permissions
import me.hektortm.wossystems.systems.mail.MailClient
import me.hektortm.wossystems.systems.mail.MailService
import me.hektortm.wossystems.systems.mail.cmd.MailCommand
import org.bukkit.Bukkit
import org.bukkit.command.CommandSender
import org.bukkit.entity.Player
import java.util.Locale
import java.util.UUID
import java.util.concurrent.CompletableFuture
import java.util.concurrent.CompletionException

/**
 * `/mail send <player>` (a package, players) and `/mail send <player|@p|online|all> <preset>` (a preset,
 * `mail.admin.send`; content sends it as the console, which needs no node). The console gets no answer line
 * for a preset send, so command lists don't spam; failures go to the server log.
 */
class Send(private val service: MailService, private val client: MailClient) : SubCommand() {

    override val name: String
        get() = "send"

    override val permission: Permissions
        get() = Permissions.MAIL_SEND

    override fun arguments(): List<TabArg> {
        val targets = TabArg { sender ->
            val out = ArrayList(TabArg.PLAYER.options(sender))
            if (PermissionUtil.hasPermission(sender, Permissions.MAIL_ADMIN_SEND)) out.addAll(listOf("online", "all"))
            out
        }
        return listOf(targets, TabArg.content("mailpresets"))
    }

    override fun execute(sender: CommandSender, args: Array<String>) {
        when (val parsed = MailCommand.parseSend(args)) {
            is MailCommand.SendPlayer -> if (sender is Player) service.startPackage(sender, parsed.player) else Utils.info(sender, "mail", "error.usage.send")
            is MailCommand.SendPreset -> if (PermissionUtil.hasPermission(sender, Permissions.MAIL_ADMIN_SEND)) sendPreset(sender, parsed)
            else -> Utils.info(sender, "mail", "error.usage.send")
        }
    }

    private fun sendPreset(sender: CommandSender, preset: MailCommand.SendPreset) {
        val source = if (sender is Player) "player:" + sender.name else "console"
        val actor = (sender as? Player)?.uniqueId
        targets(preset.targets)
            .thenCompose { targets -> client.sendPreset(preset.preset, targets, source, actor) }
            .whenComplete { count, err -> Bukkit.getScheduler().runTask(WoSSystems.getInstance(), Runnable { answer(sender, preset, count, err) }) }
    }

    /** "online" / "all" as they are; a name or uuid becomes the player's uuid (online here, else asked of the API). */
    private fun targets(targets: String): CompletableFuture<Any> {
        if (MailCommand.SendPreset.everyone(targets)) return CompletableFuture.completedFuture(targets.lowercase(Locale.ROOT))
        val online = Bukkit.getPlayerExact(targets)
        if (online != null) return CompletableFuture.completedFuture(listOf(online.uniqueId.toString()))
        return try {
            CompletableFuture.completedFuture(listOf(UUID.fromString(targets).toString()))
        } catch (notAUuid: IllegalArgumentException) {
            client.uuidOf(targets).thenApply { uuid -> listOf(uuid.toString()) }
        }
    }

    private companion object {
        fun answer(sender: CommandSender, preset: MailCommand.SendPreset, count: Int?, err: Throwable?) {
            if (err == null) {
                if (sender is Player) Utils.success(sender, "mail", "send.preset-done", "%preset%", preset.preset, "%count%", count.toString())
                return
            }
            val cause = if (err is CompletionException && err.cause != null) err.cause!! else err
            val code = (cause as? ApiException)?.code() ?: ""
            when (code) {
                "preset_not_found" -> Utils.error(sender, "mail", "send.preset-unknown", "%preset%", preset.preset)
                "player_not_found", "http_404" -> Utils.error(sender, "mail", "error.unknown", "%player%", preset.targets)
                else -> Utils.error(sender, "mail", "error.unavailable")
            }
            WoSSystems.getInstance().logger.warning("[Mail] mail send " + preset.targets + " " + preset.preset + " failed: " + cause.message)
        }
    }
}
