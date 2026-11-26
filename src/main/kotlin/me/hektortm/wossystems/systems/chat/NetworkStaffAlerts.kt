package me.hektortm.wossystems.systems.chat

import com.google.gson.JsonObject
import me.hektortm.wosCore.net.Envelope
import me.hektortm.wosCore.net.NetworkBus
import java.util.concurrent.Executor
import java.util.function.Consumer
import java.util.logging.Logger

/**
 * Staff warnings (a blocked command in content, ...) for staff on every server. The server where
 * it happens warns its own staff and publishes the text on [CHANNEL]; the others show it,
 * marked with the server it came from, to their staff through the same check
 * (`LogManager.sendWarning`: the `core_warnings` unlockable).
 *
 * @param selfId         this server's id; its own warnings are skipped
 * @param mainThread     runs a task on the main server thread
 * @param warnLocalStaff shows a warning to this server's staff (called on the main thread)
 */
class NetworkStaffAlerts(private val selfId: String, private val mainThread: Executor, private val warnLocalStaff: Consumer<String>) {

    /** Receives other servers' warnings. A disabled bus never calls it. Call once at enable. */
    fun register(bus: NetworkBus) {
        bus.subscribe(CHANNEL) { handle(it) }
    }

    /** Called on the bus thread. */
    fun handle(env: Envelope) {
        if (selfId == env.from()) return
        val message = try {
            env.body().get("message").asString
        } catch (e: RuntimeException) {
            Logger.getLogger("WoSSystems").fine("Ignoring a bad staff warning from " + env.from() + ": " + e)
            return
        }
        val shown = "[" + env.from() + "] " + message
        mainThread.execute { warnLocalStaff.accept(shown) }
    }

    companion object {
        /** The bus channel staff warnings travel on. */
        const val CHANNEL = "wos:staff"

        /** Sends a warning this server already showed to its staff to the other servers. A no-op without Redis. */
        @JvmStatic
        fun publish(bus: NetworkBus, message: String) {
            if (!bus.isEnabled) return
            bus.publish(CHANNEL, body(message))
        }

        /** The message body: `{message}`. */
        @JvmStatic
        fun body(message: String): JsonObject {
            val o = JsonObject()
            o.addProperty("message", message)
            return o
        }
    }
}
