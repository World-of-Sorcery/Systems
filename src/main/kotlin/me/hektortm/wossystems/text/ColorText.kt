package me.hektortm.wossystems.text

import net.kyori.adventure.text.Component
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer
import java.util.regex.Pattern

/**
 * Coloured text as staff type it in holograms and displays: `&` / `§` codes and hex
 * colours written `<#RRGGBB>`, `&#RRGGBB` or `#RRGGBB`.
 */
object ColorText {

    // Matches both &#RRGGBB and #RRGGBB hex color codes (exactly 6 hex digits)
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
        // Normalise <#RRGGBB> → &#RRGGBB so the existing parser handles both forms
        val normalised = text.replace(Regex("<#([A-Fa-f0-9]{6})>"), "&#\$1")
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
}
