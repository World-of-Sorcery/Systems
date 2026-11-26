package me.hektortm.wossystems.systems.cscreens

import com.google.gson.JsonObject
import com.google.gson.JsonParser
import me.hektortm.wossystems.content.Json

/**
 * What a custom screen and its elements hold beyond their columns: the
 * settings JSON the portal saves, as typed values. Reading never fails:
 * anything missing or unreadable gets its default, and numbers are kept inside
 * what Minecraft accepts (a width outside 1–1024 would make the client refuse
 * the whole screen).
 */
object CscreenSettings {

    private const val MAX_WIDTH = 1024
    private val ACTIONS = listOf("commands", "screen", "url", "copy", "close")
    private val THENS = listOf("default", "reopen", "open")

    /** A screen's own settings. `afterAction`: close, none or wait_for_response. */
    @JvmRecord
    data class Screen(
        val externalTitle: String,
        val canCloseWithEscape: Boolean,
        val afterAction: String,
        val columns: Int,
        val buttonWidth: Int,
        val screens: List<String>,
    )

    /** A body element: a text, or an item (a material or a custom item) with a description next to it. */
    @JvmRecord
    data class Body(
        val item: Boolean,
        val text: String,
        val width: Int,
        val citem: Boolean,
        val material: String,
        val citemId: String,
        val amount: Int,
        val description: String,
        val showDecorations: Boolean,
        val showTooltip: Boolean,
        val height: Int,
    )

    @JvmRecord
    data class Option(val id: String, val label: String, val initial: Boolean)

    /** An input. `kind`: text, boolean, option or number; the fields of the other kinds hold their defaults. */
    @JvmRecord
    data class Input(
        val kind: String,
        val key: String,
        val label: String,
        val labelVisible: Boolean,
        val width: Int,
        val initial: String,
        val maxLength: Int,
        val multiline: Boolean,
        val maxLines: Int,
        val height: Int,
        val initialOn: Boolean,
        val onTrue: String,
        val onFalse: String,
        val options: List<Option>,
        val start: Float,
        val end: Float,
        val step: Float,
        val initialNumber: Float,
        val labelFormat: String,
    )

    /**
     * A button. `action`: commands, screen, url, copy or close. `then` (only for commands): what follows
     * them; default (the screen's after-action), reopen (this screen, built anew) or open (`thenScreen`).
     * `clickMatchtype` (all / one): how many of the conditions to click must pass; `refused`: the
     * message when they don't (empty: the language file's).
     */
    @JvmRecord
    data class Button(
        val exit: Boolean,
        val label: String,
        val tooltip: String,
        val width: Int,
        val action: String,
        val commands: List<String>,
        val target: String,
        val then: String,
        val thenScreen: String,
        val clickMatchtype: String,
        val refused: String,
    )

    @JvmStatic
    fun screen(json: String?): Screen {
        val o = `object`(json)
        var after = Json.str(o, "after_action", "close")
        if (after != "none" && after != "wait_for_response") after = "close"
        return Screen(
            Json.str(o, "external_title", ""), bool(o, "can_close_with_escape", true), after,
            within(integer(o, "columns", 2), 1, 10), within(integer(o, "button_width", 150), 1, MAX_WIDTH), Json.strings(o, "screens"),
        )
    }

    @JvmStatic
    fun body(json: String?): Body {
        val o = `object`(json)
        val item = "item" == Json.str(o, "kind", "text")
        return Body(
            item, Json.str(o, "text", ""), within(integer(o, "width", if (item) 16 else 200), 1, if (item) 256 else MAX_WIDTH),
            "citem" == Json.str(o, "item_kind", "item"), Json.str(o, "item", ""), Json.str(o, "citem", ""),
            within(integer(o, "amount", 1), 1, 99), Json.str(o, "description", ""),
            bool(o, "show_decorations", true), bool(o, "show_tooltip", true), within(integer(o, "height", 16), 1, 256),
        )
    }

