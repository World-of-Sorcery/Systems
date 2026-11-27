package me.hektortm.wossystems.placeholder

import java.util.function.Function
import java.util.regex.Pattern

/**
 * Finds `{placeholder}` tokens in text and swaps in their values. Pure:
 * what a token means is up to the caller ([PlaceholderResolver]).
 *
 * A token is `{name}`, `{namespace.key}` or `{namespace.key:id}`: letters, digits and `_` (the
 * id may also hold `- . : /`); also `{glyph:id}`, `{shift:n}` and `{text:sheet:words}`
 * (namespace text, key the sheet, id the words). Anything else between braces, like the JSON
 * of a `tellraw` command, is left as it is, and so is a token whose lookup returns `null`
 * (unknown, so a typo stays visible).
 */
object Placeholders {

    private val TOKEN: Pattern =
        Pattern.compile("(glyph|shift):[A-Za-z0-9_-]+|text:[a-z0-9_]+:[^{}]*|[A-Za-z0-9_]+(\\.[A-Za-z0-9_]+(:[A-Za-z0-9_.:/-]+)?)?")

    /** A token split into its parts; `key` and `id` are null when absent. */
    @JvmRecord
    data class Token(val raw: String, val namespace: String, val key: String?, val id: String?) {
        /** A token without a namespace: `{name}`. */
        fun isBare(): Boolean = key == null
    }

    /** The token, or null if `raw` (without braces) isn't one. */
    @JvmStatic
    fun parse(raw: String): Token? {
        if (!TOKEN.matcher(raw).matches()) return null
        if (raw.startsWith("glyph:") || raw.startsWith("shift:")) {
            val c = raw.indexOf(':')
            return Token(raw, raw.substring(0, c), "", raw.substring(c + 1))
        }
        if (raw.startsWith("text:")) {
            // {text:sheet:words}: key is the glyph sheet, id the words (anything but braces).
            val c = raw.indexOf(':', 5)
            return Token(raw, "text", raw.substring(5, c), raw.substring(c + 1))
        }
        val dot = raw.indexOf('.')
        if (dot < 0) return Token(raw, raw, null, null)
        val namespace = raw.substring(0, dot)
        val rest = raw.substring(dot + 1)
        val colon = rest.indexOf(':')
        return if (colon < 0) {
            Token(raw, namespace, rest, null)
        } else {
            Token(raw, namespace, rest.substring(0, colon), rest.substring(colon + 1))
        }
    }

    /** Namespaces whose value is the same for every player and every binding. */
    private val PLAYER_FREE = setOf("glyph", "shift", "text", "global_stats")

    /**
     * Whether `text` may read differently for two players (or two bindings): it holds a token
     * that is not a glyph, shift, glyph-sheet text or global stat. Bare tokens (a constant may
     * hold player tokens), custom item texts and leaderboards (the viewer's own rank) count as
     * per player, so does an unknown token.
     */
    @JvmStatic
    fun perPlayer(text: String?): Boolean {
        var per = false
        replace(text) { token ->
            if (token.isBare() || token.namespace !in PLAYER_FREE) per = true
            null
        }
        return per
    }

    /** `input` with every token that `lookup` knows replaced by its value. */
    @JvmStatic
    fun replace(input: String?, lookup: Function<Token, String?>): String? {
        if (input == null || input.indexOf('{') < 0) return input
        val out = StringBuilder(input.length)
        var i = 0
        while (i < input.length) {
            val open = input.indexOf('{', i)
            val close = if (open < 0) -1 else input.indexOf('}', open + 1)
            if (close < 0) {
                out.append(input, i, input.length)
                break
            }
            // A '{' inside the braces: this one isn't a token, look again from the inner one.
            val inner = input.indexOf('{', open + 1)
            if (inner in 0 until close) {
                out.append(input, i, inner)
                i = inner
                continue
            }
            out.append(input, i, open)
            val token = parse(input.substring(open + 1, close))
            val value = if (token == null) null else lookup.apply(token)
            out.append(value ?: input.substring(open, close + 1))
            i = close + 1
        }
        return out.toString()
    }

    /**
     * Lines with their tokens replaced; a value with line breaks (like a custom
     * item's lore) becomes several lines.
     */
    @JvmStatic
    fun replaceLines(lines: List<String?>, lookup: Function<Token, String?>): MutableList<String?> {
        val out = ArrayList<String?>(lines.size)
        for (line in lines) {
            val replaced = replace(line, lookup)
            if (replaced == null || replaced.indexOf('\n') < 0) out.add(replaced) else out.addAll(replaced.split("\n"))
        }
        return out
    }
}
