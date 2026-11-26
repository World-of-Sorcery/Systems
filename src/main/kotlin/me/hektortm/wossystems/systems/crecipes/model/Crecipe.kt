package me.hektortm.wossystems.systems.crecipes.model

import java.util.Locale

/**
 * A custom recipe as staff built it in the portal. Its conditions are of type
 * `recipe` with the id `<recipe>:craft`.
 *
 * @param type      shaped, shapeless, cooking or smithing
 * @param slots     shaped: 9, row by row; shapeless: 1 to 9; cooking: 1;
 *                  smithing: template, base, addition
 * @param result    what the recipe gives (`id` empty: not chosen yet)
 * @param category  the recipe book tab
 * @param matchtype all or one of its conditions
 * @param commands  run after a craft (`{crafted}`: how many were made)
 * @param cooking   stations, experience and cook time (cooking only)
 * @param keepBase  smithing: the result keeps the base item's enchantments and damage
 */
@JvmRecord
data class Crecipe(
    val id: String?,
    val type: String,
    val slots: List<Slot>,
    val result: Item,
    val amount: Int,
    val category: String,
    val matchtype: String,
    val commands: List<String>,
    val cooking: Cooking,
    val keepBase: Boolean,
) {

    /** A custom item (`kind` citem) or a vanilla item (`kind` item, `id` a material). */
    @JvmRecord
    data class Item(val kind: String, val id: String) {
        val isCitem: Boolean
            get() = "citem" == kind

        /** What an item in a grid must be to count as this one: `citem:<id>` or `item:<MATERIAL>`. */
        fun key(): String = if (isCitem) citemKey(id) else itemKey(id)
    }

    /** One slot: the items it accepts (none: the slot stays empty). */
    @JvmRecord
    data class Slot(val items: List<Item>, val keys: Set<String>) {
        val isEmpty: Boolean
            get() = items.isEmpty()

        companion object {
            @JvmStatic
            fun of(items: List<Item>): Slot = Slot(java.util.List.copyOf(items), items.mapTo(LinkedHashSet()) { it.key() })
        }
    }

    /** @param ticks the cook time in ticks */
    @JvmRecord
    data class Cooking(val stations: List<String>, val experience: Float, val ticks: Int)

    val isCrafting: Boolean
        get() = SHAPED == type || SHAPELESS == type

    companion object {
        const val SHAPED = "shaped"
        const val SHAPELESS = "shapeless"
        const val COOKING = "cooking"
        const val SMITHING = "smithing"

        @JvmStatic
        fun citemKey(id: String?): String = "citem:$id"

        @JvmStatic
        fun itemKey(material: String): String = "item:" + material.uppercase(Locale.ROOT)
    }
}
