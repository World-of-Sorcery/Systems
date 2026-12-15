package me.hektortm.wossystems.systems.dialogs

import com.google.gson.JsonParser
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test

/** Unit tests for [DialogModels.parse]: the dialog tree from wos-api, its defaults and old shapes. */
class DialogModelTest {

    private fun parse(json: String) = DialogModels.parse(JsonParser.parseString(json).asJsonObject)

    @Test
    fun emptySettingsGetTodaysDefaults() {
        val s = parse("""{"id":"d","settings":{},"pages":[]}""").settings
        assertThat(s.speed).isEqualTo(1)
        assertThat(s.range).isEqualTo(10.0)
        assertThat(s.typingSound).isEqualTo(Sound("luxdialogues:luxdialogues.sounds.typing", 1.0, 1.0))
        assertThat(s.selectionSound).isEqualTo(Sound("luxdialogues:luxdialogues.sounds.selection", 1.0, 1.0))
        assertThat(s.background).isEqualTo(Image("dialogue-background", "#f8ffe0", 0))
        assertThat(s.answerBackground).isEqualTo(Image("answer-background", "#f8ffe0", 140))
        assertThat(s.arrow).isEqualTo(Image("hand", "#cdff29", -7))
        assertThat(s.characterImage).isNull()
        assertThat(listOf(s.nameImageStart, s.nameImageMid, s.nameImageEnd)).containsExactly("name-start", "name-mid", "name-end")
        assertThat(s.nameImageColor).isEqualTo("#ffffff")
        assertThat(s.nameImageOffset).isEqualTo(0)
        assertThat(s.fogImage).isEqualTo("fog")
        assertThat(s.fogColor).isEqualTo("#000000")
        assertThat(s.textColor).isEqualTo("#4f4a3e")
        assertThat(s.textOffset).isEqualTo(10)
        assertThat(s.answerTextColor).isEqualTo("#4f4a3e")
        assertThat(s.answerTextOffset).isEqualTo(13)
        assertThat(s.answerSelectedColor).isEqualTo("#4f4a3e")
        assertThat(s.characterNameColor).isEqualTo("#4f4a3e")
        assertThat(s.characterNameOffset).isEqualTo(0)
        assertThat(s.informationTextColor).isNull()
        assertThat(s.effect).isNull()
        assertThat(s.focus).isEqualTo("none")
        assertThat(s.customImages).isEmpty()
        assertThat(listOf(s.answerNumbers, s.preventExit, s.preventSkip, s.typingPreventExit, s.steadyPreventExit)).containsOnly(false)
    }

    @Test
    fun badSettingsFallBackToDefaults() {
        val s = parse(
            """{"id":"d","settings":{"dialog_speed":"3","range":"far","effect":"explode","custom_images":"x",""" +
                """"text_offset":12.0,"focus":"sideways","typing_sound_volume":"loud","prevent_exit":"yes"},"pages":[]}""",
        ).settings
        assertThat(s.speed).isEqualTo(3) // a number saved as text
        assertThat(s.range).isEqualTo(10.0)
        assertThat(s.effect).isNull()
        assertThat(s.customImages).isEmpty()
        assertThat(s.textOffset).isEqualTo(12)
        assertThat(s.focus).isEqualTo("none")
        assertThat(s.typingSound.volume).isEqualTo(1.0)
        assertThat(s.preventExit).isFalse()
    }

    @Test
    fun aZeroRangeOrSpeedGetsTheDefault() {
        // The portal's create form used to save range 0 when it was left out.
        val s = parse("""{"id":"d","settings":{"range":0,"dialog_speed":0}}""").settings
        assertThat(s.range).isEqualTo(10.0)
        assertThat(s.speed).isEqualTo(1)
    }

    @Test
    fun noneMeansSilentOrNoFog() {
        val s = parse("""{"id":"d","settings":{"typing_sound":"none","selection_sound":"None","fog_image":"none"}}""").settings
        // Silent = the default sound at volume 0 (an unset sound is LuxDialogues' own, not silence).
        assertThat(s.typingSound.volume).isEqualTo(0.0)
        assertThat(s.selectionSound.volume).isEqualTo(0.0)
        assertThat(s.typingSound.id).isNotBlank()
        assertThat(s.fogImage).isNull()
    }

