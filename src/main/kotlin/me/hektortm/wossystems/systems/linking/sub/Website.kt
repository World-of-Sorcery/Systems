package me.hektortm.wossystems.systems.linking.sub

import me.hektortm.wossystems.WoSSystems
import me.hektortm.wossystems.command.SubCommand
import me.hektortm.wossystems.permission.PermissionUtil
import me.hektortm.wossystems.permission.Permissions
import org.bukkit.Bukkit
import org.bukkit.command.CommandSender
import org.bukkit.entity.Player
import java.net.HttpURLConnection
import java.net.URI
import java.nio.charset.StandardCharsets
import java.util.UUID
import java.util.concurrent.Executor

/**
 * `/link website <code>`: confirms a link code with the website.
 *
 * The website is asked off the main thread (the call blocks until it answers); the player is
 * told on the main thread.
 *
 * @param confirm asks the website, answers its HTTP status (blocking)
 */
class Website(
    private val confirm: (code: String, uuid: UUID, name: String) -> Int = ::confirmOnWebsite,
    private val offMain: Executor = Executor { Bukkit.getScheduler().runTaskAsynchronously(WoSSystems.getInstance(), it) },
    private val onMain: Executor = Executor { Bukkit.getScheduler().runTask(WoSSystems.getInstance(), it) },
) : SubCommand() {
    override val name: String get() = "website"
    override val permission: Permissions? get() = null

    override fun execute(sender: CommandSender, args: Array<String>) {
        if (!PermissionUtil.isPlayer(sender)) return

        val p = sender as Player

        if (args.isEmpty()) {
            p.sendMessage("Usage: /link website <code>")
            return
        }

        val code = args[0]
        val uuid = p.uniqueId
        val username = p.name
        offMain.execute {
            val answer = try {
                if (confirm(code, uuid, username) == 200) {
                    "§aYour account has been successfully linked!"
                } else {
                    "§cLink failed. Please check the code and try again."
                }
            } catch (e: Exception) {
                "§cAn error occurred while linking: " + e.message
            }
            onMain.execute { p.sendMessage(answer) }
        }
    }

    private companion object {
        fun confirmOnWebsite(code: String, uuid: UUID, username: String): Int {
            val conn = URI("http://localhost:3001/api/minecraft/link/confirm").toURL().openConnection() as HttpURLConnection
            conn.requestMethod = "POST"
            conn.setRequestProperty("Content-Type", "application/json")
            conn.doOutput = true

            val payload = String.format("{\"code\":\"%s\",\"mc_uuid\":\"%s\",\"mc_username\":\"%s\"}", code, uuid, username)
            conn.outputStream.use { os ->
                val input = payload.toByteArray(StandardCharsets.UTF_8)
                os.write(input, 0, input.size)
            }
            return conn.responseCode
        }
    }
}
