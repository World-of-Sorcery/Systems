package me.hektortm.wossystems.systems.dialogs

import me.hektortm.wosCore.Utils
import me.hektortm.wosCore.api.WosApi
import me.hektortm.wossystems.WoSSystems
import me.hektortm.wossystems.action.ActionHandler
import me.hektortm.wossystems.content.ApiSource
import me.hektortm.wossystems.content.ContentRegistry
import me.hektortm.wossystems.content.ContentStore
import org.aselstudios.luxdialoguesapi.Builders.Answer
import org.aselstudios.luxdialoguesapi.Builders.Dialogue
import org.aselstudios.luxdialoguesapi.Builders.Page
import org.bukkit.Location
import org.bukkit.command.CommandSender
import org.bukkit.command.ConsoleCommandSender
import org.bukkit.entity.Player
import org.bukkit.plugin.java.JavaPlugin
import java.util.logging.Logger

/**
 * Shows the dialogs from wos-api (`/v1/content/dialogs/{id}`) through LuxDialogues.
 *
 * The dialog tree is cached per id ([DialogModel]). Each time a dialog opens it is
 * resolved for the player ([DialogResolver]: our conditions, checked once) and built
 * into a fresh LuxDialogues [Dialogue] with the player's placeholders filled in.
 */
class DialogDAO(registry: ContentRegistry, api: WosApi, log: Logger) {
    private val plugin: WoSSystems = JavaPlugin.getPlugin(WoSSystems::class.java)
    private val store: ContentStore<DialogModel> =
        registry.register(ContentStore("dialogs", "Dialog", ApiSource.tree(api, "/v1/content/dialogs", { DialogModels.parse(it) }, log)))

    /** Whether a dialog with this id is loaded. */
    fun exists(dialogId: String): Boolean = store.get(dialogId) != null

    /**
     * Shows the dialog to `target` from its start page. A player already in a dialog is
     * moved to this one. False (nothing shown) if the id is unknown or it has no pages.
     */
    fun showDialog(dialogId: String, source: CommandSender?, target: Player): Boolean {
        val model = store.get(dialogId)
        if (model == null) {
            Utils.error(source, "dialogs", "error.notfound", "%id%", dialogId)
            return false
        }
        val resolved = DialogResolver.resolve(model) { plugin.conditionHandler.checkConditions(target, it, null) }
        val start = resolved.startPage ?: return false
        val dialogue = buildDialogue(
            model, resolved,
            resolveText = { plugin.placeholderResolver.resolvePlaceholders(it, target) ?: it },
            onPre = { id, p -> plugin.interactionManager.triggerInteraction(id, p, null) },
            onPost = { id, p -> plugin.interactionManager.triggerInteraction(id, p, null) },
            onExit = { id, p -> plugin.interactionManager.triggerInteraction(id, p, null) },
            onAnswer = { a, p -> plugin.actionHandler.executeActions(p, a.actions, ActionHandler.SourceType.DIALOG, dialogId, null) },
        )

        val lux = plugin.dialogueApi
        // sendDialogue does nothing while the player is in a dialog (an answer opening another one).
        if (lux.isInDialogue(target) == true) {
            lux.redirectDialogue(target, dialogue, start)
        } else {
            lux.sendDialogue(target, dialogue, start)
        }
        focus(model.settings, target)

        if (source is Player) {
            Utils.success(source, "dialogs", "info.triggered", "%dialog%", dialogId, "%player%", target.name)
        } else if (source is ConsoleCommandSender) {
            source.sendMessage("Dialog " + dialogId + " triggered for player " + target.name)
        }
        return true
    }

    /** Turns the player's camera: to the NPC they just clicked, or to a fixed point. */
    private fun focus(s: DialogSettings, target: Player) {
        when (s.focus) {
            "npc" -> NpcFocus.recent(target)?.let { plugin.dialogueApi.focusEntity(target, it) }
            "point" -> if (s.focusX != null && s.focusY != null && s.focusZ != null) {
                plugin.dialogueApi.focusLocation(target, Location(target.world, s.focusX, s.focusY, s.focusZ))
            }
        }
    }
}

/** The interaction trigger LuxDialogues runs (as the console) when a page's timer ends. */
internal fun timerInteractionCommand(interactionId: String) = "interaction trigger %player_name% $interactionId @console"

