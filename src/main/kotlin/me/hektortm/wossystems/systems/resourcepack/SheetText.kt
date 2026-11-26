package me.hektortm.wossystems.systems.resourcepack

/**
 * Text written with a glyph sheet (`{text:sheet:Quest Complete}`): each character that
 * a cell of the sheet stands for becomes that cell's glyph character. A character the sheet
 * has no cell for uses the other case's cell if there is one, else stays as it is (spaces,
 * digits …, drawn by the normal font). A sheet with a letter overlap of n px gets a -n px shift
 * between two cells: 1 closes the 1 px the game adds after every glyph (the cells touch, a band
 * like fontline), 2 pulls them 1 px over each other's edge. Pure.
 */
object SheetText {

    /** A sheet's letters (letter code point → the cell's glyph character) and how many px two are pulled together. */
    @JvmRecord
    data class Sheet(val letters: Map<Int, String>, val overlap: Int)

    /** sheet → its letters, from the glyphs that are sheet cells with a letter. */
    @JvmStatic
    fun index(glyphs: Collection<Glyph>): Map<String, Sheet> {
        val letters = HashMap<String, MutableMap<Int, String>>()
        val overlap = HashMap<String, Int>()
        for (g in glyphs) {
            val sheet = g.sheet
            val letter = g.letter
            if (sheet == null || letter.isNullOrEmpty()) continue
            letters.getOrPut(sheet) { HashMap() }[letter.codePointAt(0)] = g.character()
            overlap.merge(sheet, g.lettersOverlap) { a, b -> maxOf(a, b) }
        }
        val out = HashMap<String, Sheet>()
        letters.forEach { (sheet, map) -> out[sheet] = Sheet(map, overlap.getOrDefault(sheet, 0)) }
        return out
    }

    /** `text` written with a sheet's letters; null if the sheet has no letters (unknown). */
    @JvmStatic
    fun write(sheet: Sheet?, text: String): String? {
        if (sheet == null || sheet.letters.isEmpty()) return null
        val letters = sheet.letters
        val gap = if (sheet.overlap > 0) Shift.of(-sheet.overlap) else null
        val out = StringBuilder(text.length * 2)
        var afterCell = false
        var i = 0
        while (i < text.length) {
            val cp = text.codePointAt(i)
            i += Character.charCount(cp)
            val cell = cellOf(letters, cp)
            if (cell == null) {
                out.appendCodePoint(cp)
                afterCell = false
                continue
            }
            if (afterCell && gap != null) out.append(gap)
            out.append(cell)
            afterCell = true
        }
        return out.toString()
    }

    private fun cellOf(letters: Map<Int, String>, cp: Int): String? =
        letters[cp] ?: letters[Character.toUpperCase(cp)] ?: letters[Character.toLowerCase(cp)]
}
