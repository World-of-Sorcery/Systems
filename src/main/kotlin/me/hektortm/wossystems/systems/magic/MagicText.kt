package me.hektortm.wossystems.systems.magic

import me.hektortm.wossystems.WoSSystems
import me.hektortm.wossystems.text.ColorText
import net.kyori.adventure.text.Component
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer
import org.bukkit.ChatColor
import org.bukkit.entity.Player

/** Texts of `lang/magic.yml` outside chat lines (action bar, item names, menus). */
object MagicText {

    const val FILE = "magic"

    /** The text of [key] with `%x%` replaced pairwise, hex and & colours translated (also in the replacements, such as a spell name). */
    @Suppress("DEPRECATION") // ChatColor: the language files use & codes
    fun text(key: String, vararg replace: String): String {
        var t = WoSSystems.getInstance().langManager.getMessage(FILE, key)
        var i = 0
        while (i + 1 < replace.size) {
            t = t.replace(replace[i], replace[i + 1])
            i += 2
        }
        return ChatColor.translateAlternateColorCodes('&', ColorText.hex(t))
    }

    fun component(key: String, vararg replace: String): Component =
        LegacyComponentSerializer.legacySection().deserialize(text(key, *replace))

    fun actionBar(p: Player, key: String, vararg replace: String) {
        p.sendActionBar(component(key, *replace))
    }
}
