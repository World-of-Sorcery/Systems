package me.hektortm.wossystems.systems.moderation.filter

import com.google.gson.JsonArray
import com.google.gson.JsonObject
import me.hektortm.wosCore.net.Envelope
import me.hektortm.wosCore.net.NetworkBus
import me.hektortm.wossystems.permission.Permissions
import me.hektortm.wossystems.systems.moderation.ModerationTexts
import org.bukkit.entity.Player
import java.util.UUID
import java.util.concurrent.Executor
import java.util.logging.Logger

/**
 * Tells staff on every server about a new flag, refused nickname or report ([Permissions.MODERATION_NOTIFY]), or about a
 * banned player's IP ([Permissions.MODERATION_IP]): here at once, elsewhere over the bus. Never the player it is about,
 * even if they are staff.
 */
class FilterAlerts(
    private val selfId: String, private val bus: NetworkBus, private val mainThread: Executor,
    private val online: () -> Collection<Player>, private val texts: ModerationTexts,
) {

    /** Receives other servers' alerts. A disabled bus never calls it. Call once at enable. */
    fun register() {
        bus.subscribe(CHANNEL) { handle(it) }
    }

    /** Any thread. */
    fun tell(kind: CaseKind, player: UUID, name: String, words: Collection<String>, reporter: String? = null) =
        send(kind.id, player, name, words, reporter)

    /** Any thread. Someone joined with the IP of players who are banned now. */
    fun tellSharedIp(player: UUID, name: String, banned: List<String>) = send(SHARED_IP, player, name, banned, null)

    private fun send(kind: String, player: UUID, name: String, words: Collection<String>, reporter: String?) {
        show(kind, player, name, words, reporter)
        if (!bus.isEnabled) return
        val body = JsonObject()
        body.addProperty("kind", kind)
        body.addProperty("player", player.toString())
        body.addProperty("name", name)
        body.add("words", JsonArray().also { a -> words.forEach(a::add) })
        if (reporter != null) body.addProperty("reporter", reporter)
        try {
            bus.publish(CHANNEL, body)
        } catch (e: RuntimeException) {
            LOG.warning("[Moderation] staff on other servers could not be told: $e")
        }
    }

    /** Called on the bus thread. */
    fun handle(env: Envelope) {
        if (selfId == env.from()) return
        try {
            val b = env.body()
            show(
                b["kind"].asString, UUID.fromString(b["player"].asString), b["name"].asString,
                b["words"].asJsonArray.map { it.asString }, b["reporter"]?.asString,
            )
        } catch (e: RuntimeException) {
            LOG.fine("Ignoring a bad moderation alert from ${env.from()}: $e")
        }
    }

    private fun show(kind: String, player: UUID, name: String, words: Collection<String>, reporter: String?) {
        val line = texts.alert(kind, name, words, reporter)
        val node = if (kind == SHARED_IP) Permissions.MODERATION_IP else Permissions.MODERATION_NOTIFY
        mainThread.execute {
            for (p in online()) if (p.uniqueId != player && p.hasPermission(node.permission)) p.sendMessage(line)
        }
    }

    companion object {
        /** The bus channel of these alerts. */
        const val CHANNEL = "wos:modalert"
        private const val SHARED_IP = "shared_ip"
        private val LOG = Logger.getLogger("WoSSystems")
    }
}
