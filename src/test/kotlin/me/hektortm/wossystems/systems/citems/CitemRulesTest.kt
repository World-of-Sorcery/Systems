package me.hektortm.wossystems.systems.citems

import me.hektortm.wosCore.server.ServerIdentity
import me.hektortm.wossystems.systems.guis.GuiRules
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test

/** The portal's flag values and the custom font. */
class CitemRulesTest {

    @Test
    fun placeRefusedOnLive() {
        assertThat(CitemRules.placeRefused(ServerIdentity("live", "live"))).isTrue()
    }

    @Test
    fun placeAllowedOnStagingBackendAndHub() {
        assertThat(CitemRules.placeRefused(ServerIdentity("staging", "staging"))).isFalse()
        assertThat(CitemRules.placeRefused(ServerIdentity("backend", "backend"))).isFalse()
        assertThat(CitemRules.placeRefused(ServerIdentity("hub", "hub"))).isFalse()
    }

    @Test
    fun tooltipStyleKeepsItsNamespaceAndABareNameIsOurs() {
        // "wos:black" used to throw: it went into the minecraft namespace whole.
        assertThat(CitemRules.tooltipStyle(CitemMagicTest.data("{\"tooltip\":\"wos:black\"}")))
            .isEqualTo(GuiRules.Key("wos", "black"))
        assertThat(CitemRules.tooltipStyle(CitemMagicTest.data("{\"tooltip\":\"black\"}")))
            .isEqualTo(GuiRules.Key("wos", "black"))
        assertThat(CitemRules.tooltipStyle(CitemMagicTest.data("{\"tooltip\":\"minecraft:black\"}")))
            .isEqualTo(GuiRules.Key("minecraft", "black"))
    }

    @Test
    fun noTooltipStyleForNoneOrAnInvalidKey() {
        assertThat(CitemRules.tooltipStyle(CitemMagicTest.data("{}"))).isNull()
        assertThat(CitemRules.tooltipStyle(CitemMagicTest.data("{\"tooltip\":null}"))).isNull()
        assertThat(CitemRules.tooltipStyle(CitemMagicTest.data("{\"tooltip\":\"\"}"))).isNull()
        assertThat(CitemRules.tooltipStyle(CitemMagicTest.data("{\"tooltip\":\"two words\"}"))).isNull()
    }

    @Test
    fun placeAllowedOnUnconfiguredLegacyServer() {
        assertThat(CitemRules.placeRefused(ServerIdentity.defaults())).isFalse()
    }

    @Test
    fun placeableReadsWhatThePortalSaves() {
        assertThat(CitemRules.placeable("small")).isEqualTo(CitemRules.PLACE_SMALL)
        assertThat(CitemRules.placeable("normal")).isEqualTo(CitemRules.PLACE_NORMAL)
        assertThat(CitemRules.placeable(" Normal ")).isEqualTo(CitemRules.PLACE_NORMAL)
        assertThat(CitemRules.placeable("large")).isEqualTo(CitemRules.PLACE_NORMAL) // older items
        assertThat(CitemRules.placeable("none")).isEqualTo(CitemRules.PLACE_NONE)
        assertThat(CitemRules.placeable(null)).isEqualTo(CitemRules.PLACE_NONE)
    }

    @Test
    fun aPlacedItemFacesThePlayerInSteps() {
        assertThat(CitemRules.facingYaw(180f)).isEqualTo(0f)    // looking north: the item faces south
        assertThat(CitemRules.facingYaw(0f)).isEqualTo(180f)
        assertThat(CitemRules.facingYaw(-90f)).isEqualTo(90f)   // looking east: the item faces west
        assertThat(CitemRules.facingYaw(-170f)).isEqualTo(0f)   // nearest step
        assertThat(CitemRules.facingYaw(30f)).isEqualTo(225f)
        assertThat(CitemRules.facingYaw(179f)).isEqualTo(0f)    // never 360
    }

    @Test
    fun lettersAndDigitsGetTheFont() {
        assertThat(CitemRules.stylize("Magic Wand 12!")).isEqualTo("ᴍᴀɢɪᴄ ᴡᴀɴᴅ 𝟙𝟚!")
        assertThat(CitemRules.stylize("")).isEmpty()
        assertThat(CitemRules.stylize(null)).isNull()
    }

    @Test
    fun textAlreadyInTheFontStaysAsItIs() {
        assertThat(CitemRules.stylize("ᴍᴀɢɪᴄ 𝟙")).isEqualTo("ᴍᴀɢɪᴄ 𝟙")
    }

    @Test
    fun colourCodesAndTagsAreKept() {
        assertThat(CitemRules.stylize("&aGo §lnow")).isEqualTo("&aɢᴏ §lɴᴏᴡ")
        assertThat(CitemRules.stylize("<#FF00aa>red")).isEqualTo("<#FF00aa>ʀᴇᴅ")
        assertThat(CitemRules.stylize("<gradient:#fff:#000>ab</gradient>c"))
            .isEqualTo("<gradient:#fff:#000>ᴀʙ</gradient>ᴄ")
    }

    @Test
    fun placeholdersAreKept() {
        assertThat(CitemRules.stylize("Owner: {player_name}")).isEqualTo("ᴏᴡɴᴇʀ: {player_name}")
        assertThat(CitemRules.stylize("{economy.balance:gold} coins")).isEqualTo("{economy.balance:gold} ᴄᴏɪɴꜱ")
    }

    @Test
    fun bracketsThatAreNoTagOrPlaceholderAreText() {
        assertThat(CitemRules.stylize("a < b > c")).isEqualTo("ᴀ < ʙ > ᴄ")
        assertThat(CitemRules.stylize("{not a token}")).isEqualTo("{ɴᴏᴛ ᴀ ᴛᴏᴋᴇɴ}")
        assertThat(CitemRules.stylize("open { only")).isEqualTo("ᴏᴘᴇɴ { ᴏɴʟʏ")
        assertThat(CitemRules.stylize("R & D")).isEqualTo("ʀ & ᴅ")
    }
}
