package me.hektortm.wossystems.systems.chat

import me.hektortm.wosCore.LangManager
import me.hektortm.wosCore.Utils
import me.hektortm.wosCore.WoSCore
import me.hektortm.wossystems.WoSSystems
import me.hektortm.wossystems.database.DAOHub
import org.bukkit.Bukkit
import org.bukkit.Material
import org.bukkit.OfflinePlayer
import org.bukkit.command.CommandSender
import org.bukkit.entity.Player
import org.bukkit.inventory.ItemStack
import org.bukkit.inventory.meta.SkullMeta
import java.util.Collections
import java.util.UUID
import org.bukkit.plugin.java.JavaPlugin

/**
 * Nicknames for commands and the staff's request menu: the pending requests and the
 * reservations, loaded at start and kept up to date by this server's own changes.
 */
class NicknameManager(private val hub: DAOHub) {

    private val lang: LangManager by lazy { LangManager(WoSCore.getPlugin(WoSCore::class.java)) }
    private val nickRequests = HashMap<UUID, String>()

    @JvmField
    val reservedNicks: MutableMap<UUID, String> = HashMap()

    init {
        // Load reserved nicknames and nickname requests from the API
        reservedNicks.putAll(hub.nicknameDAO.getReservedNicknames())
        nickRequests.putAll(hub.nicknameDAO.getNickRequests())
    }

    @Suppress("DEPRECATION") // legacy-text inventory title, name and lore, as before
    fun openRequestMenu(p: Player) {
        if (nickRequests.isEmpty()) {
            Utils.error(p, "nicknames", "error.no-requests")
            return
        }

        val menu = Bukkit.createInventory(null, getInvSize(), lang.getMessage("nicknames", "nick.gui.title"))

        for ((uuid, nick) in nickRequests) {
            val requester = Bukkit.getOfflinePlayer(uuid)
            val head = ItemStack(Material.PLAYER_HEAD)
            val meta = head.itemMeta as SkullMeta

            var warning = ""
            var accept = lang.getMessage("nicknames", "nick.gui.accept")
            var decline = lang.getMessage("nicknames", "nick.gui.decline")

            // If the nickname is reserved by someone else, show a warning
            val reservedBy = reservedNicks.entries.firstOrNull { it.value.equals(nick, ignoreCase = true) }?.key
            if (reservedBy != null && reservedBy != uuid) {
                warning = lang.getMessage("nicknames", "nick.gui.warning").replace("%player%", Bukkit.getOfflinePlayer(reservedBy).name.toString())
                accept = "" // Clear the accept option
                decline = lang.getMessage("nicknames", "nick.gui.decline")
            }

            meta.owningPlayer = Bukkit.getOfflinePlayer(uuid)
            meta.setDisplayName(lang.getMessage("nicknames", "nick.gui.name").replace("%player%", requester.name.toString()))
            meta.lore = listOf(lang.getMessage("nicknames", "nick.gui.nick").replace("%nick%", nick), "§7", warning, accept, decline)
            head.itemMeta = meta

            menu.addItem(head)
        }

        p.openInventory(menu)
    }

    private fun getInvSize(): Int {
        val size = nickRequests.size
        return when {
            size <= 9 -> 9
            size <= 27 -> 27
            size <= 36 -> 36
            else -> 54
        }
    }

    fun saveNickname(uuid: UUID, nickname: String) {
        hub.nicknameDAO.saveNickname(uuid, Bukkit.getOfflinePlayer(uuid).name, nickname)
    }

    fun resetNickname(uuid: UUID) {
        hub.nicknameDAO.resetNickname(uuid)
    }

    fun getNickname(player: OfflinePlayer): String? = hub.nicknameDAO.getNickname(player.uniqueId)

    /** Looks the name up off the main thread (a blocking API read) and answers on it. */
    fun getRealNameOrNickname(sender: CommandSender, input: String) {
        val plugin = JavaPlugin.getPlugin(WoSSystems::class.java)
        Bukkit.getScheduler().runTaskAsynchronously(plugin, Runnable {
            val result = hub.nicknameDAO.getRealNameOrNickname(input)
            Bukkit.getScheduler().runTask(plugin, Runnable {
                if (result == null || result == input) {
                    Utils.error(sender, "nicknames", "error.realname-invalid")
                } else {
                    Utils.successMsg2Values(sender, "nicknames", "realname.success.username", "%result%", result, "%input%", input.replace("_", " "))
                }
            })
        })
    }

    fun requestNicknameChange(player: OfflinePlayer, nickname: String) {
        val uuid = player.uniqueId
        nickRequests[uuid] = nickname
        hub.nicknameDAO.requestNicknameChange(uuid, nickname)
        Bukkit.getLogger().info("Nickname request submitted for " + player.name + ": " + nickname)
    }

    /** Applies the request this manager holds for the player (no API read on the main thread). */
    fun approveNicknameChange(uuid: UUID) {
        hub.nicknameDAO.approveNicknameChange(uuid, nickRequests[uuid])
        nickRequests.remove(uuid)
        Bukkit.getLogger().info("Nickname approved for " + Bukkit.getOfflinePlayer(uuid).name)
    }

    fun denyNicknameChange(player: OfflinePlayer) {
        val uuid = player.uniqueId
        hub.nicknameDAO.denyNicknameChange(uuid)
        nickRequests.remove(uuid)
        Bukkit.getLogger().info("Nickname request denied for " + player.name)
    }

    fun getPlayersReservedNick(playerUUID: UUID): String? = reservedNicks[playerUUID]

    fun getReservedNicknames(): Map<UUID, String> = Collections.unmodifiableMap(reservedNicks)

    fun reserveNickname(uuid: UUID, nickname: String) {
        reservedNicks[uuid] = nickname
        hub.nicknameDAO.reserveNickname(uuid, nickname)
    }

    fun unreserveNickname(uuid: UUID) {
        reservedNicks.remove(uuid)
        hub.nicknameDAO.unreserveNickname(uuid)
    }

    fun getNickRequests(): Map<UUID, String> = Collections.unmodifiableMap(nickRequests)
}
