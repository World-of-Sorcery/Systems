package me.hektortm.wossystems.systems.dialogs

import com.google.gson.JsonObject
import me.hektortm.wosCore.Utils
import me.hektortm.wosCore.api.WosApi
import me.hektortm.wossystems.WoSSystems
import me.hektortm.wossystems.action.ActionHandler
import me.hektortm.wossystems.content.ApiSource
import me.hektortm.wossystems.content.ContentRegistry
import me.hektortm.wossystems.content.ContentStore
import me.hektortm.wossystems.content.Json
import org.aselstudios.luxdialoguesapi.Builders.Answer
import org.aselstudios.luxdialoguesapi.Builders.Dialogue
import org.aselstudios.luxdialoguesapi.Builders.Page
import org.bukkit.command.CommandSender
import org.bukkit.command.ConsoleCommandSender
import org.bukkit.entity.Player
import java.util.logging.Logger
import org.bukkit.plugin.java.JavaPlugin

/**
 * Builds LuxDialogues [Dialogue]s from the dialog definitions in wos-api
 * (`/v1/content/dialogs/{id}`).
 *
 * The raw (unresolved) dialog is cached per id; player placeholders are
 * resolved at build time. Visual settings come from the dialog's `settings`
 * object as edited in the portal (character name, colors).
 */
class DialogDAO(registry: ContentRegistry, api: WosApi, log: Logger) {
    private val plugin: WoSSystems = JavaPlugin.getPlugin(WoSSystems::class.java)
    private val store: ContentStore<RawDialog> =
        registry.register(ContentStore("dialogs", "Dialog", ApiSource.tree(api, "/v1/content/dialogs", { map(it) }, log)))

    // ── cached templates ──────────────────────────────────────────────────────

    private data class RawAnswer(val id: String?, val text: String, val action: String?, val goTo: String?)

    /** `id`: the page's id (answers' and pages' go_to point at it); `goTo`: the next page. */
    private data class RawPage(
        val id: String,
        val goTo: String?,
        val preAction: String?,
        val postAction: String?,
        val lineTemplates: List<String>,
        val answers: List<RawAnswer>,
    )

    private data class RawDialog(
        val charNameTemplate: String,
        val charNameColor: String,
        val textColor: String,
        val backgroundColor: String,
        val answerBackgroundColor: String,
        val fogColor: String,
        val arrowColor: String,
        val selectedColor: String,
        val pages: List<RawPage>,
    )

    // ── build with per-player placeholder resolution ──────────────────────────

