package me.hektortm.wossystems.systems.dialogs

import com.google.gson.JsonParser
import org.assertj.core.api.Assertions.assertThat
import org.bukkit.entity.Player
import org.junit.jupiter.api.Test
import org.mockito.Mockito.mock

/** Unit tests for [buildDialogue]: a resolved dialog becomes LuxDialogues builders with every 4.x option. */
class DialogBuildTest {

    /** A getter LuxDialogues marks as not null but that returns null for an unset option. */
    private fun raw(o: Any, getter: String): Any? = o.javaClass.getMethod(getter).invoke(o)

    private val everyOption = """{"id":"d","settings":{
        "character_name":"Bob {x}","character_name_color":"#010101","character_name_offset":21,
        "range":12.5,"dialog_speed":2,"effect":"freeze","answer_numbers":true,"prevent_exit":true,"prevent_skip":true,
        "typing_prevent_exit":true,"steady_prevent_exit":true,
        "typing_sound":"tick","typing_sound_volume":0.5,"typing_sound_pitch":1.5,"selection_sound":"",
        "background_image":"bg","background_image_color":"#020202","background_image_offset":1,
        "answer_background_image_offset":150,"arrow_image":"arrow","character_image":"face","character_image_color":"#030303",
        "character_image_offset":5,"name_image_start":"ns","name_image_color":"#040404","name_background_image_offset":2,
        "fog_image":"","text_color":"#050505","text_offset":11,"answer_text_color":"#060606","answer_text_offset":14,
        "answer_selected_color":"#070707","information_text_color":"#080808","information_text_offset":3,
        "custom_images":[{"image":"star","offset":9,"color":"#090909"}]},
      "start_branches":[{"id":"1","target":"p2","conditions":[]}],
      "pages":[
        {"id":"p1","go_to":"p2","timer":40,"timer_end":"next","timer_action":"t1","prevent_exit":true,
         "typing_info_line":"typing…","steady_info_line":"waiting…","pre_action":"pre","post_action":"post","exit_action":"bye",
         "line_items":[{"id":"1","text":"Hi {x}","conditions":[]}]},
        {"id":"p2","timer":20,
         "line_items":[{"id":"1","text":"Pick","conditions":[]}],
         "answers":[{"id":"1","answer_text":"Yes {x}","action":"say yes","go_to":"p1","sound":"pop","sound_volume":0.5,
           "sound_pitch":2,"reply_messages":["Thanks {x}","@delay.20 Bye"]}]}]}"""

    private fun build(
        json: String,
        pre: MutableList<String> = ArrayList(),
        answered: MutableList<String> = ArrayList(),
    ) = run {
        val model = DialogModels.parse(JsonParser.parseString(json).asJsonObject)
        buildDialogue(
            model,
            DialogResolver.resolve(model) { true },
            resolveText = { it.replace("{x}", "X") },
            onPre = { id, _ -> pre.add("pre:$id") },
            onPost = { id, _ -> pre.add("post:$id") },
            onExit = { id, _ -> pre.add("exit:$id") },
            onAnswer = { a, _ -> answered.add(a.id) },
        )
    }

