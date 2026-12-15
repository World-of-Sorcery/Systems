package me.hektortm.wossystems.systems.dialogs

import com.google.gson.JsonElement
import com.google.gson.JsonObject
import me.hektortm.wossystems.condition.Condition
import me.hektortm.wossystems.condition.ConditionDAO
import me.hektortm.wossystems.content.Json
import kotlin.math.roundToInt

/** "If these conditions pass, go to [target]" (one row of a go-to branch list). */
data class Branch(val target: String, val conditions: List<Condition>)

data class Line(val text: String, val conditions: List<Condition>)

/** A sound id in LuxDialogues' pack or a vanilla sound; `id == ""` is silent. */
data class Sound(val id: String, val volume: Double, val pitch: Double)

/** An image id in LuxDialogues' pack (Pack/Images/images.yml), with its colour and offset. */
data class Image(val id: String, val color: String, val offset: Int)

data class DialogAnswer(
    val id: String,
    val text: String,
    /** The commands run (through ActionHandler) when the answer is chosen, in order. */
    val actions: List<String>,
    val goTo: String?,
    val branches: List<Branch>,
    val conditions: List<Condition>,
    val sound: Sound?,
    val replies: List<String>,
)

data class DialogPage(
    val id: String,
    val lines: List<Line>,
    val answers: List<DialogAnswer>,
    val goTo: String?,
    val branches: List<Branch>,
    val preAction: String?,
    val postAction: String?,
    val exitAction: String?,
    /** Ticks (20 = 1 s); null or 0: no timer. */
    val timer: Int?,
    /** What the timer's end does: "close" or "next" (the page's go-to). */
    val timerEnd: String,
    /** An interaction run when the timer ends. */
    val timerAction: String?,
    val typingInfoLine: String?,
    val steadyInfoLine: String?,
    /** null: the dialog's setting. */
    val preventExit: Boolean?,
    val preventSkip: Boolean?,
)

data class DialogSettings(
    val characterName: String,
    val characterNameColor: String,
    val characterNameOffset: Int,
    val range: Double,
    val speed: Int,
    /** null, "Slowness" or "Freeze" (LuxDialogues' effect names). */
    val effect: String?,
    val answerNumbers: Boolean,
    val preventExit: Boolean,
    val preventSkip: Boolean,
    val typingPreventExit: Boolean,
    val steadyPreventExit: Boolean,
    /** "none", "npc" or "point". */
    val focus: String,
    val focusX: Double?,
    val focusY: Double?,
    val focusZ: Double?,
    val typingSound: Sound,
    val selectionSound: Sound,
    val background: Image,
    val answerBackground: Image,
    val arrow: Image,
    val characterImage: Image?,
    val nameImageStart: String,
    val nameImageMid: String,
    val nameImageEnd: String,
    val nameImageColor: String,
    val nameImageOffset: Int,
    /** null: no fog. */
    val fogImage: String?,
    val fogColor: String,
    val textColor: String,
    val textOffset: Int,
    val answerTextColor: String,
    val answerTextOffset: Int,
    val answerSelectedColor: String,
    /** null: LuxDialogues' default information text. */
    val informationTextColor: String?,
    val informationTextOffset: Int,
    val customImages: List<Image>,
)

data class DialogModel(val id: String, val settings: DialogSettings, val startBranches: List<Branch>, val pages: List<DialogPage>)

/**
 * Reads a dialog tree from wos-api (`GET /v1/content/dialogs/{id}`). Never throws on
 * odd values: a missing, mistyped or unknown setting gets today's default.
 */
object DialogModels {
    const val TEXT_COLOR = "#4f4a3e"
    const val BACKGROUND_COLOR = "#f8ffe0"

    /** Typed for a sound or the fog: none at all (blank would mean the default). */
    const val NONE = "none"

    fun parse(tree: JsonObject): DialogModel {
        val pages = ArrayList<DialogPage>()
        for (el in Json.array(tree, "pages")) {
            if (el.isJsonObject) pages.add(page(el.asJsonObject, pages.size))
        }
        return DialogModel(Json.str(tree, "id", ""), settings(Json.`object`(tree, "settings")), branches(tree, "start_branches"), pages)
    }

