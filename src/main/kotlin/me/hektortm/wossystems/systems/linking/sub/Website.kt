package me.hektortm.wossystems.systems.linking.sub

import me.hektortm.wossystems.command.SubCommand
import me.hektortm.wossystems.permission.PermissionUtil
import me.hektortm.wossystems.permission.Permissions
import org.bukkit.command.CommandSender
import org.bukkit.entity.Player
import java.net.HttpURLConnection
import java.net.URI
import java.nio.charset.StandardCharsets

class Website : SubCommand() {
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

        try {
            val url = URI("http://localhost:3001/api/minecraft/link/confirm").toURL()
            val conn = url.openConnection() as HttpURLConnection
            conn.requestMethod = "POST"
            conn.setRequestProperty("Content-Type", "application/json")
            conn.doOutput = true

            val payload = String.format("{\"code\":\"%s\",\"mc_uuid\":\"%s\",\"mc_username\":\"%s\"}", code, uuid, username)

            conn.outputStream.use { os ->
                val input = payload.toByteArray(StandardCharsets.UTF_8)
                os.write(input, 0, input.size)
            }

            val responseCode = conn.responseCode
            if (responseCode == 200) {
                p.sendMessage("§aYour account has been successfully linked!")
            } else {
                p.sendMessage("§cLink failed. Please check the code and try again.")
            }
        } catch (e: Exception) {
            p.sendMessage("§cAn error occurred while linking: " + e.message)
        }
    }
}
