package me.hektortm.wossystems.systems.magic.ring

import me.hektortm.wossystems.WoSSystems
import me.hektortm.wossystems.systems.citems.Keys
import me.hektortm.wossystems.systems.guis.GuiBackground
import me.hektortm.wossystems.systems.guis.GuiRules
import me.hektortm.wossystems.systems.magic.MagicData
import me.hektortm.wossystems.systems.magic.MagicRules
import me.hektortm.wossystems.systems.magic.MagicSystem
import me.hektortm.wossystems.systems.magic.MagicText
import me.hektortm.wossystems.text.ColorText
import net.kyori.adventure.text.Component
import net.kyori.adventure.text.format.TextDecoration
import org.bukkit.Bukkit
import org.bukkit.Material
import org.bukkit.NamespacedKey
import org.bukkit.entity.Player
import org.bukkit.inventory.ItemStack

/** The items and screen helpers the spellbook and the spell picker share. */
internal object SpellbookItems {

    /**
     * A spell as the spellbook shows it (spec §5, §6): its spellbook icon, its name and
     * description in colour, level and XP bar (spells with levels), mana and cooldown at the
     * player's level; mastered adds the glint and the mastered tooltip style. Callers add
     * the context line.
     */
    fun spellIcon(magic: MagicSystem, p: Player, id: String): ItemStack {
        val s = magic.stores.spell(id)
        val model = if (s == null || s.bookIcon().isBlank()) null else GuiRules.resourceKey(s.bookIcon(), "wos")
        val item = ItemStack(if (model == null) Material.ENCHANTED_BOOK else Material.PAPER)
        val m = item.itemMeta
        if (model != null) m.itemModel = NamespacedKey(model.namespace, model.path)
        if (s == null) {
            m.displayName(color(id))
            item.itemMeta = m
            return item
        }
        val pr = magic.players.data(p)?.progress(id) ?: MagicData.Progress.START
        val max = s.maxLevel()
        val mastered = SpellTooltip.mastered(pr.level, max)
        val level = maxOf(1, minOf(pr.level, max))
        val set = magic.stores.settings
        m.displayName(color(SpellTooltip.displayName(s.name(), mastered)))

        val lore = SpellTooltip.descriptionLines(s.description).mapTo(ArrayList()) { color(it) }
        if (max > 1) {
            if (lore.isNotEmpty()) lore.add(Component.empty())
            val full = glyph(magic, set.xpBarFull)
            val empty = glyph(magic, set.xpBarEmpty)
            if (mastered) {
                lore.add(color(MagicText.text("book.mastered")))
                lore.add(color(SpellTooltip.bar(SpellTooltip.SEGMENTS, true, full, empty)))
            } else {
                val next = s.xpToNext(level)
                val bar = SpellTooltip.bar(SpellTooltip.filledSegments(pr.xp, next), false, full, empty)
                lore.add(color(MagicText.text("book.level", "%level%", level.toString(), "%max%", max.toString())))
                lore.add(color(MagicText.text("book.xp", "%bar%", bar, "%xp%", MagicRules.manaText(pr.xp), "%next%", MagicRules.manaText(next))))
            }
        }
        if (lore.isNotEmpty()) lore.add(Component.empty())
        val tier = s.at(level)
        lore.add(color(MagicText.text("book.stats", "%mana%", MagicRules.manaText(tier.manaCost()), "%cooldown%", seconds(tier.cooldown()))))
        m.lore(lore)
        if (mastered) {
            m.setEnchantmentGlintOverride(true)
            GuiRules.resourceKey(set.masteredTooltip, "wos")?.let { m.tooltipStyle = NamespacedKey(it.namespace, it.path) }
        }
        item.itemMeta = m
        return item
    }

    /** The hotbar slot (0–8) of the player's own wand: the held one first; -1 if it isn't in the hotbar. */
    fun wandSlot(magic: MagicSystem, p: Player): Int {
        val held = p.inventory.heldItemSlot
        if (magic.wands.isOwnWand(p.inventory.getItem(held), p)) return held
        return (0 until 9).firstOrNull { magic.wands.isOwnWand(p.inventory.getItem(it), p) } ?: -1
    }

    fun named(material: Material, name: String, vararg lore: String): ItemStack {
        val item = ItemStack(material)
        val m = item.itemMeta
        m.displayName(color(name))
        if (lore.isNotEmpty()) m.lore(lore.map { color(it) })
        item.itemMeta = m
        return item
    }

    fun addLore(item: ItemStack, line: String) {
        val m = item.itemMeta
        m.lore((m.lore() ?: listOf()) + color(line))
        item.itemMeta = m
    }

    /** `&` / `§` / hex colour text as an item line (not italic). */
    fun color(text: String): Component = ColorText.component(text).decoration(TextDecoration.ITALIC, false)

    /**
     * [title] with the background glyph [id] (a magic setting, "" = none) behind a
     * 6-row screen; just the title for an unknown glyph or one that isn't a 6-row background.
     */
    fun withBackground(magic: MagicSystem, id: String, title: Component): Component =
        if (id.isEmpty()) title else GuiBackground.titleWith(magic.glyph(id), 6, title)

    /** Runs a screen change on the next tick (opening an inventory inside a click event is unsafe). */
    fun later(p: Player, r: () -> Unit) {
        Bukkit.getScheduler().runTask(WoSSystems.getInstance(), Runnable {
            if (p.isOnline) r()
        })
    }

    /** A wand for looking at only: without the owner stamp it is no wand anywhere it might end up. */
    fun displayOnly(wand: ItemStack): ItemStack {
        val copy = wand.clone()
        val m = copy.itemMeta
        m.persistentDataContainer.remove(Keys.WAND_OWNER.get())
        m.persistentDataContainer.remove(Keys.WAND.get())
        copy.itemMeta = m
        return copy
    }

    private fun glyph(magic: MagicSystem, id: String): String? = if (id.isEmpty()) null else magic.glyph(id)?.character()

    private fun seconds(v: Double): String = if (v == Math.rint(v)) v.toLong().toString() else (Math.round(v * 10) / 10.0).toString()
}