    private fun settings(s: JsonObject): DialogSettings {
        val textColor = text(s, "text_color") ?: TEXT_COLOR
        val answerTextColor = text(s, "answer_text_color") ?: textColor
        return DialogSettings(
            characterName = text(s, "character_name") ?: "",
            characterNameColor = text(s, "character_name_color") ?: TEXT_COLOR,
            characterNameOffset = int(s, "character_name_offset") ?: 0,
            range = num(s, "range")?.takeIf { it > 0 } ?: 10.0,
            speed = int(s, "dialog_speed")?.takeIf { it >= 1 } ?: 1,
            effect = when (text(s, "effect")?.lowercase()) {
                "slowness" -> "Slowness"
                "freeze" -> "Freeze"
                else -> null
            },
            answerNumbers = bool(s, "answer_numbers"),
            preventExit = bool(s, "prevent_exit"),
            preventSkip = bool(s, "prevent_skip"),
            typingPreventExit = bool(s, "typing_prevent_exit"),
            steadyPreventExit = bool(s, "steady_prevent_exit"),
            focus = text(s, "focus")?.takeIf { it == "npc" || it == "point" } ?: "none",
            focusX = num(s, "focus_x"),
            focusY = num(s, "focus_y"),
            focusZ = num(s, "focus_z"),
            typingSound = sound(s, "typing_sound", "luxdialogues:luxdialogues.sounds.typing"),
            selectionSound = sound(s, "selection_sound", "luxdialogues:luxdialogues.sounds.selection"),
            background = image(s, "background_image", "dialogue-background", BACKGROUND_COLOR, 0),
            answerBackground = image(s, "answer_background_image", "answer-background", BACKGROUND_COLOR, 140),
            arrow = image(s, "arrow_image", "hand", "#cdff29", -7),
            characterImage = text(s, "character_image")?.takeIf { it.isNotBlank() }
                ?.let { Image(it, text(s, "character_image_color") ?: "#ffffff", int(s, "character_image_offset") ?: 0) },
            nameImageStart = text(s, "name_image_start")?.takeIf { it.isNotBlank() } ?: "name-start",
            nameImageMid = text(s, "name_image_mid")?.takeIf { it.isNotBlank() } ?: "name-mid",
            nameImageEnd = text(s, "name_image_end")?.takeIf { it.isNotBlank() } ?: "name-end",
            nameImageColor = text(s, "name_image_color") ?: "#ffffff",
            // The portal has always stored the name image's offset under this key.
            nameImageOffset = int(s, "name_background_image_offset") ?: 0,
            fogImage = (text(s, "fog_image") ?: "fog").takeIf { it.isNotBlank() && !it.equals(NONE, ignoreCase = true) },
            fogColor = text(s, "fog_color") ?: "#000000",
            textColor = textColor,
            textOffset = int(s, "text_offset") ?: 10,
            answerTextColor = answerTextColor,
            answerTextOffset = int(s, "answer_text_offset") ?: 13,
            answerSelectedColor = text(s, "answer_selected_color") ?: answerTextColor,
            informationTextColor = text(s, "information_text_color")?.takeIf { it.isNotBlank() },
            informationTextOffset = int(s, "information_text_offset") ?: 0,
            customImages = customImages(s),
        )
    }

    private fun customImages(s: JsonObject): List<Image> {
        val out = ArrayList<Image>()
        for (el in Json.array(s, "custom_images")) {
            if (!el.isJsonObject) continue
            val o = el.asJsonObject
            val id = text(o, "image")?.takeIf { it.isNotBlank() } ?: continue
            out.add(Image(id, text(o, "color") ?: "#ffffff", int(o, "offset") ?: 0))
        }
        return out
    }

