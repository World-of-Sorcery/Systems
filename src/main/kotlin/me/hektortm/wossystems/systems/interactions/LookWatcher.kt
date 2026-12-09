package me.hektortm.wossystems.systems.interactions

import org.bukkit.Bukkit
import org.bukkit.entity.Player
import org.bukkit.event.EventHandler
import org.bukkit.event.Listener
import org.bukkit.event.player.PlayerQuitEvent
import java.util.UUID
import java.util.logging.Level

/**
 * Makes `is_looking_at` react fast: every 2 ticks it checks, per player, the bindings near them
 * whose visual rows use the condition; when what the player looks at changes, that binding
 * is drawn again for them at once (the same drawing the once-a-second pass does).
 */
class LookWatcher(private val manager: InteractionManager) : Listener {

    /** One binding being watched; [state] = looking or not, per (target value, distance) the rows use. */
    private class Watched(val target: InteractionManager.Target, val checks: List<Pair<String?, String?>>, var state: List<Boolean?>)

    /** player → (interaction | binding → what is watched there). Main thread. */
    private val watched = HashMap<UUID, Map<String, Watched>>()

    private val reported = HashSet<String>()

    /** From the pass: the bindings near [player] that use the condition, with the (value, distance) pairs they use. */
    internal fun watch(player: Player, targets: List<Pair<InteractionManager.Target, List<Pair<String?, String?>>>>) {
        if (targets.isEmpty()) {
            watched.remove(player.uniqueId)
            return
        }
        val old = watched[player.uniqueId]
        val now = HashMap<String, Watched>()
        for ((target, checks) in targets) {
            val key = target.inter.interactionId + "|" + target.key.key
            // What the pass just drew with: the state from before stays, a new binding starts now.
            now[key] = Watched(target, checks, old?.get(key)?.state ?: state(player, target, checks))
        }
        watched[player.uniqueId] = now
    }

    /** Nothing is drawn anywhere: nothing to watch. */
    fun clear() = watched.clear()

    /** Every 2 ticks: redraw the bindings whose looked-at state changed. */
    fun tick() {
        val it = watched.entries.iterator()
        while (it.hasNext()) {
            val (uuid, bindings) = it.next()
            val player = Bukkit.getPlayer(uuid)
            if (player == null) {
                it.remove()
                continue
            }
            for ((key, w) in bindings) {
                try {
                    val now = state(player, w.target, w.checks)
                    if (now == w.state) continue
                    w.state = now
                    manager.redraw(player, w.target)
                } catch (e: RuntimeException) {
                    if (reported.add("$key $e")) {
                        Bukkit.getLogger().log(Level.WARNING, "[InteractionManager] Looking check at $key failed", e)
                    }
                }
            }
        }
    }

    private fun state(player: Player, target: InteractionManager.Target, checks: List<Pair<String?, String?>>): List<Boolean?> {
        val key = target.key.forInteraction(target.inter.interactionId)
        return checks.map { (value, parameter) -> LookTargets.lookingAt(player, key, value, parameter) }
    }

    @EventHandler
    fun onQuit(event: PlayerQuitEvent) {
        watched.remove(event.player.uniqueId)
    }
}
