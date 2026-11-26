package me.hektortm.wossystems.systems.loottables.model

import me.hektortm.wossystems.database.BaseEntity
import me.hektortm.wossystems.database.annotation.Column
import me.hektortm.wossystems.database.annotation.Table
import java.util.concurrent.ThreadLocalRandom

/**
 * A loot table: how many items one roll gives, its display name and its weighted items.
 * An item with a weight of 0 or less is never drawn.
 */
@Table("loottables")
class Loottable(
    id: String?,
    @field:Column(notNull = true, defaultValue = "1") val amount: Int,
    @field:Column val name: String?,
    /** Child-table relationship — not stored in the loottables row itself. */
    val items: List<LoottableItem>,
) : BaseEntity(id) {

    /** One item drawn by weight. Throws when no item has a weight. */
    fun getRandom(): LoottableItem = draw(totalWeightOrThrow())

    /** [amount] items, each drawn by weight. */
    fun getRandomItems(): List<LoottableItem> = getRandomItems(amount)

    /** `count` items, each drawn by weight (the same item can come more than once). */
    fun getRandomItems(count: Int): List<LoottableItem> {
        if (count <= 0) return emptyList()
        val total = totalWeightOrThrow()
        return List(count) { draw(total) }
    }

    fun getTotalWeight(): Int = items.sumOf { if (it.weight > 0) it.weight else 0 }

    private fun totalWeightOrThrow(): Int {
        val total = getTotalWeight()
        check(total != 0) { "No items in loot table" }
        return total
    }

    private fun draw(total: Int): LoottableItem {
        val r = ThreadLocalRandom.current().nextInt(total)
        var cumulative = 0
        for (item in items) {
            if (item.weight <= 0) continue
            cumulative += item.weight
            if (r < cumulative) return item
        }
        throw IllegalStateException("No items in loot table")
    }
}
