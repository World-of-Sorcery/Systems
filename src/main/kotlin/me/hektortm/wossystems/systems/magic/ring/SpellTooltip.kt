package me.hektortm.wossystems.systems.magic.ring

import me.hektortm.wossystems.text.ColorText
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer
import kotlin.math.floor

/**
 * The text of a spell in the spellbook (spec 2026-11-11 §6, §7), as `&` colour text
 * for `ColorText`. Pure, so it is tested without a server.
 */
object SpellTooltip {

    const val SEGMENTS = 10
    private const val FALLBACK_FULL = "■"
    private const val FALLBACK_EMPTY = "□"

    /**
     * A line that sets its own colour first: `&c`, `§c`, `§x…`, `&#RRGGBB`, `<#RRGGBB>`,
     * `#RRGGBB`. Format codes (`&l`, `&o` …) are no colour.
     */
    private val STARTS_COLOURED = Regex("^(?:[&§][0-9a-fA-FxX]|&#[0-9a-fA-F]{6}|<#[0-9a-fA-F]{6}>|#[0-9a-fA-F]{6}).*", RegexOption.DOT_MATCHES_ALL)

    /** Filled bar segments (0–10) for [xp] of [toNext]; nothing to gather = full. */
    fun filledSegments(xp: Double, toNext: Double): Int {
        if (toNext <= 0) return SEGMENTS
        return floor(xp / toNext * SEGMENTS).toInt().coerceIn(0, SEGMENTS)
    }

    /**
     * The bar: filled part aqua (gold when mastered), empty part dark grey. The two glyphs
     * are used only when both are set; otherwise ■ and □.
     */
    fun bar(filled: Int, mastered: Boolean, fullGlyph: String?, emptyGlyph: String?): String {
        val glyphs = !fullGlyph.isNullOrEmpty() && !emptyGlyph.isNullOrEmpty()
        val full = if (glyphs) fullGlyph else FALLBACK_FULL
        val empty = if (glyphs) emptyGlyph else FALLBACK_EMPTY
        val b = StringBuilder()
        if (filled > 0) b.append(if (mastered) "&6" else "&b").append(full.repeat(filled))
        if (filled < SEGMENTS) b.append("&8").append(empty.repeat(SEGMENTS - filled))
        return b.toString()
    }

    /** One lore line per line of the description; a line without its own colour starts grey. */
    fun descriptionLines(description: String?): List<String> {
        if (description.isNullOrEmpty()) return listOf()
        return description.split(Regex("\r?\n")).map { if (it.isEmpty() || STARTS_COLOURED.matches(it)) it else "&7$it" }
    }

    /** The item name: the spell's own colours, else light purple; mastered adds gold stars. */
    fun displayName(name: String, mastered: Boolean): String {
        val coloured = STARTS_COLOURED.matches(name)
        if (!mastered) return if (coloured) name else "&d$name"
        return "&6✦ " + (if (coloured) "&r" else "&6") + name + " &6✦"
    }

    /** The name as players read it: every colour and format code taken out (for the search). */
    fun plainName(name: String): String = PlainTextComponentSerializer.plainText().serialize(ColorText.component(name))

    /** Mastered: the spell has levels and the player is at (or past) the top one. */
    fun mastered(level: Int, maxLevel: Int): Boolean = maxLevel > 1 && level >= maxLevel
}
