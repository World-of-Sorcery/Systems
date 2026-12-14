package me.hektortm.wossystems.systems.fishing

import me.hektortm.wosCore.Utils
import me.hektortm.wossystems.WoSSystems
import net.kyori.adventure.text.Component
import net.kyori.adventure.text.format.TextDecoration
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer
import org.bukkit.NamespacedKey
import org.bukkit.inventory.ItemStack
import org.bukkit.inventory.meta.ItemMeta
import org.bukkit.persistence.PersistentDataType
import org.bukkit.plugin.java.JavaPlugin

/**
 * A caught fish's size (spec "A cast" step 4, "Calls" 5): the one owner of the size key
 * (`wossystems:fish_size`, a double, in cm) and of the size line in the item's lore.
 *
 * The line is recognised by a second key (`fish_size_lines`, how many trailing lore lines were
 * appended here), never by its text: a refresh that keeps the lore drops those lines first, so
 * the line is always there exactly once. A caught fish gets its size with [set]; the citem refresh calls
 * [copy] (the item that replaces it) and [addLine] (the lore rebuilt by a lore page switch); an item
 * without a size is never touched.
 */
object FishSize {

    private const val SIZE_KEY = "fish_size"
    private const val LINES_KEY = "fish_size_lines"

    private fun plugin(): WoSSystems = JavaPlugin.getPlugin(WoSSystems::class.java)

    /** The key that holds the size (a double, cm). */
    fun key(): NamespacedKey = NamespacedKey(plugin(), SIZE_KEY)

    private fun linesKey(): NamespacedKey = NamespacedKey(plugin(), LINES_KEY)

    /** The item's size in cm, or null when it has none. */
    fun get(item: ItemStack?): Double? {
        if (item == null || !item.hasItemMeta()) return null
        return item.persistentDataContainer.get(key(), PersistentDataType.DOUBLE)
    }

    /** Stores `size` on the item and shows it as the last lore line (a size set before is replaced). */
    fun set(item: ItemStack, size: Double) {
        val meta = item.itemMeta ?: return
        meta.persistentDataContainer.set(key(), PersistentDataType.DOUBLE, size)
        apply(meta, size, oldLines(meta))
        item.itemMeta = meta
    }

    /** Puts the size of `from` (if it has one) on `to`, with its lore line: the item that replaces it. */
    fun copy(from: ItemStack, to: ItemStack) {
        val size = get(from) ?: return
        set(to, size)
    }

    /**
     * For an item whose lore was just rebuilt from the citem's lore page: appends the size line
     * again (the rebuilt lore holds none). Does nothing when the item has no size.
     */
    fun addLine(meta: ItemMeta) {
        val size = meta.persistentDataContainer.get(key(), PersistentDataType.DOUBLE) ?: return
        apply(meta, size, 0)
    }

    /**
     * `lore` without its last `oldLines` lines (the size line added before) and, when there is a
     * size, with `line(size)` appended: applying it again never doubles the line. No size: only the
     * old lines go.
     */
    fun withSizeLine(lore: List<Component>, size: Double?, line: (Double) -> Component, oldLines: Int = 0): List<Component> {
        val kept = lore.dropLast(oldLines.coerceIn(0, lore.size))
        return if (size == null) kept else kept + line(size)
    }

    /** The size line from the language file (`fishing.yml` `size-lore`). */
    private fun lineOf(size: Double): Component {
        val text = plugin().langManager.getMessage(FishingCast.LANG, "size-lore").replace("%size%", FishingRules.sizeText(size))
        return LegacyComponentSerializer.legacySection().deserialize(Utils.replaceColorPlaceholders(text))
            .decoration(TextDecoration.ITALIC, false)
    }

    private fun oldLines(meta: ItemMeta): Int =
        meta.persistentDataContainer.get(linesKey(), PersistentDataType.INTEGER) ?: 0

    private fun apply(meta: ItemMeta, size: Double?, oldLines: Int) {
        val lore = withSizeLine(meta.lore() ?: emptyList(), size, ::lineOf, oldLines)
        meta.lore(lore.ifEmpty { null })
        val data = meta.persistentDataContainer
        if (size == null) data.remove(linesKey()) else data.set(linesKey(), PersistentDataType.INTEGER, 1)
    }
}
