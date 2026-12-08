package me.hektortm.wossystems.systems.magic.cast

import java.util.ArrayDeque
import java.util.Deque
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

/**
 * Routes wand left-clicks to active click listeners (newest first) instead of casting.
 */
class ClickRouter {

    interface Listener {
        fun live(): Boolean

        /** @return true when used up */
        fun click(): Boolean
    }

    private val listeners: MutableMap<UUID, Deque<Listener>> = ConcurrentHashMap()

    fun add(caster: UUID, l: Listener) {
        listeners.computeIfAbsent(caster) { ArrayDeque() }.addFirst(l)
    }

    /**
     * Offers a click to the caster's listeners.
     * Sneaking always bypasses listeners and returns false so the player can cast.
     *
     * @return true if a listener handled the click, false if no listener took it (cast should proceed).
     */
    fun offer(caster: UUID, sneaking: Boolean): Boolean {
        if (sneaking) return false
        val deque = listeners[caster]
        if (deque == null || deque.isEmpty()) return false
        val it = deque.iterator()
        while (it.hasNext()) {
            val l = it.next()
            if (!l.live()) {
                it.remove()
                continue
            }
            if (l.click()) it.remove()
            return true
        }
        return false
    }

    fun clear(caster: UUID) {
        listeners.remove(caster)
    }
}
