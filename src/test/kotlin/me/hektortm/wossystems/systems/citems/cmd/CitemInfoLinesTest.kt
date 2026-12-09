package me.hektortm.wossystems.systems.citems.cmd

import me.hektortm.wossystems.systems.citems.CitemRules
import me.hektortm.wossystems.systems.citems.cmd.sub.CitemInfoFacts
import me.hektortm.wossystems.systems.citems.cmd.sub.CitemInfoLines
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test

/** `/citem info` shows every tag the portal puts on an item (feature request #15). */
class CitemInfoLinesTest {
    private val plain = CitemInfoFacts()

    @Test
    fun listsEveryFlag() {
        val lines = CitemInfoLines.lines(plain.copy(unwearable = true, unstashable = true))
        assertThat(lines).contains(
            " <gray>- <yellow>Undroppable: <white>No",
            " <gray>- <yellow>Unusable: <white>No",
            " <gray>- <yellow>Unplaceable: <white>No",
            " <gray>- <yellow>Unwearable: <white>Yes",
            " <gray>- <yellow>Unstashable: <white>Yes",
            " <gray>- <yellow>Hide Flags: <white>No",
            " <gray>- <yellow>Placeable: <white>No",
            " <gray>- <yellow>Frozen: <white>No",
        )
    }

    @Test
    fun namesThePlaceableHitbox() {
        assertThat(CitemInfoLines.lines(plain.copy(placeable = CitemRules.PLACE_SMALL)))
            .contains(" <gray>- <yellow>Placeable: <white>Yes (small hitbox)")
        assertThat(CitemInfoLines.lines(plain.copy(placeable = CitemRules.PLACE_NORMAL)))
            .contains(" <gray>- <yellow>Placeable: <white>Yes (full-block hitbox)")
    }

    @Test
    fun showsAFrozenItemsSavedValuesEscaped() {
        val lines = CitemInfoLines.lines(plain.copy(frozen = true, frozenValues = linkedMapOf("player.name" to "<red>Alex")))
        assertThat(lines).contains(
            " <gray>- <yellow>Frozen: <white>Yes",
            "   <gray>player.name: <white>\\<red>Alex",
        )
    }

    @Test
    fun aFrozenItemWithoutValuesSaysSo() {
        assertThat(CitemInfoLines.lines(plain.copy(frozen = true)))
            .contains("   <gray>No values saved yet (saved when a player gets the item)")
    }

    @Test
    fun valuesAreListed() {
        assertThat(CitemInfoLines.lines(plain.copy(values = listOf("classes" to "3 / 5"))))
            .contains("<gray>Values:", " <gray>- <yellow>classes: <white>3 / 5")
        assertThat(CitemInfoLines.lines(plain)).doesNotContain("<gray>Values:")
    }

    @Test
    fun showsTheWandAndItsOwner() {
        assertThat(CitemInfoLines.lines(plain.copy(wand = true, wandOwner = "Alex")))
            .contains("<gray>Magic:", " <gray>- <yellow>Wand: <white>Yes, bound to Alex")
        assertThat(CitemInfoLines.lines(plain.copy(wand = true)))
            .contains(" <gray>- <yellow>Wand: <white>Yes, not bound to a player yet")
    }

    @Test
    fun showsTheMagicComponentsSlotAndAttributes() {
        val magic = """{"slot":"main_hand","max_mana":20,"mana_regen":1.5,"cooldown_reduction":10,"spell_damage":0}"""
        val lines = CitemInfoLines.lines(plain.copy(magic = magic))
        assertThat(lines).contains(
            "<gray>Magic:",
            " <gray>- <yellow>Wand: <white>No",
            " <gray>- <yellow>Slot: <white>main_hand",
            " <gray>- <yellow>Attributes: <white>max mana +20, mana regen +1.5/s, cooldowns -10 %",
        )
    }

    @Test
    fun aMagicComponentWithoutAttributesOrSlot() {
        assertThat(CitemInfoLines.lines(plain.copy(magic = "{}")))
            .contains(" <gray>- <yellow>Slot: <white>any", " <gray>- <yellow>Attributes: <white>none")
        assertThat(CitemInfoLines.lines(plain.copy(magic = "not json")))
            .contains(" <gray>- <yellow>Attributes: <white>unreadable")
    }

    @Test
    fun noMagicSectionForANormalItem() {
        assertThat(CitemInfoLines.lines(plain)).doesNotContain("<gray>Magic:")
    }

    @Test
    fun listsTheComponents() {
        assertThat(CitemInfoLines.lines(plain.copy(components = listOf("minecraft:equippable", "minecraft:consumable"))))
            .contains("<gray>Components: <white>minecraft:equippable, minecraft:consumable")
        assertThat(CitemInfoLines.lines(plain)).contains("<gray>Components: <white>None")
    }

    @Test
    fun actionsAreEscaped() {
        assertThat(CitemInfoLines.lines(plain.copy(rightAction = "say <red>hi")))
            .contains(" <gray>- <yellow>Right-Click Action: <white>say \\<red>hi")
    }

    @Test
    fun actionsLinkToThePortalWhenItsAddressIsSet() {
        val lines = CitemInfoLines.lines(plain.copy(leftAction = "open_shop", portalUrl = "https://portal.example/"))
        assertThat(lines).contains(
            " <gray>- <yellow>Left-Click Action: <white><click:open_url:'https://portal.example/dashboard/gamedesign/interactions/open_shop'>" +
                "<hover:show_text:'<green>Click to open Interaction'><yellow><underlined>open_shop</underlined></yellow></hover></click>",
            " <gray>- <yellow>Right-Click Action: <white>None",
        )
        // A strange id stays text, and can't break out of the link.
        assertThat(CitemInfoLines.lines(plain.copy(leftAction = "a'b <red>", portalUrl = "https://portal.example")))
            .anyMatch { it.contains("interactions/a%27b%20%3Cred%3E'") && it.contains("<underlined>a'b \\<red></underlined>") }
    }

    @Test
    fun showsTheBrightFlag() {
        assertThat(CitemInfoLines.lines(plain)).contains(" <gray>- <yellow>Full Bright: <white>No")
        assertThat(CitemInfoLines.lines(plain.copy(bright = true))).contains(" <gray>- <yellow>Full Bright: <white>Yes")
    }
}
