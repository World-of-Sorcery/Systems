package me.hektortm.wossystems.systems.crecipes

import me.hektortm.wossystems.systems.crecipes.model.Crecipe
import java.util.Locale
import java.util.function.Predicate

/**
 * The decisions about a custom recipe that need no server: whether what lies
 * in a grid is the recipe, whether the recipe is complete, and what its
 * commands and its server key look like.
 *
 * A grid is a list of keys, one per slot, `null` for an empty slot:
 * `citem:<id>` for a custom item, `item:<MATERIAL>` for any other
 * item (see [Crecipe.citemKey] and [Crecipe.itemKey]).
 */
object CrecipeRules {

    private val KEY_UNSAFE = Regex("[^a-z0-9._-]")

    /**
     * Whether the conditions let a player craft: without conditions always;
     * with match type `one` when any is met, otherwise when all are.
     */
    @JvmStatic
    fun allowed(matchtype: String?, conditions: Int, met: Int): Boolean {
        if (conditions == 0) return true
        return if ("one".equals(matchtype, ignoreCase = true)) met > 0 else met == conditions
    }

    // ── shapes ─────────────────────────────────────────────────────────────────

    /** A grid without its empty outer rows and columns. */
    @JvmRecord
    data class Shape<T>(val width: Int, val height: Int, val cells: List<T>) {
        fun at(column: Int, row: Int): T = cells[row * width + column]
    }

    /**
     * Cuts the empty rows and columns off the sides of a grid, so a recipe
     * drawn in one corner fits anywhere. A grid with nothing in it has width 0.
     */
    @JvmStatic
    fun <T> trim(cells: List<T>, width: Int, empty: Predicate<T>): Shape<T> {
        val height = if (width == 0) 0 else cells.size / width
        var left = width
        var right = -1
        var top = height
        var bottom = -1
        for (row in 0 until height) {
            for (column in 0 until width) {
                if (empty.test(cells[row * width + column])) continue
                left = minOf(left, column)
                right = maxOf(right, column)
                top = minOf(top, row)
                bottom = maxOf(bottom, row)
            }
        }
        if (right < 0) return Shape(0, 0, listOf())
        val out = ArrayList<T>()
        for (row in top..bottom) {
            for (column in left..right) out.add(cells[row * width + column])
        }
        return Shape(right - left + 1, bottom - top + 1, out)
    }

    /** A shaped recipe's 9 slots without the empty sides. */
    @JvmStatic
    fun shape(slots: List<Crecipe.Slot>): Shape<Crecipe.Slot> = trim(slots, 3) { it.isEmpty }

    // ── matching ───────────────────────────────────────────────────────────────

    /**
     * Whether the grid holds the shaped recipe: the same layout anywhere in
     * the grid, also mirrored left to right, every slot holding one of the
     * items it accepts and nothing lying outside it.
     *
     * @param gridWidth 3 for a crafting table, 2 for the inventory grid
     */
    @JvmStatic
    fun matchesShaped(slots: List<Crecipe.Slot>, grid: List<String?>, gridWidth: Int): Boolean {
        val recipe = shape(slots)
        val placed = trim(grid, gridWidth) { it == null }
        if (recipe.width == 0 || recipe.width != placed.width || recipe.height != placed.height) return false
        return fits(recipe, placed, false) || fits(recipe, placed, true)
    }

    private fun fits(recipe: Shape<Crecipe.Slot>, placed: Shape<String?>, mirrored: Boolean): Boolean {
        for (row in 0 until recipe.height) {
            for (column in 0 until recipe.width) {
                val slot = recipe.at(if (mirrored) recipe.width - 1 - column else column, row)
                if (!accepts(slot, placed.at(column, row))) return false
            }
        }
        return true
    }

    /** An empty slot wants nothing; any other wants one of its items. */
    private fun accepts(slot: Crecipe.Slot, key: String?): Boolean =
        if (slot.isEmpty) key == null else key != null && slot.keys.contains(key)

    /**
     * Whether the grid holds the shapeless recipe: as many items as the recipe
     * has slots, each slot getting one item it accepts, in any order.
     */
    @JvmStatic
    fun matchesShapeless(slots: List<Crecipe.Slot>, grid: List<String?>): Boolean {
        val placed = grid.filterNotNull()
        if (slots.isEmpty() || placed.size != slots.size) return false
        return assign(slots, 0, placed, BooleanArray(placed.size))
    }

    /** Gives slot `index` and every later one an item of their own (alternatives make a first-fit wrong). */
    private fun assign(slots: List<Crecipe.Slot>, index: Int, placed: List<String>, used: BooleanArray): Boolean {
        if (index == slots.size) return true
        val wanted = slots[index].keys
        for (i in placed.indices) {
            if (used[i] || !wanted.contains(placed[i])) continue
            used[i] = true
            if (assign(slots, index + 1, placed, used)) return true
            used[i] = false
        }
        return false
    }

    /** Whether template, base and addition are what the smithing recipe wants (an empty slot wants nothing). */
    @JvmStatic
    fun matchesSmithing(slots: List<Crecipe.Slot>, inputs: List<String?>): Boolean {
        if (slots.size != 3 || inputs.size != 3) return false
        return (0 until 3).all { accepts(slots[it], inputs[it]) }
    }

