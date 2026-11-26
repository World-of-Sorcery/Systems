package me.hektortm.wossystems.systems.chat

import com.google.gson.JsonObject
import me.hektortm.wosCore.net.Envelope
import me.hektortm.wosCore.net.NetworkBus
import net.kyori.adventure.audience.Audience
import net.kyori.adventure.text.Component
import net.kyori.adventure.text.TranslatableComponent
import net.kyori.adventure.text.TranslationArgument
import net.kyori.adventure.text.event.HoverEvent
import net.kyori.adventure.text.format.NamedTextColor
import net.kyori.adventure.text.serializer.gson.GsonComponentSerializer
import java.util.concurrent.Executor
import java.util.function.BiPredicate
import java.util.function.Supplier
import java.util.logging.Logger

/**
 * Chat between game servers. The server where a message is typed formats the whole line
 * ([ChatManager.render]) and publishes it on [CHANNEL]; every other server shows it
 * to its local players who may read the line's chat channel.
 *
 * The bus calls [handle] off the main thread: the delivery is handed to `mainThread`.
 * Click callbacks and item snapshots exist only on the sending server, so they are stripped
 * ([stripCallbacks]) before a line is published and again on receipt. On receipt that drops
 * every click, whatever its action: a line from the bus must never run a command for whoever clicks it.
 *
 * @param selfId     this server's id; its own messages are skipped
 * @param mainThread runs a task on the main server thread
 * @param viewers    the local players (read on the main thread)
 * @param canRead    whether a viewer may read lines of a chat channel
 */
class NetworkChat @JvmOverloads constructor(
    private val selfId: String,
    private val mainThread: Executor,
    private val viewers: Supplier<out Collection<Audience>>,
    private val canRead: BiPredicate<Audience, String>,
    private val log: Logger = Logger.getLogger("WoSSystems"),
) {

    /** Receives other servers' lines. A disabled bus never calls it. Call once at enable. */
    fun register(bus: NetworkBus) {
        bus.subscribe(CHANNEL) { handle(it) }
    }

    /** Called on the bus thread. */
    fun handle(env: Envelope) {
        if (selfId == env.from()) return
        val line: Component
        val channel: String
        try {
            val body = env.body()
            channel = body.get("channel").asString
            line = stripCallbacks(GsonComponentSerializer.gson().deserialize(body.get("line").asString))
        } catch (e: RuntimeException) {
            log.fine("Ignoring a bad chat message from " + env.from() + ": " + e)
            return
        }
        mainThread.execute {
            for (a in recipients(channel, viewers.get(), canRead)) a.sendMessage(line)
        }
    }

    companion object {
        /** The bus channel chat lines travel on. */
        const val CHANNEL = "wos:chat"

        /** The chat channel of every line today (chat has no channels of its own yet). */
        const val GLOBAL = "global"

        /** Publishes a line this server rendered. A no-op when the bus is disabled. */
        @JvmStatic
        fun publish(bus: NetworkBus, channel: String, line: Component, sender: String) {
            if (!bus.isEnabled) return
            try {
                bus.publish(CHANNEL, body(channel, line, sender))
            } catch (e: RuntimeException) {
                Logger.getLogger("WoSSystems").warning("Could not publish a chat line: $e")
            }
        }

        /** The message body: `{channel, line (Adventure JSON), sender}`. */
        @JvmStatic
        fun body(channel: String, line: Component, sender: String): JsonObject {
            val o = JsonObject()
            o.addProperty("channel", channel)
            o.addProperty("line", GsonComponentSerializer.gson().serialize(stripCallbacks(line)))
            o.addProperty("sender", sender)
            return o
        }

        /** The viewers of `viewers` who may read `channel`. */
        @JvmStatic
        fun <T> recipients(channel: String, viewers: Collection<T>, canRead: BiPredicate<in T, String>): List<T> =
            viewers.filter { canRead.test(it, channel) }

        /**
         * Removes every click event (a rendered line only has callbacks and dialogs, which work only on
         * the server that built it; anything else came from whoever published on the bus), and turns item
         * hovers into a plain text hover with the item's id. Goes through children and translation
         * arguments. The text, colours and text hovers stay.
         */
        @JvmStatic
        fun stripCallbacks(component: Component): Component {
            var c = component
            if (c.clickEvent() != null) c = c.clickEvent(null)
            if (c is TranslatableComponent && c.arguments().isNotEmpty()) {
                c = c.arguments(
                    c.arguments().map { a ->
                        val arg = a.value()
                        if (arg is Component) TranslationArgument.component(stripCallbacks(arg)) else a
                    },
                )
            }
            val hover = c.hoverEvent()
            if (hover != null && hover.action() == HoverEvent.Action.SHOW_ITEM) {
                val item = hover.value() as HoverEvent.ShowItem
                val text = if (item.count() > 1) item.item().asString() + " x" + item.count() else item.item().asString()
                c = c.hoverEvent(HoverEvent.showText(Component.text(text, NamedTextColor.GRAY)))
            }
            val children = c.children()
            if (children.isNotEmpty()) c = c.children(children.map { stripCallbacks(it) })
            return c
        }
    }
}