    @JvmStatic
    fun input(json: String?): Input {
        val o = `object`(json)
        val kind = Json.str(o, "kind", "text")
        val maxLength = within(integer(o, "max_length", 32), 1, 32767)
        val initial = Json.str(o, "initial", "")
        val number = kind == "number"

        var start = number(o, "start", 0f)
        var end = number(o, "end", 10f)
        if (end < start) {
            val swap = start
            start = end
            end = swap
        }
        val step = maxOf(0f, number(o, "step", 1f))
        val initialNumber = maxOf(start, minOf(end, if (number) number(o, "initial", start) else start))

        return Input(
            kind, Json.str(o, "key", "").trim { it <= ' ' }, Json.str(o, "label", ""), bool(o, "label_visible", true),
            within(integer(o, "width", 200), 1, MAX_WIDTH),
            // The client refuses a start value longer than the field allows.
            if (number || initial.length <= maxLength) initial else initial.substring(0, maxLength), maxLength,
            bool(o, "multiline", false), within(integer(o, "max_lines", 4), 1, 100), within(integer(o, "height", 64), 1, 512),
            !number && kind != "text" && bool(o, "initial", false), Json.str(o, "on_true", "true"), Json.str(o, "on_false", "false"),
            options(o), start, end, step, initialNumber, Json.str(o, "label_format", "options.generic_value"),
        )
    }

    /** The options of a dropdown: without an id they are dropped, and exactly one is preselected (the first, if none is marked). */
    private fun options(o: JsonObject): List<Option> {
        val out = ArrayList<Option>()
        var chosen = false
        for (el in Json.array(o, "options")) {
            if (!el.isJsonObject) continue
            val option = el.asJsonObject
            val id = Json.str(option, "id", "").trim { it <= ' ' }
            if (id.isEmpty() || out.any { it.id == id }) continue
            val initial = !chosen && bool(option, "initial", false)
            chosen = chosen or initial
            out.add(Option(id, Json.str(option, "label", id), initial))
        }
        if (!chosen && out.isNotEmpty()) out[0] = Option(out[0].id, out[0].label, true)
        return out
    }

    @JvmStatic
    fun button(json: String?): Button {
        val o = `object`(json)
        var action = Json.str(o, "action", "commands")
        if (action !in ACTIONS) action = "commands"
        var then = Json.str(o, "then", "default")
        if (then !in THENS) then = "default"
        return Button(
            "exit" == Json.str(o, "role", "normal"), Json.str(o, "label", ""), Json.str(o, "tooltip", ""),
            within(integer(o, "width", 150), 1, MAX_WIDTH), action, Json.strings(o, "commands"), Json.str(o, "target", "").trim { it <= ' ' },
            then, Json.str(o, "then_screen", "").trim { it <= ' ' },
            if ("one" == Json.str(o, "click_matchtype", "all")) "one" else "all", Json.str(o, "refused", ""),
        )
    }

    // ── reading ─────────────────────────────────────────────────────────────────

    private fun `object`(json: String?): JsonObject {
        if (json.isNullOrBlank()) return JsonObject()
        return try {
            val parsed = JsonParser.parseString(json)
            if (parsed.isJsonObject) parsed.asJsonObject else JsonObject()
        } catch (e: Exception) {
            JsonObject()
        }
    }

    private fun integer(o: JsonObject, name: String, fallback: Int): Int = Math.round(number(o, name, fallback.toFloat()))

    /** A number, also when it was saved as text ("12"); the fallback for anything else. */
    private fun number(o: JsonObject, name: String, fallback: Float): Float {
        val e = Json.field(o, name)
        if (e == null || !e.isJsonPrimitive) return fallback
        return try {
            val value = e.asFloat
            if (value.isFinite()) value else fallback
        } catch (ex: NumberFormatException) {
            fallback
        }
    }

    private fun bool(o: JsonObject, name: String, fallback: Boolean): Boolean {
        val e = Json.field(o, name)
        if (e == null || !e.isJsonPrimitive) return fallback
        if (e.asJsonPrimitive.isBoolean) return e.asBoolean
        val text = e.asString
        return text == "true" || (text != "false" && fallback)
    }

    private fun within(value: Int, min: Int, max: Int): Int = maxOf(min, minOf(max, value))
}
