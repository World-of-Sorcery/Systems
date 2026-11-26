package me.hektortm.wossystems.systems.resourcepack

/**
 * A font glyph made in the portal: an icon or a GUI background, shown by one character.
 * `offsetX` moves a background right (+) or left (-) from the centred position (0).
 * A cell of a glyph sheet names its `sheet` and the `letter` it stands for in
 * `{text:sheet:…}` (both null for a plain glyph; the letter null for a cell without one);
 * `lettersOverlap`: how many px the sheet's cells are pulled together in that text (0 keeps
 * the game's 1 px gap, 1 makes them touch, 2 overlaps them by 1 px).
 */
@JvmRecord
data class Glyph(
    val id: String?,
    val kind: String?,
    val codepoint: Int,
    val height: Int,
    val ascent: Int,
    val width: Int,
    val rows: Int,
    val offsetX: Int,
    val sheet: String?,
    val letter: String?,
    val lettersOverlap: Int,
) {
    /** A glyph that is no sheet cell. */
    constructor(id: String?, kind: String?, codepoint: Int, height: Int, ascent: Int, width: Int, rows: Int, offsetX: Int) :
        this(id, kind, codepoint, height, ascent, width, rows, offsetX, null, null, 0)

    /** A glyph without an offset (centred), as an older API sends it. */
    constructor(id: String?, kind: String?, codepoint: Int, height: Int, ascent: Int, width: Int, rows: Int) :
        this(id, kind, codepoint, height, ascent, width, rows, 0)

    /** The character that draws this glyph. */
    fun character(): String = String(Character.toChars(codepoint))
}
