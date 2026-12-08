package me.hektortm.wossystems.systems.magic.cast

import org.bukkit.Location
import org.bukkit.util.Vector
import java.util.UUID

/**
 * State of one projectile bolt in flight.
 */
class Bolt(at: Location, vel: Vector, redirects: Int, bounces: Int) {

    private val at: Location = at.clone()
    private var vel: Vector = vel.clone()
    private var travelled = 0.0
    private var ticks = 0
    private var pierced = 0
    private var redirectsLeft = redirects
    private var bouncesLeft = bounces
    private var returning = false
    private val hit = HashSet<UUID>()
    private var active = true
    private var aimAt: Vector? = null

    fun at(): Location = at

    fun vel(): Vector = vel

    fun setVel(vel: Vector) {
        this.vel = vel
    }

    fun travelled(): Double = travelled

    fun addTravelled(dist: Double) {
        travelled += dist
    }

    fun ticks(): Int = ticks

    fun incTicks(): Int = ++ticks

    fun pierced(): Int = pierced

    fun incPierced(): Int = ++pierced

    fun redirectsLeft(): Int = redirectsLeft

    fun hit(): MutableSet<UUID> = hit

    fun isActive(): Boolean = active

    fun end() {
        active = false
    }

    fun canRedirect(): Boolean = active && redirectsLeft > 0

    fun consumeRedirect() {
        travelled = 0.0
        redirectsLeft--
    }

    fun redirect(toward: Vector) {
        val speed = vel.length()
        if (toward.lengthSquared() > 1e-9) vel = toward.clone().normalize().multiply(speed)
        travelled = 0.0
        redirectsLeft--
    }

    /** Where a redirect click aimed while a limited turn rate still turns it there; null: none. */
    fun aimAt(): Vector? = aimAt

    fun aimAt(point: Vector?) {
        aimAt = point
    }

    /** Uses up one bounce; false when none are left (the block ends it). */
    fun bounce(): Boolean {
        if (bouncesLeft <= 0) return false
        bouncesLeft--
        return true
    }

    fun returning(): Boolean = returning

    /**
     * Turns it into a returning bolt: a fresh range for the way back, each entity may be hit
     * once more, and it no longer obeys redirect clicks.
     */
    fun startReturn() {
        returning = true
        travelled = 0.0
        redirectsLeft = 0
        hit.clear()
    }

    // ── what Change bolt may change (2026-11-03 spec §6); set at launch ──

    private var range = 16.0
    private var size = 0.4
    private var pierce = 0
    private var gravity = false
    private var acceleration = 0.0
    private var trailLook: SpellFx.Look? = null
    private var trail: SpellFx.Brush? = null

    /** Launched with `steer: redirect`: only such a bolt gets more redirects. */
    private var redirectable = false

    fun range(): Double = range

    fun size(): Double = size

    fun pierce(): Int = pierce

    fun gravity(): Boolean = gravity

    fun acceleration(): Double = acceleration

    fun trail(): SpellFx.Brush? = trail

    /** The look its trail brush was made from (null: no trail). */
    fun trailLook(): SpellFx.Look? = trailLook

    fun trail(look: SpellFx.Look?, brush: SpellFx.Brush?): Bolt {
        trailLook = look
        trail = brush
        return this
    }

    /** The flight it was launched with. */
    fun flight(range: Double, size: Double, pierce: Int, gravity: Boolean, acceleration: Double): Bolt {
        this.range = range
        this.size = size
        this.pierce = pierce
        this.gravity = gravity
        this.acceleration = acceleration
        return this
    }

    /**
     * Change bolt: `speed` > 0 sets the speed, then `factor` multiplies it (kept
     * within 0.05–4, the direction stays); null keeps acceleration / gravity; range
     * `reset` starts the distance flown again, `extend` adds `extraRange`;
     * `size` > 0 sets the hit radius; pierce and redirects are added (redirects only on a
     * bolt that obeys clicks and isn't on its way back).
     */
    fun change(
        speed: Double, factor: Double, acceleration: Double?, gravity: Boolean?, rangeMode: String, extraRange: Double,
        size: Double, morePierce: Int, moreRedirects: Int,
    ) {
        val now = vel.length()
        if (now > 1.0E-9) {
            var next = if (speed > 0) speed else now
            next = maxOf(MIN_SPEED, minOf(MAX_SPEED, next * factor))
            vel = vel.clone().multiply(next / now)
        }
        if (acceleration != null) this.acceleration = acceleration
        if (gravity != null) this.gravity = gravity
        when (rangeMode) {
            "reset" -> travelled = 0.0
            "extend" -> range += extraRange
        }
        if (size > 0) this.size = size
        pierce += maxOf(0, morePierce)
        if (moreRedirects > 0 && !returning && redirectable) redirectsLeft += moreRedirects
    }

    fun redirectable(yes: Boolean): Bolt {
        redirectable = yes
        return this
    }

    companion object {
        const val MIN_SPEED: Double = 0.05
        const val MAX_SPEED: Double = 4.0
    }
}