/**
 * Builds the LuxDialogues [Dialogue] for one player's [resolved] dialog. Pure (no server
 * needed): what happens in game comes in through the callbacks. Page and answer actions
 * stay ours (interactions and [ActionHandler] with its blacklists); LuxDialogues' own
 * action strings are used only for the page timer, which takes nothing else.
 * Never sets externally driven or LuxDialogues' NPC focus.
 */
internal fun buildDialogue(
    model: DialogModel,
    resolved: ResolvedDialog,
    resolveText: (String) -> String,
    onPre: (String, Player) -> Unit,
    onPost: (String, Player) -> Unit,
    onExit: (String, Player) -> Unit,
    onAnswer: (DialogAnswer, Player) -> Unit,
): Dialogue {
    val s = model.settings
    val b = Dialogue.Builder()
        .setDialogueID(model.id)
        .setDialogueSpeed(s.speed)
        .setRange(s.range)
        .setAnswerNumbers(s.answerNumbers)
        .setPreventExit(s.preventExit)
        .setPreventSkip(s.preventSkip)
        .setTypingPreventExit(s.typingPreventExit)
        .setSteadyPreventExit(s.steadyPreventExit)
        .setCharacterNameText(resolveText(s.characterName), s.characterNameColor, s.characterNameOffset)
        .setDialogueBackgroundImage(s.background.id, s.background.color, s.background.offset)
        .setAnswerBackgroundImage(s.answerBackground.id, s.answerBackground.color, s.answerBackground.offset)
        .setArrowImage(s.arrow.id, s.arrow.color, s.arrow.offset)
        .setNameImage(s.nameImageStart, s.nameImageMid, s.nameImageEnd, s.nameImageColor, s.nameImageOffset)
        .setDialogueText(s.textColor, s.textOffset)
        .setAnswerText(s.answerTextColor, s.answerTextOffset, s.answerSelectedColor)
    s.effect?.let { b.setEffect(it) }
    s.characterImage?.let { b.setCharacterImage(it.id, it.color, it.offset) }
    s.fogImage?.let { b.setFogImage(it, s.fogColor) }
    s.informationTextColor?.let { b.setInformationText(it, s.informationTextOffset) }
    for (img in s.customImages) b.addCustomImage(img.id, img.offset, img.color)
    if (s.typingSound.id.isNotBlank()) b.setTypingSound(s.typingSound.id, "master", s.typingSound.volume, s.typingSound.pitch)
    if (s.selectionSound.id.isNotBlank()) b.setSelectionSound(s.selectionSound.id, "master", s.selectionSound.volume, s.selectionSound.pitch)
    resolved.startPage?.let { b.setStartPage(listOf(it)) }

    for (rp in resolved.pages) {
        val page = rp.source
        val pb = Page.Builder().setID(page.id)
        for (line in rp.lines) pb.addLine(resolveText(line))
        page.typingInfoLine?.let { pb.setTypingInfoLine(resolveText(it)) }
        page.steadyInfoLine?.let { pb.setSteadyInfoLine(resolveText(it)) }
        rp.goTo?.let { pb.setGoTo(listOf(it)) }
        page.preventExit?.let { pb.setPreventExit(it) }
        page.preventSkip?.let { pb.setPreventSkip(it) }
        page.preAction?.let { id -> pb.addPreCallback { p -> onPre(id, p) } }
        page.postAction?.let { id -> pb.addPostCallback { p -> onPost(id, p) } }
        page.exitAction?.let { id -> pb.addExitCallback { p -> onExit(id, p) } }
        if (page.timer != null && page.timer > 0) {
            pb.setTimer(page.timer)
            page.timerAction?.let { pb.addTimerAction(timerInteractionCommand(it)) }
            // Only with a next page: while answers show the page has none.
            if (page.timerEnd == "next" && rp.goTo != null) pb.addTimerAction("@triggerGoto")
        }
        for (ra in rp.answers) {
            val a = ra.source
            val ab = Answer.Builder()
                .setAnswerID(a.id)
                .setAnswerText(resolveText(a.text))
                .addCallback { p -> onAnswer(a, p) }
            ra.goTo?.let { ab.setGoTo(listOf(it)) }
            a.sound?.let { ab.setSound(it.id, "master", it.volume, it.pitch) }
            for (reply in a.replies) ab.addReplyMessage(resolveText(reply))
            pb.addAnswer(ab.build())
        }
        b.addPage(pb.build())
    }
    return b.build()
}
