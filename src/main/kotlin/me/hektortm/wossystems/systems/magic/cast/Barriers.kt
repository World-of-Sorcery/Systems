package me.hektortm.wossystems.systems.magic.cast

import org.bukkit.World
import org.bukkit.util.Vector
import java.util.UUID
import java.util.function.Predicate

/**
 * Areas and orbits with `stops_spells` (more-nodes spec §4.3): every bolt asks on
 * each step whether a barrier of another caster holds its position, so even a fast bolt
 * can't skip a 1-block wall between two ticks. Main thread only.
 */
class Barriers {

    /** One stopping zone; `inside` may read moving state (an orbit's orbs). */
    inner class Barrier internal constructor(
        internal val world: World?,
        internal val owner: UUID,
        internal val inside: Predicate<Vector>,
    ) {
        fun remove() {
            barriers.remove(this)
        }
    }

    private val barriers = ArrayList<Barrier>()

    fun add(w: World?, owner: UUID, inside: Predicate<Vector>): Barrier {
        val b = Barrier(w, owner, inside)
        barriers.add(b)
        return b
    }

    /** Whether a bolt of `owner` at `p` in `w` is stopped by someone else's barrier. */
    fun stops(w: World?, owner: UUID, p: Vector): Boolean =
        barriers.any { it.world === w && it.owner != owner && it.inside.test(p) }
}
