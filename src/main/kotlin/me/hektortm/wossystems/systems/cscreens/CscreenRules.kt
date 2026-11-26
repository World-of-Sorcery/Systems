package me.hektortm.wossystems.systems.cscreens

import me.hektortm.wossystems.placeholder.Placeholders
import java.util.Locale
import kotlin.math.abs

/** The decisions about a custom screen that need no server. */
object CscreenRules {

    /** A typed value is cut after this many characters. */
    const val MAX_VALUE_LENGTH = 256

    private val KEY = Regex("[A-Za-z0-9_]+")
    private val TRAILING_ZEROS = Regex("0+\$")
    private val TRAILING_DOT = Regex("\\.\$")

    /**
     * Whether an element shows: without conditions always; with match type
     * `one` when any condition is met, otherwise when all are.
     */
    @JvmStatic
    fun shows(matchtype: String?, conditions: Int, met: Int): Boolean {
        if (conditions == 0) return true
        return if ("one".equals(matchtype, ignoreCase = true)) met > 0 else met == conditions
    }

    /** An input's key as Minecraft accepts it: letters, digits and `_`. */
    @JvmStatic
    fun validKey(key: String?): Boolean = key != null && KEY.matches(key)

    /** The buttons a screen shows: its own in order, and the exit button below them (null: none). */
    @JvmRecord
    data class Layout<T>(val buttons: List<T>, val exit: T?)

    /**
     * Which of the buttons that pass their conditions a screen of `type`
     * uses: a notice the first normal one, a confirmation the first two, a
     * button screen all of them plus the first exit button; a list of screens
     * and the server links only the exit button.
     *
     * @param passing the buttons whose conditions pass, in order
     * @param exit    which of them are exit buttons (same order)
     */
    @JvmStatic
    fun <T> layout(type: String, passing: List<T>, exit: List<Boolean>): Layout<T> {
        val normal = ArrayList<T>()
        var exitButton: T? = null
        for (i in passing.indices) {
            if (!exit[i]) normal.add(passing[i]) else if (exitButton == null) exitButton = passing[i]
        }
        return when (type) {
            "confirmation" -> Layout(first(normal, 2), null)
            "buttons" -> Layout(normal, exitButton)
            "list", "links" -> Layout(listOf(), exitButton)
            else -> Layout(first(normal, 1), null) // notice
        }
    }

    private fun <T> first(list: List<T>, count: Int): List<T> = if (list.size <= count) list else list.subList(0, count)

    /**
     * A value a player typed or picked, made safe to stand in a command or a
     * message: line breaks and other control characters become spaces, the
     * colour sign is removed, `](` is pulled apart so the value can't
     * form a clickable chat link (`[text](action:…)` runs a command),
     * and it is cut after [MAX_VALUE_LENGTH] characters.
     */
    @JvmStatic
    fun clean(value: String?): String {
        if (value == null) return ""
        val out = StringBuilder(minOf(value.length, MAX_VALUE_LENGTH))
        var i = 0
        while (i < value.length && out.length < MAX_VALUE_LENGTH) {
            var c = value[i++]
            if (c == '§') continue
            if (Character.isISOControl(c)) c = ' '
            if (c == '(' && out.isNotEmpty() && out[out.length - 1] == ']') out.append(' ')
            out.append(c)
        }
        return out.toString().trim { it <= ' ' }
    }

    /** A slider's value as text: `5` for 5.0, `2.5` for 2.5. */
    @JvmStatic
    fun number(value: Float): String {
        if (value.toDouble() == Math.rint(value.toDouble()) && abs(value) < 1e9) return value.toLong().toString()
        val text = String.format(Locale.ROOT, "%.3f", value)
        return text.replace(TRAILING_ZEROS, "").replace(TRAILING_DOT, "")
    }

    /**
     * `text` with every `{input.<key>}` replaced by that input's
     * value; a key the screen doesn't have becomes empty. The values are put in
     * as they are (they are not read for placeholders themselves). With
     * `inputs` null (not a screen's commands) the text stays as written.
     * A key with a dot is a local value of another kind, filled as
     * `{<namespace>.<key>}`: an interaction run by a spell hit has
     * `hit.spell` … (`SpellHits`); unknown ones stay as written.
     */
    @JvmStatic
    fun fillInputs(text: String?, inputs: Map<String, String>?): String? {
        if (inputs == null) return text
        return Placeholders.replace(text) { token ->
            if (token.key == null || token.id != null) {
                null
            } else if ("input" == token.namespace) {
                inputs.getOrDefault(token.key, "")
            } else {
                inputs[token.namespace + "." + token.key]
            }
        }
    }
}
