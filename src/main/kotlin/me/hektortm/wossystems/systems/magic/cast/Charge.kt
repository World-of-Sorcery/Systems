package me.hektortm.wossystems.systems.magic.cast

/**
 * One spell charging (magic spec §3.2), without the server: it fires on its own at
 * `endMs`, unless something cancels it first (at no cost). Wand and slot only matter
 * for a cast from the wand; the no-spell region not for `/spell test`. Damage, death,
 * logout, teleports and the ring are events, so [ChargeService] cancels for them.
 *
 * @param slot  the held hotbar slot at the click
 * @param world the caster's world at the click
 */
@JvmRecord
data class Charge(
    val spellId: String,
    val mode: CastService.Mode,
    val level: Int,
    val startMs: Long,
    val endMs: Long,
    val slot: Int,
    val world: String,
) {

    /** What the caster is doing now. */
    @JvmRecord
    data class View(val online: Boolean, val holdsWand: Boolean, val slot: Int, val world: String, val castAllowed: Boolean)

    enum class Step { WAIT, FIRE, OFFLINE, NO_WAND, SLOT, WORLD, REGION }

    fun tick(now: Long, v: View): Step {
        if (!v.online) return Step.OFFLINE
        if (mode == CastService.Mode.PLAYER) {
            if (!v.holdsWand) return Step.NO_WAND
            if (v.slot != slot) return Step.SLOT
        }
        if (world != v.world) return Step.WORLD
        if (mode != CastService.Mode.TEST && !v.castAllowed) return Step.REGION
        return if (now >= endMs) Step.FIRE else Step.WAIT
    }

    /** How far it is, 0 .. 1. */
    fun done(now: Long): Double {
        if (endMs <= startMs) return 1.0
        return maxOf(0.0, minOf(1.0, (now - startMs).toDouble() / (endMs - startMs)))
    }

    companion object {
        /** The charge bar: `cells` cells, the done ones lit (& colours). */
        @JvmStatic
        fun bar(done: Double, cells: Int): String {
            val lit = Math.round(maxOf(0.0, minOf(1.0, done)) * cells).toInt()
            return (if (lit > 0) "&e" + "▮".repeat(lit) else "") + "&7" + "▮".repeat(cells - lit)
        }
    }
}
