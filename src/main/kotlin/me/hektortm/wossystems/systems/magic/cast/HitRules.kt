package me.hektortm.wossystems.systems.magic.cast

/**
 * Who a spell may hit and harm (magic spec §2, §3.4, §8), without the server:
 * - shapes never hit NPCs; projectiles and beams never their caster; an area hits its
 *   caster when its `hits_caster` is on (your own fire zone hurts you);
 * - an effect's `affects` filters players / mobs;
 * - a harmful effect on another player needs PvP (the gate); the caster may always be
 *   harmed by their own area.
 */
object HitRules {

    /** Whether a shape hits an entity at all (its outlet runs for it). */
    @JvmStatic
    fun shapeHits(isCaster: Boolean, isNpc: Boolean, mayHitCaster: Boolean): Boolean {
        if (isNpc) return false
        return !isCaster || mayHitCaster
    }

    /** An effect's `affects` filter (`caster` is resolved before: the target is the caster). */
    @JvmStatic
    fun affects(filter: String, isPlayer: Boolean): Boolean = when (filter) {
        "players" -> isPlayer
        "mobs" -> !isPlayer
        else -> true
    }

    /**
     * Whether acting on a target earns hit / kill XP (spec §3.5): never for the caster, except
     * in a spell whose every effect is on the caster.
     */
    @JvmStatic
    fun givesXp(targetIsCaster: Boolean, casterOnly: Boolean): Boolean = !targetIsCaster || casterOnly

    /** Whether an effect may act on its target. */
    @JvmStatic
    fun mayAffect(harmful: Boolean, targetIsCaster: Boolean, targetIsPlayer: Boolean, pvpAllows: Boolean): Boolean {
        if (targetIsCaster || !targetIsPlayer || !harmful) return true
        return pvpAllows
    }
}
