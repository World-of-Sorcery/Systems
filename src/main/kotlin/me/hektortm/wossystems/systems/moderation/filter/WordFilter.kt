package me.hektortm.wossystems.systems.moderation.filter

import com.google.gson.JsonObject
import java.text.Normalizer
import java.util.Locale

/** A word of the filter: found as a [anywhere] part or a whole word; censored or only flagged; not counted inside its [phrases]. */
data class FilterWord(val word: String, val anywhere: Boolean, val censor: Boolean, val phrases: List<String>) {
    companion object {
        fun fromJson(o: JsonObject): FilterWord = FilterWord(
            o["word"].asString, o["match"].asString == "anywhere", o["action"].asString == "censor", o["phrases"].asJsonArray.map { it.asString },
        )
    }
}

/** A filtered [word] (as the list spells it) from [start] until [end] of the message. */
data class Hit(val word: String, val start: Int, val end: Int, val censor: Boolean)

/**
 * Finds filtered words, also in simple disguises (`sh1t`, `$hit`, `shiiit`, `s.h.i.t`, `s h i t`). Immutable, any thread.
 * The Pensieve's test box repeats this in `word-filter.ts`; both pass the same `chat-filter-cases.json`.
 */
class WordFilter(words: List<FilterWord>) {

    private class Rule(val word: FilterWord, val patterns: List<Regex>, val phrases: List<Regex>)

    private val rules: List<Rule> = words.mapNotNull { w ->
        val parts = parts(w.word)
        if (parts.sumOf { it.length } < MIN_LETTERS) return@mapNotNull null
        val patterns = listOfNotNull(joined(parts, w.anywhere), spaced(parts))
        Rule(w, patterns, w.phrases.map(::parts).filter { it.isNotEmpty() }.map { joined(it, anywhere = false) })
    }

    /** In order of their start. */
    fun hits(text: String): List<Hit> {
        if (rules.isEmpty() || text.isEmpty()) return listOf()
        val folded = Folded(text)
        return rules.flatMap { rule ->
            val allowed = rule.phrases.flatMap { it.findAll(folded.text) }.map { it.range }
            rule.patterns.flatMap { it.findAll(folded.text) }.map { it.range }
                .filter { r -> allowed.none { r.first >= it.first && r.last <= it.last } }
                .map { Hit(rule.word.word, folded.starts[it.first], folded.ends[it.last], rule.word.censor) }
        }.distinct().sortedWith(compareBy(Hit::start, Hit::end))
    }

    /** A text without case, accents and disguises; [starts] and [ends]: where each of its characters is in the original. */
    private class Folded(original: String) {
        val text: String
        val starts = ArrayList<Int>()
        val ends = ArrayList<Int>()

        init {
            val out = StringBuilder()
            var i = 0
            while (i < original.length) {
                val next = i + Character.charCount(original.codePointAt(i))
                for (c in plain(original.substring(i, next))) {
                    out.append(c)
                    starts.add(i)
                    ends.add(next)
                }
                i = next
            }
            text = letters(out.toString())
        }
    }

    private companion object {
        const val MIN_LETTERS = 2
        const val EDGE_BEFORE = "(?<![\\p{L}\\p{N}])"
        const val EDGE_AFTER = "(?![\\p{L}\\p{N}])"
        const val BETWEEN = "[-._*,]{0,2}"
        val GONE = Regex("[\\p{M}\\p{Cf}]")

        /** An apostrophe parts words too: "he'll" is no "hell", but a listed "can't" is found. */
        val SPACES = Regex("[\\s']+")
        val NO_SPACES = Regex("\\S+")
        val LETTER = Regex("\\p{L}")
        val NO_WORD_CHARACTER = Regex("[^\\p{L}\\p{N}]")
        val LOOKALIKES = mapOf('0' to 'o', '1' to 'i', '3' to 'e', '4' to 'a', '5' to 's', '7' to 't', '@' to 'a', '$' to 's')

        fun plain(s: String): String =
            GONE.replace(Normalizer.normalize(s, Normalizer.Form.NFKD).lowercase(Locale.ROOT), "").replace("ß", "ss").replace('’', '\'')

        /** Digits and signs that stand for letters, but only in a word that has a letter: 455 is a number. */
        fun letters(text: String): String = NO_SPACES.replace(text) { m ->
            val w = m.value
            if (!LETTER.containsMatchIn(w)) w
            else String(CharArray(w.length) { i ->
                if (w[i] == '!' && w.getOrNull(i - 1)?.isLetter() == true && w.getOrNull(i + 1)?.isLetter() == true) 'i' else LOOKALIKES[w[i]] ?: w[i]
            })
        }

        /** The letters of each of its words. */
        fun parts(word: String): List<String> =
            SPACES.split(letters(plain(word))).map { NO_WORD_CHARACTER.replace(it, "") }.filter { it.isNotEmpty() }

        /** Its letters in a row, each as often as you like, with up to two signs between; words of it apart by spaces or signs. */
        fun joined(parts: List<String>, anywhere: Boolean): Regex {
            val body = parts.joinToString("[-\\s._*',]{1,3}") { part -> runs(part).joinToString(BETWEEN) { (c, n) -> "$c(?:$BETWEEN$c){${n - 1},}" } }
            return Regex(if (anywhere) body else EDGE_BEFORE + body + EDGE_AFTER)
        }

        /** `s h i t`; not for words of two letters, or with a space of their own. */
        fun spaced(parts: List<String>): Regex? {
            val only = parts.singleOrNull()?.takeIf { it.length > MIN_LETTERS } ?: return null
            return Regex(EDGE_BEFORE + only.toList().joinToString(" ") + EDGE_AFTER)
        }

        fun runs(part: String): List<Pair<Char, Int>> = part.fold(listOf()) { runs, c ->
            val last = runs.lastOrNull()
            if (last?.first == c) runs.dropLast(1) + (c to last.second + 1) else runs + (c to 1)
        }
    }
}

/** What players see: each filtered word that is to be censored is `*****`, however long it is. */
fun censored(text: String, hits: List<Hit>): String {
    val out = StringBuilder()
    var at = 0
    for (h in hits.filter { it.censor }.sortedBy { it.start }) {
        if (h.end <= at) continue // inside the one before
        if (h.start >= at) out.append(text, at, h.start).append("*****")
        at = h.end
    }
    return out.append(text, at, text.length).toString()
}
