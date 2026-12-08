package me.hektortm.wossystems.condition

import org.bukkit.World
import org.bukkit.entity.Player

/**
 * The world conditions: the weather of the player's world, the biome at the block they
 * stand on, and the time of the Minecraft day (spec
 * `docs/superpowers/specs/2026-12-08-weather-biome-time-conditions-design.md`).
 *
 * The weather is the whole world's: in a desert the player sees no rain while the world
 * has rain. Content pairs it with a biome condition when that matters.
 */
object WorldConditions {

    /** One day in ticks; the time of day runs 0 to 23999. */
    private const val DAY = 24000

    /** `thunder` during a thunderstorm, `rain` while it rains, else `clear`. */
    fun weather(world: World): String = when {
        thunderstorm(world) -> "thunder"
        world.hasStorm() -> "rain"
        else -> "clear"
    }

    /** Minecraft keeps its thunder flag apart from rain; it only storms while it also rains. */
    private fun thunderstorm(world: World): Boolean = world.hasStorm() && world.isThundering

    /**
     * Whether the world has the named weather (`clear`, `rain`, `thunder`; capitals and
     * spaces ignored). `rain` is also true during a thunderstorm. Null for any other word,
     * so that neither the condition nor its `_not_` twin passes on a typo.
     */
    fun weatherIs(world: World, value: String?): Boolean? = when (value?.trim()?.lowercase()) {
        "clear" -> !world.hasStorm()
        "rain" -> world.hasStorm()
        "thunder" -> thunderstorm(world)
        else -> null
    }

    /** The full id of the biome at the player's block, e.g. `minecraft:plains`. */
    fun biome(player: Player): String = player.location.block.biome.key.toString()

    /**
     * Whether the biome the player is in (its full id, from [biome]) is the one named:
     * `plains` means `minecraft:plains`, a datapack biome needs its full id; capitals and
     * spaces ignored. Null for no biome given.
     */
    fun biomeIs(here: String, value: String?): Boolean? {
        val wanted = value?.trim()?.lowercase()
        if (wanted.isNullOrEmpty()) return null
        val id = if (':' in wanted) wanted else "minecraft:$wanted"
        return here.equals(id, ignoreCase = true)
    }

    /** The time of the world's day, 0 to 23999. */
    fun tick(world: World): Int = (world.time % DAY).toInt()

    /**
     * A tick as written in a condition (a calculation may give `13000.0`).
     *
     * @throws NumberFormatException when it is missing, no number, or outside 0 to 23999
     */
    fun parseTick(text: String?): Int {
        val number = text?.trim()?.toDouble() ?: throw NumberFormatException("no tick")
        if (number.isNaN() || number < 0 || number >= DAY) throw NumberFormatException("tick outside 0 to 23999: $text")
        return number.toInt()
    }

    /** Whether the tick is from start to end, both included; a start after the end runs past 23999. */
    fun timeBetween(tick: Int, start: Int, end: Int): Boolean =
        if (start <= end) tick in start..end else tick >= start || tick <= end
}
