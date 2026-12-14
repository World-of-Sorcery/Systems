package me.hektortm.wossystems.systems.fishing

import me.hektortm.wossystems.systems.fishing.model.FishingItem
import me.hektortm.wossystems.systems.fishing.model.Rarity
import java.util.Locale
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.roundToInt
import kotlin.random.Random

/** The pure rules of a cast (no Bukkit): pool filter, luck, weighted pick, levels, rolls. */
object FishingRules {

    /** No regions on the catch = everywhere; else the player must be in any of them (case-insensitive). */
    fun inRegions(item: FishingItem, playerRegions: List<String>): Boolean {
        if (item.regions.isEmpty()) return true
        return item.regions.any { r -> playerRegions.any { it.equals(r, ignoreCase = true) } }
    }

    /** What an empty pool does, from the `nothing` setting. */
    enum class EmptyAction { MESSAGE, VANILLA }

    /** `vanilla` lets the vanilla catch through; anything else shows the "line broke" message. */
    fun emptyAction(nothing: String?): EmptyAction =
        if (nothing?.trim().equals("vanilla", ignoreCase = true)) EmptyAction.VANILLA else EmptyAction.MESSAGE

    /** Why a catch is not in the pool (the checks that need no player conditions). */
    enum class LeftOut { NO_ITEM, REGION, LEVEL }

    /**
     * The first reason `item` cannot be caught, or `null` when it can (conditions are checked separately):
     * its custom item no longer exists, the player is in none of its regions, or their fishing level is
     * too low (only while levels are on).
     */
    fun leftOut(item: FishingItem, playerRegions: List<String>, level: Int, levelsOn: Boolean, exists: (String) -> Boolean): LeftOut? = when {
        !exists(item.citem) -> LeftOut.NO_ITEM
        !inRegions(item, playerRegions) -> LeftOut.REGION
        levelsOn && level < item.minLevel -> LeftOut.LEVEL
        else -> null
    }

    /**
     * The catches a player can get with their weights in this cast (rod luck applied). A catch whose
     * item no longer exists is left out; `conditionsMet` is asked last, only for the catches that pass the rest.
     */
    fun pool(
        items: Collection<FishingItem>,
        playerRegions: List<String>,
        level: Int,
        levelsOn: Boolean,
        exists: (String) -> Boolean,
        conditionsMet: (FishingItem) -> Boolean,
        luck: Double,
    ): List<Pair<FishingItem, Double>> =
        items.filter { leftOut(it, playerRegions, level, levelsOn, exists) == null && conditionsMet(it) }
            .map { it to weight(it, luck) }

    /** The catch's weight in a cast: rare and above grow by `luck` percent when luck is positive. */
    fun weight(item: FishingItem, luck: Double): Double =
        if (luck > 0 && item.rarity >= Rarity.RARE) item.weight * (1 + luck / 100) else item.weight.toDouble()

    /** Rod luck: the rod citem's value plus 10 per Luck of the Sea level. */
    fun luck(rodValue: Long?, luckOfTheSea: Int): Double = ((rodValue ?: 0L) + 10L * luckOfTheSea).toDouble()

    /**
     * Picks by cumulative weight: the first catch whose running sum exceeds `roll * total`
     * (`roll` in 0 until 1). Empty pool or no weight → `null`.
     */
    fun pick(pool: List<Pair<FishingItem, Double>>, roll: Double): FishingItem? {
        val total = pool.sumOf { it.second }
        if (pool.isEmpty() || total <= 0) return null
        val target = roll * total
        var sum = 0.0
        for ((item, w) in pool) {
            sum += w
            if (sum > target) return item
        }
        return pool.last().first
    }

    /** Each catch's chance in percent (0-100) by id, for the debug view. */
    fun chances(pool: List<Pair<FishingItem, Double>>): Map<String, Double> {
        val total = pool.sumOf { it.second }
        val out = LinkedHashMap<String, Double>()
        if (total <= 0) return out
        for ((item, w) in pool) out.merge(item.id ?: "", w / total * 100) { a, b -> a + b }
        return out
    }

    /** Fishing level (1-based) of `xp`: each step of `levels` is the XP needed for the next level. */
    fun level(xp: Long, levels: List<Int>): Int {
        var left = xp
        var level = 1
        for (step in levels) {
            if (left < step) break
            left -= step
            level++
        }
        return level
    }

    /** The levels reached when XP goes from `xpBefore` to `xpAfter`, in order (empty when none, or no levels). */
    fun levelsGained(xpBefore: Long, xpAfter: Long, levels: List<Int>): List<Int> {
        val before = level(xpBefore, levels)
        val after = level(xpAfter, levels)
        return if (after > before) (before + 1..after).toList() else emptyList()
    }

    /** Amount in `[amountMin, amountMax]`, inclusive. */
    fun rollAmount(item: FishingItem, random: Random): Int {
        val lo = item.amountMin
        val hi = maxOf(item.amountMax, lo)
        return random.nextInt(lo, hi + 1)
    }

    /** Size in cm with one decimal inside the catch's range, or `null` when the catch has no size. */
    fun rollSize(item: FishingItem, random: Random): Double? {
        val min = item.sizeMin ?: return null
        val max = item.sizeMax ?: return null
        val lo = ceil(min * 10 - 1e-9).toLong()
        val hi = floor(max * 10 + 1e-9).toLong()
        if (hi < lo) return (min * 10).roundToInt() / 10.0
        return random.nextLong(lo, hi + 1) / 10.0
    }

    /** Replaces `{amount}` and `{size}` (empty when the catch has no size) in each command line. */
    fun fill(commands: List<String>, amount: Int, size: Double?): List<String> {
        val sizeText = size?.let { sizeText(it) } ?: ""
        return commands.map { it.replace("{amount}", amount.toString()).replace("{size}", sizeText) }
    }

    /** A size as shown to players and written into commands: one decimal, a dot (`12.5`). */
    fun sizeText(size: Double): String = String.format(Locale.ROOT, "%.1f", size)

    /** The colour codes a display text starts with (`§6Legendary` -> `§6`); empty when it starts with none. */
    fun colorOf(display: String): String {
        var end = 0
        while (end + 1 < display.length && display[end] == '§') end += 2
        return display.substring(0, end)
    }

    /** The region reported to quests: the catch's region the player is in, else the player's first, else empty. */
    fun eventRegion(item: FishingItem, playerRegions: List<String>): String {
        for (r in item.regions) if (playerRegions.any { it.equals(r, ignoreCase = true) }) return r
        return playerRegions.firstOrNull() ?: ""
    }
}
