package me.hektortm.wossystems.util

import me.hektortm.wossystems.text.ColorText
import me.hektortm.wossystems.text.SmallCaps
import me.hektortm.wossystems.text.TimeFormat
import org.bukkit.Color
import org.bukkit.Location

/**
 * The old entry point that Java callers still use. Each method hands over to the class that
 * owns the job; new code calls those directly. Removed once no Java caller is left (Task 21).
 */
object Parsers {

    @JvmStatic
    fun parseUniStatic(input: String): String = SmallCaps.convert(input)

    @JvmStatic
    fun locationToString(loc: Location): String = Locations.serialize(loc)

    @JvmStatic
    fun stringToLocation(locationString: String?): Location? = Locations.parse(locationString)

    @JvmStatic
    fun formatCooldownTime(totalSeconds: Long): String = TimeFormat.cooldown(totalSeconds)

    @JvmStatic
    fun parseColorFromString(colorString: String?): Color? = ColorText.bukkitColorArgb(colorString)

    @JvmStatic
    fun hexToBukkitColor(hex: String): Color? = ColorText.bukkitColorHex(hex)
}
