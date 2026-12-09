package me.hektortm.wossystems.systems.interactions

import kotlin.math.floor

/**
 * The rules of `is_looking_at` / `is_not_looking_at`: a row passes while the player looks at
 * the target its value names ([parseTarget]: the bound NPC or block, or a display of the row's
 * interaction), within a distance in blocks (the condition's parameter, [DEFAULT_DISTANCE]
 * when empty), with nothing solid in between.
 * No server types; the Bukkit side is [LookTargets].
 */
object LookRules {
    const val DEFAULT_DISTANCE = 6.0
    const val LOOKING = "is_looking_at"
    const val NOT_LOOKING = "is_not_looking_at"

    /** What the condition's value aims at. */
    sealed interface Target {
        /** `self` or empty: the bound NPC or block. */
        data object Binding : Target

        /** `display`: any display of the row's interaction. */
        data object AnyDisplay : Target

        /** `display:<id>`: that display of the row's interaction. */
        data class Display(val id: Int) : Target
    }

    /** Reads the condition's value; null = a target this plugin doesn't know (both conditions fail). */
    fun parseTarget(value: String?): Target? {
        val v = value?.trim()?.lowercase()
        if (v.isNullOrEmpty() || v == "self") return Target.Binding
        if (v == "display") return Target.AnyDisplay
        if (!v.startsWith("display:")) return null
        return v.removePrefix("display:").toIntOrNull()?.let { Target.Display(it) }
    }

    /**
     * The boxes a display target is looked at by: each display's touch box where it stands from
     * [anchor] (shown or not). Null when a picked display is not among [displays] (deleted).
     */
    fun displayBoxes(target: Target, displays: List<Pair<Int, DisplaySettings>>, anchor: DisplaySettings.Vec3): List<DisplayRules.Box>? {
        val chosen = when (target) {
            Target.Binding -> return emptyList()
            Target.AnyDisplay -> displays
            is Target.Display -> displays.filter { it.first == target.id }.ifEmpty { return null }
        }
        return chosen.map { (_, s) -> DisplayRules.touchBox(s, anchor.x + s.offset.x, anchor.y + s.offset.y, anchor.z + s.offset.z) }
    }

    /** Where a binding is. */
    sealed interface Spot {
        data class Npc(val id: Int) : Spot
        data class Block(val world: String, val x: Int, val y: Int, val z: Int) : Spot
    }

    /** The distance a parameter names: empty → the default; not a number above 0 → null (invalid). */
    fun maxDistance(parameter: String?): Double? {
        val p = parameter?.trim()
        if (p.isNullOrEmpty()) return DEFAULT_DISTANCE
        val d = p.toDoubleOrNull() ?: return null
        return d.takeIf { it.isFinite() && it > 0 }
    }

    /** Reads `npc:<id>` and `block:<world>:<x>:<y>:<z>` (coordinates as written, floored). */
    fun parseKey(key: String?): Spot? {
        if (key == null) return null
        if (key.startsWith("npc:")) return key.removePrefix("npc:").toIntOrNull()?.let { Spot.Npc(it) }
        if (!key.startsWith("block:")) return null
        val parts = key.removePrefix("block:").split(':')
        if (parts.size < 4) return null
        val world = parts.dropLast(3).joinToString(":")
        val (x, y, z) = parts.takeLast(3).map { it.toDoubleOrNull()?.takeIf { d -> d.isFinite() } ?: return null }
        if (world.isEmpty()) return null
        return Spot.Block(world, floor(x).toInt(), floor(y).toInt(), floor(z).toInt())
    }

    /** Looking: the target was hit and no block was hit before it. */
    fun looking(targetHit: Double?, blockHit: Double?): Boolean =
        targetHit != null && (blockHit == null || blockHit >= targetHit - 1e-6)

    /** Whether any of these condition names is one of the two. */
    fun usesLooking(names: Collection<String?>): Boolean =
        names.any { it.equals(LOOKING, ignoreCase = true) || it.equals(NOT_LOOKING, ignoreCase = true) }
}