    @Test
    fun readsEverySetting() {
        val s = parse(
            """{"id":"d","settings":{"effect":"freeze","focus":"point","focus_x":1.5,"focus_y":64,"focus_z":-3,""" +
                """"typing_sound":"","selection_sound":"minecraft:ui.button.click","selection_sound_volume":0.5,""" +
                """"character_image":"character-background","character_image_color":"#123456","character_image_offset":4,""" +
                """"fog_image":"","answer_text_color":"#111111","answer_selected_color":"#222222",""" +
                """"information_text_color":"#333333","information_text_offset":7,"name_background_image_offset":3,""" +
                """"custom_images":[{"image":"star","offset":2,"color":"#ff0000"},{"image":""}],"typing_prevent_exit":true},"pages":[]}""",
        ).settings
        assertThat(s.effect).isEqualTo("Freeze")
        assertThat(s.focus).isEqualTo("point")
        assertThat(listOf(s.focusX, s.focusY, s.focusZ)).containsExactly(1.5, 64.0, -3.0)
        assertThat(s.typingSound.id).isEmpty()
        assertThat(s.selectionSound).isEqualTo(Sound("minecraft:ui.button.click", 0.5, 1.0))
        assertThat(s.characterImage).isEqualTo(Image("character-background", "#123456", 4))
        assertThat(s.fogImage).isNull()
        assertThat(s.answerTextColor).isEqualTo("#111111")
        assertThat(s.answerSelectedColor).isEqualTo("#222222")
        assertThat(s.informationTextColor).isEqualTo("#333333")
        assertThat(s.informationTextOffset).isEqualTo(7)
        assertThat(s.nameImageOffset).isEqualTo(3)
        assertThat(s.customImages).containsExactly(Image("star", "#ff0000", 2))
        assertThat(s.typingPreventExit).isTrue()
        assertThat(parse("""{"id":"d","settings":{"effect":"slowness"}}""").settings.effect).isEqualTo("Slowness")
        // The selected colour falls back to the answer text colour.
        assertThat(parse("""{"id":"d","settings":{"answer_text_color":"#abcdef"}}""").settings.answerSelectedColor).isEqualTo("#abcdef")
    }

    @Test
    fun readsPagesLinesBranchesAndAnswers() {
        val m = parse(
            """{"id":"d","settings":{},
               "start_branches":[{"id":"1","target":"p2","conditions":[{"condition_key":"has_unlockable","value":"vip"}]}],
               "pages":[{"id":"p1","go_to":"p2","timer":40,"timer_action":"t1","typing_info_line":"…","prevent_skip":true,
                 "pre_action":"pre","post_action":"","exit_action":"bye",
                 "line_items":[{"id":"1","text":"Hello","conditions":[]},{"id":"2","text":"Secret","conditions":[{"condition_key":"has_title","value":"x"}]}],
                 "lines":["ignored"],
                 "branches":[{"id":"2","target":"p3","conditions":[]}],
                 "answers":[{"id":"1","answer_text":"Yes","actions":["say hi"," ","give @p 1"],"action":"say hi","go_to":"p2","sound":"pop","sound_volume":0.5,
                   "reply_messages":["Thanks","@delay.20 Bye"],"reply_message":"Thanks",
                   "branches":[{"id":"3","target":"p3","conditions":[]}],
                   "conditions":[{"condition_key":"has_citem","value":"key"}]}]},
                 {"id":"p2"}]}""",
        )
        assertThat(m.id).isEqualTo("d")
        assertThat(m.startBranches).hasSize(1)
        assertThat(m.startBranches[0].target).isEqualTo("p2")
        assertThat(m.startBranches[0].conditions.map { it.value }).containsExactly("vip")
        val p = m.pages[0]
        assertThat(p.id).isEqualTo("p1")
        assertThat(p.lines.map { it.text }).containsExactly("Hello", "Secret")
        assertThat(p.lines[1].conditions.map { it.name }).containsExactly("has_title")
        assertThat(p.goTo).isEqualTo("p2")
        assertThat(p.branches.map { it.target }).containsExactly("p3")
        assertThat(p.timer).isEqualTo(40)
        assertThat(p.timerEnd).isEqualTo("close")
        assertThat(p.timerAction).isEqualTo("t1")
        assertThat(p.typingInfoLine).isEqualTo("…")
        assertThat(p.steadyInfoLine).isNull()
        assertThat(p.preventSkip).isTrue()
        assertThat(p.preventExit).isNull()
        assertThat(p.preAction).isEqualTo("pre")
        assertThat(p.postAction).isNull()
        assertThat(p.exitAction).isEqualTo("bye")
        val a = p.answers[0]
        assertThat(a.id).isEqualTo("1")
        assertThat(a.text).isEqualTo("Yes")
        assertThat(a.actions).containsExactly("say hi", "give @p 1")
        assertThat(a.goTo).isEqualTo("p2")
        assertThat(a.branches.map { it.target }).containsExactly("p3")
        assertThat(a.conditions.map { it.value }).containsExactly("key")
        assertThat(a.sound).isEqualTo(Sound("pop", 0.5, 1.0))
        assertThat(a.replies).containsExactly("Thanks", "@delay.20 Bye")
        val p2 = m.pages[1]
        assertThat(p2.lines).isEmpty()
        assertThat(p2.answers).isEmpty()
        assertThat(p2.timer).isNull()
        assertThat(m.pages[1].timerEnd).isEqualTo("close")
    }

    @Test
    fun oldTreeShapesStillParse() {
        val m = parse(
            """{"id":"d","settings":{},"pages":[{"lines":["a"],"timer_end":"next",
               "answers":[{"id":"1","answer_text":"x","reply_message":"hi","action":"say old","sound":""}]}]}""",
        )
        val p = m.pages[0]
        assertThat(p.id).isEqualTo("0") // a page without an id gets its index
        assertThat(p.lines.map { it.text }).containsExactly("a")
        assertThat(p.lines[0].conditions).isEmpty()
        assertThat(p.timerEnd).isEqualTo("next")
        assertThat(p.answers[0].replies).containsExactly("hi")
        assertThat(p.answers[0].actions).containsExactly("say old")
        assertThat(p.answers[0].sound).isNull()
        assertThat(m.startBranches).isEmpty()
    }
}
