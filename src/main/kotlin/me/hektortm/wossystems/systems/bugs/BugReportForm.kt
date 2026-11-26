package me.hektortm.wossystems.systems.bugs

/**
 * What a player filled in on the /bug dialog: the answers, what's still
 * wrong with them, and the report as wos-api's body. Players describe the bug
 * in their own words; they aren't asked which system it's in (staff sort
 * that in the portal). No Bukkit here: [BugCommand] builds the dialog.
 */
class BugReportForm {

    // The answers ("" = not given).
    @JvmField var title: String = ""
    @JvmField var what: String = ""
    @JvmField var steps: String = ""
    @JvmField var severity: String = ""
    @JvmField var frequency: String = ""

    /** What's still missing or wrong, as short phrases (empty: ready to send). */
    fun problems(): List<String> {
        val out = ArrayList<String>()
        if (title.isBlank()) out.add("give it a short title") else if (title.trim().length > MAX_TITLE) out.add("the title is too long")
        if (what.isBlank()) out.add("say what happened")
        if (!SEVERITIES.containsKey(severity)) out.add("pick how bad it is")
        if (!FREQUENCIES.containsKey(frequency)) out.add("pick how often it happens")
        return out
    }

    /** The report as the API's /v1/server/bugs body (without the player). No feature: staff set it. */
    fun body(location: String): MutableMap<String, Any> {
        val b = LinkedHashMap<String, Any>()
        b["area"] = "minecraft"
        b["title"] = title.trim()
        b["what_happened"] = what.trim()
        b["steps"] = steps.trim()
        b["severity"] = severity
        b["frequency"] = frequency
        b["location"] = location
        return b
    }

    companion object {
        /** value → label (the API stores the value, the dialog shows the label). */
        @JvmField
        val SEVERITIES: Map<String, String> = ordered(
            "blocker", "I can't play", "major", "Something doesn't work",
            "minor", "It works, but not right", "cosmetic", "It only looks wrong",
        )

        @JvmField
        val FREQUENCIES: Map<String, String> = ordered(
            "always", "Every time", "sometimes", "Sometimes", "once", "It happened once",
        )

        const val MAX_TITLE = 120
        const val MAX_TEXT = 1000

        private fun ordered(vararg kv: String): Map<String, String> {
            val m = LinkedHashMap<String, String>()
            var i = 0
            while (i < kv.size) {
                m[kv[i]] = kv[i + 1]
                i += 2
            }
            return java.util.Collections.unmodifiableMap(m)
        }
    }
}