    @Test
    fun buildsEveryOption() {
        val d = build(everyOption)
        assertThat(d.dialogueID).isEqualTo("d")
        assertThat(d.startPage).containsExactly("p2")
        assertThat(d.range).isEqualTo(12.5)
        assertThat(d.dialogueSpeed).isEqualTo(2)
        assertThat(d.effect).isEqualTo("Freeze")
        assertThat(d.answerNumbers).isTrue()
        assertThat(d.preventExit).isTrue()
        assertThat(d.preventSkip).isTrue()
        assertThat(d.typingPreventExit).isTrue()
        assertThat(d.steadyPreventExit).isTrue()
        assertThat(raw(d, "getExternallyDriven")).isNotEqualTo(true)
        assertThat(raw(d, "getNpcFocus")).isNotEqualTo(true)
        assertThat(d.characterNameText).isEqualTo("Bob X")
        assertThat(d.characterNameTextColor).isEqualTo("#010101")
        assertThat(d.characterNameTextOffset).isEqualTo(21)
        assertThat(d.characterImage).isEqualTo("face")
        assertThat(d.characterImageColor).isEqualTo("#030303")
        assertThat(d.characterImageOffset).isEqualTo(5)
        assertThat(d.dialogueBackgroundImage).isEqualTo("bg")
        assertThat(d.dialogueBackgroundImageColor).isEqualTo("#020202")
        assertThat(d.answerBackgroundImageOffset).isEqualTo(150)
        assertThat(d.arrowImage).isEqualTo("arrow")
        assertThat(d.nameStartImage).isEqualTo("ns")
        assertThat(d.nameMidImage).isEqualTo("name-mid")
        assertThat(d.nameImageColor).isEqualTo("#040404")
        assertThat(d.nameBackgroundImageOffset).isEqualTo(2)
        assertThat(raw(d, "getFogImage")).isNull()
        assertThat(d.dialogueTextColor).isEqualTo("#050505")
        assertThat(d.dialogueTextOffset).isEqualTo(11)
        assertThat(d.answerTextColor).isEqualTo("#060606")
        assertThat(d.answerTextOffset).isEqualTo(14)
        assertThat(d.answerSelectedTextColor).isEqualTo("#070707")
        assertThat(d.informationTextColor).isEqualTo("#080808")
        assertThat(d.informationTextOffset).isEqualTo(3)
        assertThat(d.customImages.map { listOf(it.imageId, it.offset, it.color) }).containsExactly(listOf("star", 9, "#090909"))
        assertThat(d.typingSound).isEqualTo("tick")
        assertThat(d.typingSoundSource).isEqualTo("master")
        assertThat(d.typingSoundVolume).isEqualTo(0.5)
        assertThat(d.typingSoundPitch).isEqualTo(1.5)

        val p1 = d.pages["p1"]!!
        assertThat(p1.lines).containsExactly("Hi X")
        assertThat(p1.goTo).containsExactly("p2")
        assertThat(p1.timer).isEqualTo(40)
        assertThat(p1.timerActions).containsExactly("interaction trigger %player_name% t1 @console", "@triggerGoto")
        assertThat(p1.preventExit).isTrue()
        assertThat(raw(p1, "getPreventSkip")).isNull()
        assertThat(p1.typingInfoLine).isEqualTo("typing…")
        assertThat(p1.steadyInfoLine).isEqualTo("waiting…")
        assertThat(p1.preCallbacks).hasSize(1)
        assertThat(p1.postCallbacks).hasSize(1)
        assertThat(p1.exitCallbacks).hasSize(1)

        val p2 = d.pages["p2"]!!
        assertThat(raw(p2, "getGoTo") as List<*>?).isNullOrEmpty()
        assertThat(raw(p2, "getTimerActions") as List<*>?).isNullOrEmpty() // timer end "close", no interaction
        val a = p2.answers.single()
        assertThat(a.answerID).isEqualTo("1")
        assertThat(a.answerText).isEqualTo("Yes X")
        assertThat(a.goTo).containsExactly("p1")
        assertThat(a.soundName).isEqualTo("pop")
        assertThat(a.soundSource).isEqualTo("master")
        assertThat(a.soundVolume).isEqualTo(0.5)
        assertThat(a.soundPitch).isEqualTo(2.0)
        assertThat(a.replyMessages).containsExactly("Thanks X", "@delay.20 Bye")
        assertThat(raw(a, "getActions") as List<*>?).isNullOrEmpty() // commands run through our ActionHandler, never LuxDialogues
        assertThat(a.callbacks).hasSize(1)
    }

    @Test
    fun callbacksRunOurInteractionsAndAnswers() {
        val pre = ArrayList<String>()
        val answered = ArrayList<String>()
        val d = build(everyOption, pre, answered)
        val player = mock(Player::class.java)
        val p1 = d.pages["p1"]!!
        p1.preCallbacks.single().execute(player)
        p1.postCallbacks.single().execute(player)
        p1.exitCallbacks.single().execute(player)
        d.pages["p2"]!!.answers.single().callbacks.single().execute(player)
        assertThat(pre).containsExactly("pre:pre", "post:post", "exit:bye")
        assertThat(answered).containsExactly("1")
    }

    @Test
    fun defaultsLeaveOptionalPartsOut() {
        val d = build("""{"id":"d","settings":{},"pages":[{"id":"p1"}]}""")
        assertThat(raw(d, "getCharacterImage")).isNull()
        assertThat(d.fogImage).isEqualTo("fog")
        assertThat(raw(d, "getInformationTextColor")).isNull()
        assertThat(raw(d, "getCustomImages") as List<*>?).isNullOrEmpty()
        assertThat(d.selectionSound).isEqualTo("luxdialogues:luxdialogues.sounds.selection")
        assertThat(raw(d, "getEffect")).isNull()
        val p1 = d.pages["p1"]!!
        assertThat(p1.lines).containsExactly("")
        assertThat(raw(p1, "getTimer")).isNull()
        assertThat(raw(p1, "getPreCallbacks") as List<*>?).isNullOrEmpty()
        assertThat(d.startPage).containsExactly("p1")
    }

    @Test
    fun timerNextWithAnswersShowingAddsNoGoto() {
        // The answers show, so the page has no go-to: @triggerGoto would have nowhere to go.
        val d = build("""{"id":"d","settings":{},"pages":[
            {"id":"p1","go_to":"p2","timer":40,"timer_end":"next","line_items":[{"id":"1","text":"Hi","conditions":[]}],
             "answers":[{"id":"1","answer_text":"Ok","go_to":"p2"}]},
            {"id":"p2","line_items":[{"id":"1","text":"Bye","conditions":[]}]}]}""")
        val p1 = d.pages["p1"]!!
        assertThat(raw(p1, "getTimerActions") as List<*>?).isNullOrEmpty()
    }

    @Test
    fun noneSoundIsSilent() {
        val d = build("""{"id":"d","settings":{"typing_sound":"none"},"pages":[{"id":"p1","line_items":[{"id":"1","text":"Hi","conditions":[]}]}]}""")
        assertThat(d.typingSoundVolume).isEqualTo(0.0)
    }
}