    /** Whether the grid holds the crafting recipe (shaped or shapeless). */
    @JvmStatic
    fun matchesCrafting(recipe: Crecipe, grid: List<String?>, gridWidth: Int): Boolean {
        if (Crecipe.SHAPED == recipe.type) return matchesShaped(recipe.slots, grid, gridWidth)
        return Crecipe.SHAPELESS == recipe.type && matchesShapeless(recipe.slots, grid)
    }

    /** The first of the recipes (in the order given) the grid holds, or `null`. */
    @JvmStatic
    fun findCrafting(recipes: Collection<Crecipe>, grid: List<String?>, gridWidth: Int): Crecipe? =
        recipes.firstOrNull { matchesCrafting(it, grid, gridWidth) }

    // ── completeness ───────────────────────────────────────────────────────────

    /**
     * Why a recipe can't be used yet, or `null` if it is complete. A
     * recipe may be saved half built; such a recipe is left out in game.
     */
    @JvmStatic
    fun problem(recipe: Crecipe): String? {
        if (recipe.result.id.isBlank()) return "it has no result"
        val slots = recipe.slots
        return when (recipe.type) {
            Crecipe.SHAPED -> if (slots.size == 9 && shape(slots).width > 0) null else "it has no ingredients"
            Crecipe.SHAPELESS -> when {
                slots.isEmpty() || slots.size > 9 -> "it needs one to nine ingredients"
                slots.any { it.isEmpty } -> "one of its ingredients is empty"
                else -> null
            }
            Crecipe.COOKING -> when {
                slots.size != 1 || slots[0].isEmpty -> "it has no ingredient"
                recipe.cooking.stations.isEmpty() -> "it has no station"
                else -> null
            }
            Crecipe.SMITHING -> when {
                slots.size != 3 || slots[1].isEmpty -> "it has no base item"
                slots[0].isEmpty && slots[2].isEmpty -> "it needs a template or an addition"
                else -> null
            }
            else -> "its type '" + recipe.type + "' is unknown"
        }
    }

    /**
     * What tells two crafting recipes with the same layout apart from the
     * others: equal for recipes that want the same items in the same places
     * (shapeless: in any order). Mirrored twins are not found.
     */
    @JvmStatic
    fun layout(recipe: Crecipe): String {
        val parts = ArrayList<String>()
        if (Crecipe.SHAPED == recipe.type) {
            val shape = shape(recipe.slots)
            parts.add(shape.width.toString() + "x" + shape.height)
            for (slot in shape.cells) parts.add(sorted(slot.keys))
        } else {
            for (slot in recipe.slots) parts.add(sorted(slot.keys))
            parts.sort()
            parts.add(0, "any")
        }
        return parts.joinToString("|")
    }

    private fun sorted(keys: Set<String>): String = keys.sorted().joinToString(",")

    // ── the recipe book ────────────────────────────────────────────────────────

    /** What a player's recipe book needs: entries to add and entries to take out. */
    data class BookUpdate<K>(val discover: List<K>, val undiscover: List<K>) {
        val isEmpty: Boolean
            get() = discover.isEmpty() && undiscover.isEmpty()
    }

    /** The entries whose wanted state differs from what the player's book holds; the others are left alone. */
    @JvmStatic
    fun <K> bookUpdate(entries: Collection<K>, wanted: (K) -> Boolean, discovered: (K) -> Boolean): BookUpdate<K> {
        val discover = ArrayList<K>()
        val undiscover = ArrayList<K>()
        for (key in entries) {
            val want = wanted(key)
            if (want == discovered(key)) continue
            if (want) discover.add(key) else undiscover.add(key)
        }
        return BookUpdate(discover, undiscover)
    }

    // ── keys, commands, numbers ────────────────────────────────────────────────

    /**
     * The name of the server recipe for a recipe id (and, for cooking, a
     * station): lowercase, anything a key may not hold replaced by `_`.
     */
    @JvmStatic
    fun keyName(id: String, station: String?): String {
        val name = "crecipe/" + id.lowercase(Locale.ROOT).replace(KEY_UNSAFE, "_")
        return if (station == null) name else "$name/$station"
    }

    /** The commands with `{crafted}` replaced by how many items were made. */
    @JvmStatic
    fun fill(commands: List<String>, crafted: Int): List<String> = commands.map { it.replace("{crafted}", crafted.toString()) }

    /** A cook time in seconds as ticks: at least one tick, 10 seconds for a value that makes no sense. */
    @JvmStatic
    fun ticks(seconds: Double): Int {
        if (seconds.isNaN() || seconds <= 0) return 200
        return maxOf(1L, minOf(Math.round(seconds * 20), 72000L)).toInt()
    }

    /**
     * How many items a click made, from what the player carried before and
     * after it. A click that dropped the result leaves nothing behind, so it
     * counts as one craft; any other click that added nothing made nothing.
     */
    @JvmStatic
    fun crafted(before: Int, after: Int, dropped: Boolean, perCraft: Int): Int {
        if (after > before) return after - before
        return if (dropped) perCraft else 0
    }
}