    /**
     * A fully built [Dialogue] for `target`, or `null` (with an
     * error to `source`) if the dialog id is unknown.
     */
    fun buildDialog(dialogId: String, source: CommandSender?, target: Player): Dialogue? {
        val raw = store.get(dialogId)
        if (raw == null) {
            Utils.error(source, "dialogs", "error.notfound", "%id%", dialogId)
            return null
        }

        val charName = plugin.placeholderResolver.resolvePlaceholders(raw.charNameTemplate, target)

        val dialogBuilder = Dialogue.Builder()
            .setDialogueID(dialogId)
            .setDialogueText(raw.textColor, 10)
            .setCharacterNameText(charName, raw.charNameColor, 20)
            .setDialogueBackgroundImage("dialogue-background", raw.backgroundColor, 0)
            .setDialogueSpeed(1)
            .setTypingSound("luxdialogues:luxdialogues.sounds.typing", "master", 1.0, 1.0)
            .setRange(10.0)
            .setNameImage("name-start", "name-mid", "name-end", "#ffffff", 0)
            .setFogImage("fog", raw.fogColor)
            .setArrowImage("hand", raw.arrowColor, -7)
            .setSelectionSound("luxdialogues:luxdialogues.sounds.selection", "master", 1.0, 1.0)
            .setAnswerBackgroundImage("answer-background", raw.answerBackgroundColor, 140)
            .setAnswerText(raw.textColor, 13, raw.selectedColor)

        for (rawPage in raw.pages) {
            val pageBuilder = Page.Builder().setID(rawPage.id)
            rawPage.goTo?.let { pageBuilder.setGoTo(listOf(it)) }
            rawPage.preAction?.let { pre -> pageBuilder.addPreCallback { p -> plugin.interactionManager.triggerInteraction(pre, p, null) } }
            rawPage.postAction?.let { post -> pageBuilder.addPostCallback { p -> plugin.interactionManager.triggerInteraction(post, p, null) } }

            for (lineTemplate in rawPage.lineTemplates) {
                pageBuilder.addLine(plugin.placeholderResolver.resolvePlaceholders(lineTemplate, target))
            }
            for (a in rawPage.answers) {
                val actionList: List<String> = if (a.action == null) listOf() else listOf(a.action)
                val answer = Answer.Builder()
                    .setAnswerID(a.id)
                    .setAnswerText(plugin.placeholderResolver.resolvePlaceholders(a.text, target))
                    .addCallback { p -> plugin.actionHandler.executeActions(p, actionList, ActionHandler.SourceType.DIALOG, dialogId, null) }
                a.goTo?.let { answer.setGoTo(listOf(it)) }
                pageBuilder.addAnswer(answer.build())
            }
            dialogBuilder.addPage(pageBuilder.build())
        }

        if (source is Player) {
            Utils.success(source, "dialogs", "info.triggered", "%dialog%", dialogId, "%player%", target.name)
        } else if (source is ConsoleCommandSender) {
            source.sendMessage("Dialog " + dialogId + " triggered for player " + target.name)
        }

        return dialogBuilder.build()
    }

    /** Whether a dialog with this id is loaded. */
    fun exists(dialogId: String): Boolean = store.get(dialogId) != null

    /**
     * Builds the dialog for `target` and shows it, from its first page.
     * False (nothing shown) if the id is unknown or the dialog has no pages.
     */
    fun showDialog(dialogId: String, source: CommandSender?, target: Player): Boolean {
        val raw = store.get(dialogId)
        val dialogue = buildDialog(dialogId, source, target)
        if (raw == null || dialogue == null || raw.pages.isEmpty()) return false
        plugin.dialogueApi.sendDialogue(target, dialogue, raw.pages[0].id)
        return true
    }

    private companion object {
        fun map(tree: JsonObject): RawDialog {
            val s = Json.`object`(tree, "settings")
            val pages = ArrayList<RawPage>()
            for (el in Json.array(tree, "pages")) {
                val p = el.asJsonObject
                val answers = ArrayList<RawAnswer>()
                for (a in Json.array(p, "answers")) {
                    val ans = a.asJsonObject
                    answers.add(
                        RawAnswer(
                            Json.str(ans, "id"), Json.str(ans, "answer_text", ""),
                            blankToNull(Json.str(ans, "action")), blankToNull(Json.str(ans, "go_to")),
                        ),
                    )
                }
                val pageId = blankToNull(Json.str(p, "id"))
                pages.add(
                    RawPage(
                        pageId ?: pages.size.toString(), blankToNull(Json.str(p, "go_to")),
                        blankToNull(Json.str(p, "pre_action")), blankToNull(Json.str(p, "post_action")),
                        Json.strings(p, "lines"), answers,
                    ),
                )
            }
            return RawDialog(
                Json.str(s, "character_name", ""),
                Json.str(s, "character_name_color", "#4f4a3e"),
                Json.str(s, "text_color", "#4f4a3e"),
                Json.str(s, "background_image_color", "#f8ffe0"),
                Json.str(s, "answer_background_image_color", "#f8ffe0"),
                Json.str(s, "fog_color", "#000000"),
                Json.str(s, "arrow_image_color", "#cdff29"),
                Json.str(s, "answer_text_color", "#4f4a3e"),
                pages,
            )
        }

        fun blankToNull(s: String?): String? = if (s.isNullOrBlank()) null else s
    }
}
