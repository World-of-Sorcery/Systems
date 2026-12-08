package me.hektortm.wossystems.systems.chat

import me.hektortm.wosCore.net.Envelope
import me.hektortm.wosCore.net.NetworkBus
import net.kyori.adventure.audience.Audience
import net.kyori.adventure.text.Component
import java.util.UUID
import java.util.concurrent.Executor
import java.util.function.BiFunction
import java.util.function.Function
import java.util.logging.Logger

/**
 * Receives private messages sent from other servers ([MsgRules.CHANNEL]): every server
 * gets each one, and the one that has the player shows it and remembers the sender for /r (not when
 * the sender is the server: [MsgRules.isServer]).
 *
 * The bus calls [handle] off the main thread; the delivery is handed to `mainThread`.
 *
 * @param selfId      this server's id; its own messages are skipped (it delivered them directly)
 * @param mainThread  runs a task on the main server thread
 * @param localPlayer the player with that uuid on this server, or null (called on the main thread)
 * @param book        the /r partners
 * @param fromLine    the line the receiver sees, from the sender's name and the text
 */
class NetworkMsg(
    private val selfId: String,
    private val mainThread: Executor,
    private val localPlayer: Function<UUID, out Audience?>,
    private val book: MsgRules.ReplyBook,
    private val fromLine: BiFunction<String, String, Component>,
) {

    /** Receives other servers' messages. A disabled bus never calls it. Call once at enable. */
    fun register(bus: NetworkBus) {
        bus.subscribe(MsgRules.CHANNEL) { handle(it) }
    }

    /** Called on the bus thread. */
    fun handle(env: Envelope) {
        if (selfId == env.from()) return
        val from: UUID
        val to: UUID
        val fromName: String
        val text: String
        try {
            val b = env.body()
            from = UUID.fromString(b.get("from").asString)
            fromName = b.get("from_name").asString
            to = UUID.fromString(b.get("to").asString)
            text = b.get("text").asString
        } catch (e: RuntimeException) {
            Logger.getLogger("WoSSystems").fine("Ignoring a bad private message from " + env.from() + ": " + e)
            return
        }
        mainThread.execute {
            val target = localPlayer.apply(to) ?: return@execute // on another server
            target.sendMessage(fromLine.apply(fromName, text))
            if (!MsgRules.isServer(from)) book.remember(to, from, fromName)
        }
    }
}
