package me.hektortm.wossystems.systems.magic

import me.hektortm.wossystems.systems.magic.model.WandSkin

/** How a wand item looks (magic spec §6.1): the skin's model when owned, the colour as a tint. */
object WandRules {

    private val COLOR = Regex("#[0-9A-Fa-f]{6}")

    /**
     * The item model the wand shows: the skin's when the player owns it, else the wand
     * citem's own ([citemModel]); null keeps whatever the citem item has. A bare name
     * is in the `wos` namespace (as everywhere in Systems).
     */
    fun model(skin: WandSkin?, owned: Boolean, citemModel: String?): String? {
        val m = if (skin != null && owned && skin.itemModel.isNotBlank()) skin.itemModel else citemModel
        if (m.isNullOrBlank()) return null
        return if (':' in m) m else "wos:$m"
    }

    /** Whether the wand colour is applied (a skin may turn it off; the default model always takes it). */
    fun tinted(skin: WandSkin?, owned: Boolean): Boolean = skin == null || !owned || skin.tint

    fun isColor(s: String?): Boolean = s != null && COLOR.matches(s)

    /** `#RRGGBB` as an int; white for anything else. */
    fun rgb(hex: String?): Int = if (hex != null && isColor(hex)) hex.substring(1).toInt(16) else 0xFFFFFF
}