    private fun page(p: JsonObject, index: Int): DialogPage {
        val lines = if (Json.field(p, "line_items")?.isJsonArray == true) {
            Json.array(p, "line_items").filter { it.isJsonObject }.map {
                val o = it.asJsonObject
                Line(Json.str(o, "text", ""), conditions(o))
            }
        } else {
            Json.strings(p, "lines").map { Line(it, emptyList()) }
        }
        return DialogPage(
            id = blankToNull(Json.str(p, "id")) ?: index.toString(),
            lines = lines,
            answers = Json.array(p, "answers").filter { it.isJsonObject }.map { answer(it.asJsonObject) },
            goTo = blankToNull(Json.str(p, "go_to")),
            branches = branches(p, "branches"),
            preAction = blankToNull(Json.str(p, "pre_action")),
            postAction = blankToNull(Json.str(p, "post_action")),
            exitAction = blankToNull(Json.str(p, "exit_action")),
            timer = int(p, "timer"),
            timerEnd = if (text(p, "timer_end") == "next") "next" else "close",
            timerAction = blankToNull(Json.str(p, "timer_action")),
            typingInfoLine = blankToNull(Json.str(p, "typing_info_line")),
            steadyInfoLine = blankToNull(Json.str(p, "steady_info_line")),
            preventExit = optionalBool(p, "prevent_exit"),
            preventSkip = optionalBool(p, "prevent_skip"),
        )
    }

    private fun answer(a: JsonObject): DialogAnswer {
        val replies = if (Json.field(a, "reply_messages")?.isJsonArray == true) {
            Json.strings(a, "reply_messages")
        } else {
            listOfNotNull(blankToNull(Json.str(a, "reply_message")))
        }
        // An API that predates the list sends one "action".
        val actions = if (Json.field(a, "actions")?.isJsonArray == true) {
            Json.strings(a, "actions")
        } else {
            listOfNotNull(blankToNull(Json.str(a, "action")))
        }
        return DialogAnswer(
            id = Json.str(a, "id", ""),
            text = Json.str(a, "answer_text", ""),
            actions = actions.filter { it.isNotBlank() },
            goTo = blankToNull(Json.str(a, "go_to")),
            branches = branches(a, "branches"),
            conditions = conditions(a),
            sound = blankToNull(Json.str(a, "sound"))?.let { Sound(it, num(a, "sound_volume") ?: 1.0, num(a, "sound_pitch") ?: 1.0) },
            replies = replies.filter { it.isNotBlank() },
        )
    }

    private fun branches(o: JsonObject, key: String): List<Branch> =
        Json.array(o, key).filter { it.isJsonObject }.mapNotNull {
            val b = it.asJsonObject
            blankToNull(Json.str(b, "target"))?.let { target -> Branch(target, conditions(b)) }
        }

    private fun conditions(o: JsonObject): List<Condition> =
        Json.array(o, "conditions").filter { it.isJsonObject }.map { ConditionDAO.toCondition(it.asJsonObject) }

    /** "none" is silent: the default sound at volume 0 (an unset sound would be LuxDialogues' own). */
    private fun sound(s: JsonObject, key: String, fallback: String): Sound {
        val id = text(s, key) ?: fallback
        if (id.equals(NONE, ignoreCase = true)) return Sound(fallback, 0.0, 1.0)
        return Sound(id, num(s, key + "_volume") ?: 1.0, num(s, key + "_pitch") ?: 1.0)
    }

    private fun image(s: JsonObject, key: String, id: String, color: String, offset: Int) =
        Image(text(s, key)?.takeIf { it.isNotBlank() } ?: id, text(s, key + "_color") ?: color, int(s, key + "_offset") ?: offset)

    // ── tolerant readers ──────────────────────────────────────────────────────

    private fun primitive(o: JsonObject, key: String): JsonElement? =
        Json.field(o, key)?.takeIf { it.isJsonPrimitive }

    /** A string value; null when absent or not a string / number. */
    private fun text(o: JsonObject, key: String): String? = primitive(o, key)?.asString

    /** A number, also one saved as text; null when absent or not a number. */
    private fun num(o: JsonObject, key: String): Double? {
        val p = primitive(o, key)?.asJsonPrimitive ?: return null
        val d = if (p.isNumber) p.asDouble else p.asString.trim().toDoubleOrNull()
        return d?.takeIf { it.isFinite() }
    }

    private fun int(o: JsonObject, key: String): Int? = num(o, key)?.roundToInt()

    /** Only a real boolean counts; anything else is false. */
    private fun bool(o: JsonObject, key: String): Boolean = optionalBool(o, key) ?: false

    private fun optionalBool(o: JsonObject, key: String): Boolean? {
        val p = primitive(o, key)?.asJsonPrimitive ?: return null
        return if (p.isBoolean) p.asBoolean else null
    }

    private fun blankToNull(s: String?): String? = if (s.isNullOrBlank()) null else s
}
