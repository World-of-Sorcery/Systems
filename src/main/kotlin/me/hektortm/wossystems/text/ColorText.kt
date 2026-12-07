package me.hektortm.wossystems.text

import me.hektortm.wossystems.WoSSystems
import net.kyori.adventure.text.Component
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer
import org.bukkit.Color
import java.util.regex.Pattern

/**
 * Coloured text as staff type it in holograms and displays: `&` / `§` codes and hex
 * colours written `<#RRGGBB>`, `&#RRGGBB` or `#RRGGBB`; and Bukkit [Color]s read from text.
 */
object ColorText {

    /** `<#RRGGBB>`, normalised to `&#RRGGBB` before [HEX_PATTERN] runs. */
    private val TAG_PATTERN = Regex("<#([A-Fa-f0-9]{6})>")

    /** Both `&#RRGGBB` and `#RRGGBB` (exactly 6 hex digits). */
    private val HEX_PATTERN: Pattern = Pattern.compile("&?#([A-Fa-f0-9]{6})")

    /** The text as a component, every colour form above understood. */
    @JvmStatic
    fun component(text: String?): Component =
        LegacyComponentSerializer.legacySection().deserialize(legacy(text ?: ""))

    /**
     * Converts <#RRGGBB>, &#RRGGBB and #RRGGBB hex codes to the §x§R§R§G§G§B§B format that
     * LegacyComponentSerializer understands, then converts & to §.
     */
    @JvmStatic
    fun legacy(text: String): String = hex(text).replace('&', '§')

    /**
     * Only the hex part of [legacy]: `<#RRGGBB>`, `&#RRGGBB` and `#RRGGBB` become
     * §x§R§R§G§G§B§B; every other `&` stays (for texts whose `&` codes are translated
     * elsewhere, such as the magic language texts).
     */
    @JvmStatic
    fun hex(text: String): String {
        if (text.indexOf('#') < 0) return text // every hex form needs a '#'
        val normalised = text.replace(TAG_PATTERN, "&#\$1")
        val matcher = HEX_PATTERN.matcher(normalised)
        val sb = StringBuilder()
        while (matcher.find()) {
            val replacement = StringBuilder("§x")
            for (c in matcher.group(1)) replacement.append('§').append(c)
            matcher.appendReplacement(sb, replacement.toString())
        }
        matcher.appendTail(sb)
        return sb.toString()
    }

    /**
     * A Bukkit colour from Bukkit's own text form `Color:[argb0xAARRGGBB]` (alpha ignored).
     * `null` for a missing or empty text, [Color.WHITE] for any other unreadable one.
     */
    @JvmStatic
    fun bukkitColorArgb(text: String?): Color? {
        if (text.isNullOrEmpty()) return null
        val prefix = "Color:[argb0x"
        val suffix = "]"
        if (!text.startsWith(prefix) || !text.endsWith(suffix)) return Color.WHITE
        return try {
            // Parsed as a long: unsigned values above 0x7FFFFFFF don't fit an int
            val argb = java.lang.Long.parseLong(text.substring(prefix.length, text.length - suffix.length), 16).toInt()
            Color.fromRGB((argb shr 16) and 0xFF, (argb shr 8) and 0xFF, argb and 0xFF)
        } catch (e: NumberFormatException) {
            WoSSystems.instanceOrNull()?.logger?.warning("Unreadable colour '$text': ${e.message}")
            Color.WHITE
        }
    }

    /** A Bukkit colour from six hex digits, with or without `#`; `null` when they aren't. */
    @JvmStatic
    fun bukkitColorHex(hex: String): Color? {
        val digits = hex.removePrefix("#")
        if (digits.length != 6) return null
        return try {
            Color.fromRGB(
                Integer.parseInt(digits.substring(0, 2), 16),
                Integer.parseInt(digits.substring(2, 4), 16),
                Integer.parseInt(digits.substring(4, 6), 16),
            )
        } catch (e: NumberFormatException) {
            null
        }
    }
}
