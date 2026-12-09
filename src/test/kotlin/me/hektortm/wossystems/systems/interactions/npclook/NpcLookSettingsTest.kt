package me.hektortm.wossystems.systems.interactions.npclook

import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test

/** Reading an NPC look's settings JSON: every field, and junk that must not break it. */
class NpcLookSettingsTest {

    @Test
    fun fullJsonParses() {
        val s = NpcLookSettings.parse(
            """{"type":"zombie","skin":{"library":12},"name":"&aGuard","name_visible":true,"glow":true,
               "glow_color":"gold","equipment":{"head":"citem:crown","mainhand":"minecraft:iron_sword"},
               "scale":1.5,"pose":"crouching","on_fire":false,"invisible":false,"baby":true,
               "variant":{"profession":"farmer","villager_type":"desert"}}""",
        )
        assertThat(s.type).isEqualTo("zombie")
        assertThat(s.skin).isEqualTo(SkinRef.Library(12))
        assertThat(s.name).isEqualTo("&aGuard")
        assertThat(s.nameVisible).isTrue()
        assertThat(s.glow).isTrue()
        assertThat(s.glowColor).isEqualTo("gold")
        assertThat(s.equipment).containsExactlyInAnyOrderEntriesOf(mapOf("head" to "citem:crown", "mainhand" to "minecraft:iron_sword"))
        assertThat(s.scale).isEqualTo(1.5)
        assertThat(s.pose).isEqualTo("crouching")
        assertThat(s.onFire).isFalse()
        assertThat(s.invisible).isFalse()
        assertThat(s.baby).isTrue()
        assertThat(s.variant).containsEntry("profession", "farmer").containsEntry("villager_type", "desert")
    }

    @Test
    fun junkIsUnset() {
        val s = NpcLookSettings.parse(
            """{"type":5,"scale":"big","equipment":[1],"pose":"flying","glow_color":"pink","glow":"yes",
               "skin":{"library":"x"},"variant":3,"x":1}""",
        )
        assertThat(s).isEqualTo(NpcLookSettings())
    }

    @Test
    fun unknownSlotsAreDropped() {
        val s = NpcLookSettings.parse("""{"equipment":{"hat":"minecraft:stone","feet":"minecraft:iron_boots","legs":""}}""")
        assertThat(s.equipment).containsExactly(java.util.Map.entry("feet", "minecraft:iron_boots"))
    }

    @Test
    fun nullAndBlankAreEmpty() {
        assertThat(NpcLookSettings.parse(null)).isEqualTo(NpcLookSettings())
        assertThat(NpcLookSettings.parse("")).isEqualTo(NpcLookSettings())
        assertThat(NpcLookSettings.parse("not json")).isEqualTo(NpcLookSettings())
        assertThat(NpcLookSettings.parse("[1,2]")).isEqualTo(NpcLookSettings())
    }

    @Test
    fun skinLibraryAndPlayer() {
        assertThat(NpcLookSettings.parse("""{"skin":{"library":7}}""").skin).isEqualTo(SkinRef.Library(7))
        assertThat(NpcLookSettings.parse("""{"skin":{"player":" Notch "}}""").skin).isEqualTo(SkinRef.PlayerName("Notch"))
        assertThat(NpcLookSettings.parse("""{"skin":{"player":""}}""").skin).isNull()
    }

    @Test
    fun scaleIsClamped() {
        assertThat(NpcLookSettings.parse("""{"scale":100}""").scale).isEqualTo(16.0)
        assertThat(NpcLookSettings.parse("""{"scale":0.001}""").scale).isEqualTo(0.0625)
    }

    @Test
    fun textFieldsAreTrimmedAndBlankIsUnset() {
        val s = NpcLookSettings.parse("""{"type":"  ","name":"","pose":" Sleeping "}""")
        assertThat(s.type).isNull()
        assertThat(s.name).isNull()
        assertThat(s.pose).isEqualTo("sleeping")
    }
}
