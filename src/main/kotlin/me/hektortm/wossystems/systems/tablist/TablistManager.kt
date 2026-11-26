package me.hektortm.wossystems.systems.tablist

import me.hektortm.wosCore.Utils
import me.hektortm.wosCore.presence.PlayerRank
import me.hektortm.wossystems.WoSSystems
import me.hektortm.wossystems.text.Icons
import net.kyori.adventure.text.Component
import org.bukkit.Bukkit
import org.bukkit.entity.Player

/**
 * This server's players in its tab list: their LuckPerms prefix and username, sorted by the weight of
 * their heaviest LuckPerms group (heaviest at the top; the client sorts equal weights by name). The
 * same on every server: LuckPerms is shared. Players on the other servers: [NetworkTablist].
 * The nametags above their heads show the same ([Nametags]).
 */
class TablistManager(private val nametags: Nametags) {
    private val plugin: WoSSystems = WoSSystems.getPlugin(WoSSystems::class.java)

    /** What a player's tab list was last set to: their name in it, their place (weight), and the player count under it. */
    private data class Sent(val name: String, val order: Int, val online: Int)

    // By the player object, not the uuid: someone who logs in again is a new one and gets everything again.
    private val sent = HashMap<Player, Sent>()

    fun runTablist() {
        Bukkit.getScheduler().runTaskTimer(plugin, Runnable {
            sent.keys.retainAll(Bukkit.getOnlinePlayers())
            val prefixes = LinkedHashMap<String, String?>()
            for (player in Bukkit.getOnlinePlayers()) {
                prefixes[player.name] = setTablist(player)
            }
            nametags.setLocal(prefixes)
        }, 0L, 100L)
    }

    // Only what changed is sent: a name in the list goes to every player, so
    // setting all of them again each time was players × players packets. Returns the prefix.
    private fun setTablist(player: Player): String? {
        val rank = PlayerRank.of(player)
        val name = TablistRules.listName(rank.prefix(), player.name)
        val online = Bukkit.getOnlinePlayers().size

        val last = sent.put(player, Sent(name, rank.weight(), online))

        if (last == null || last.name != name) {
            player.playerListName(Component.empty().append(Utils.parseColorCodes(name)))
        }
        if (last == null || last.order != rank.weight()) {
            player.playerListOrder = rank.weight() // the higher, the further up
        }
        if (last == null || last.online != online) {
            val header = Component.text("\n \n \n" + "§f" + Icons.BANNER.icon)
            val footer = Component.text("Online Players: $online")
            player.sendPlayerListHeaderAndFooter(header, footer)
        }
        return rank.prefix()
    }
}
