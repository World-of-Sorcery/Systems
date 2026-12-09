package me.hektortm.wossystems.systems.interactions.npclook

import me.hektortm.wossystems.systems.interactions.model.InteractionNpcLook
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test

/** Which NPC look rows apply to a player and how they stack. */
class NpcLookRulesTest {

    private fun row(id: Int, settings: String, behaviour: String? = "continue") =
        InteractionNpcLook("gate", id, behaviour, "all", settings)

    @Test
    fun laterRowOverrides() {
        val rows = listOf(row(1, """{"type":"zombie","glow":false}"""), row(2, """{"glow":true}"""))
        val look = NpcLookRules.select(rows) { true }!!
        assertThat(look.type).isEqualTo("zombie")
        assertThat(look.glow).isTrue()
    }

    @Test
    fun breakStops() {
        val rows = listOf(row(1, """{"type":"zombie"}""", "break"), row(2, """{"type":"skeleton","glow":true}"""))
        val look = NpcLookRules.select(rows) { true }!!
        assertThat(look.type).isEqualTo("zombie")
        assertThat(look.glow).isNull()
    }

    @Test
    fun failingRowsSkipped() {
        val rows = listOf(row(1, """{"type":"zombie"}""", "break"), row(2, """{"glow":true}"""))
        val look = NpcLookRules.select(rows) { it.npcLookId == 2 }!!
        assertThat(look.type).isNull()
        assertThat(look.glow).isTrue()
    }

    @Test
    fun nullBehaviourContinues() {
        val rows = listOf(row(1, """{"type":"zombie"}""", null), row(2, """{"glow":true}"""))
        val look = NpcLookRules.select(rows) { true }!!
        assertThat(look.type).isEqualTo("zombie")
        assertThat(look.glow).isTrue()
    }

    @Test
    fun noneReturnsNull() {
        val none = NpcLookRules.select(listOf(row(1, """{"type":"zombie"}"""))) { false }
        val empty = NpcLookRules.select(emptyList()) { true }
        assertThat(none).isNull()
        assertThat(empty).isNull()
    }

    @Test
    fun equipmentMergesBySlot() {
        val a = NpcLookSettings(equipment = mapOf("head" to "minecraft:stone", "feet" to "minecraft:iron_boots"))
        val b = NpcLookSettings(equipment = mapOf("head" to "citem:crown"))
        assertThat(NpcLookRules.merge(a, b).equipment)
            .containsEntry("head", "citem:crown").containsEntry("feet", "minecraft:iron_boots")
    }

    @Test
    fun fingerprintChangesWithNameTypeAndSkin() {
        val look = NpcLookSettings(glow = true)
        val base = NpcLookRules.fingerprint(look, "zombie", "Bob", null)
        assertThat(NpcLookRules.fingerprint(look, "zombie", "Bob", null)).isEqualTo(base)
        assertThat(NpcLookRules.fingerprint(look, "zombie", "Ann", null)).isNotEqualTo(base)
        assertThat(NpcLookRules.fingerprint(look, "husk", "Bob", null)).isNotEqualTo(base)
        assertThat(NpcLookRules.fingerprint(look, "zombie", "Bob", "abc")).isNotEqualTo(base)
        assertThat(NpcLookRules.fingerprint(look.copy(glow = false), "zombie", "Bob", null)).isNotEqualTo(base)
    }

    @Test
    fun sameTypeNeedsNoRespawn() {
        assertThat(NpcLookRules.sameTypeNeedsNoRespawn("zombie", "zombie")).isTrue()
        assertThat(NpcLookRules.sameTypeNeedsNoRespawn("zombie", "villager")).isFalse()
    }

    /** I3: a player shape without a look name shows the NPC's own name, never "npc<id>" unless it has none. */
    @Test
    fun profileNamePrefersLookThenOwnName() {
        assertThat(NpcLookRules.profileName("§6Guard Captain of the Gate", "Bob", 4)).isEqualTo("Guard Captain of")
        assertThat(NpcLookRules.profileName(null, "Bob", 4)).isEqualTo("Bob")
        assertThat(NpcLookRules.profileName("  ", "§aBob", 4)).isEqualTo("Bob")
        assertThat(NpcLookRules.profileName(null, null, 4)).isEqualTo("npc4")
        assertThat(NpcLookRules.profileName(null, "", 4)).isEqualTo("npc4")
    }

    /** I3: name_visible wins; a look name shows; otherwise the real NPC's own rule. */
    @Test
    fun nameTagShownRule() {
        assertThat(NpcLookRules.nameTagShown(nameVisible = false, hasLookName = true, realShown = true)).isFalse()
        assertThat(NpcLookRules.nameTagShown(nameVisible = true, hasLookName = false, realShown = false)).isTrue()
        assertThat(NpcLookRules.nameTagShown(nameVisible = null, hasLookName = true, realShown = false)).isTrue()
        assertThat(NpcLookRules.nameTagShown(nameVisible = null, hasLookName = false, realShown = false)).isFalse()
        assertThat(NpcLookRules.nameTagShown(nameVisible = null, hasLookName = false, realShown = true)).isTrue()
    }
}
