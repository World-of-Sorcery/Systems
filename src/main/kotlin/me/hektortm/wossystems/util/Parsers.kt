package me.hektortm.wossystems.util

import me.hektortm.wossystems.text.Letters
import org.bukkit.Bukkit
import org.bukkit.Color
import org.bukkit.Location
import java.util.Locale

/**
 * Static and instance utility methods for text conversion, location
 * serialisation, colour parsing, and cooldown formatting.
 *
 * Key capabilities:
 * - [parseUni] — converts a string to small-caps / stylised Unicode via the [Letters] enum map
 *   (instance method).
 * - [parseUniStatic] — alternative Unicode conversion using a character-array lookup table
 *   (static).
 * - [locationToString] / [stringToLocation] — serialise and deserialise Bukkit [Location]
 *   objects to/from a comma-separated `world,x,y,z[,yaw,pitch]` string.
 * - [parseColorFromString] / [hexToBukkitColor] — parse ARGB hex and HTML hex strings into
 *   Bukkit [Color] values.
 * - [formatCooldownTime] — formats a duration in seconds to a human-readable
 *   `[D'd ']HH:MM:SS` string.
 */
class Parsers {

    /**
     * Converts a string to stylised Unicode using the [Letters] enum.
     *
     * Each character is mapped to its corresponding Unicode small-cap or
     * stylised equivalent. Characters with no mapping are kept as-is.
     *
     * @param s the input string
     * @return the stylised Unicode string
     */
    fun parseUni(s: String): String {
        val result = StringBuilder()

        for (c in s) {
            // Map each character to the corresponding enum value
            val letterEnum: Letters? = when {
                Character.isLetter(c) -> Letters.valueOf(c.toString().uppercase(Locale.getDefault()))
                Character.isDigit(c) -> when (c) {
                    '0' -> Letters.ZERO
                    '1' -> Letters.ONE
                    '2' -> Letters.TWO
                    '3' -> Letters.THREE
                    '4' -> Letters.FOUR
                    '5' -> Letters.FIVE
                    '6' -> Letters.SIX
                    '7' -> Letters.SEVEN
                    '8' -> Letters.EIGHT
                    '9' -> Letters.NINE
                    else -> null
                }
                c == '_' -> Letters.UNDERSCORE
                c == '-' -> Letters.DASH
                c == '"' -> Letters.QUOTE
                c == '&' -> Letters.AMPERSAND
                c == '(' -> Letters.BRACKET_OPEN
                c == ')' -> Letters.BRACKET_CLOSED
                c == ':' -> Letters.COLON
                c == '=' -> Letters.EQUALS
                c == '!' -> Letters.EXCLAMATION
                c == '#' -> Letters.HASHTAG
                c == '+' -> Letters.PLUS
                c == '?' -> Letters.QUESTION
                c == '/' -> Letters.SLASH
                c == ';' -> Letters.SEMICOLON
                c == '%' -> Letters.PERCENTAGE
                c == '.' -> Letters.DOT
                c == ',' -> Letters.COMMA
                c == '*' -> Letters.STAR
                else -> null
            }

            // Append the Unicode value or the original character if no mapping exists
            if (letterEnum != null) {
                result.append(letterEnum.letter)
            } else {
                result.append(c) // Keep non-mapped characters as is
            }
        }

        return result.toString()
    }

    companion object {
        private const val NORMAL_CHARS =
            "abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789!@#\$%^&*()_+-=[]{};:'\",.<>/?\\|`~ "
        private val STYLIZED_CHARS = arrayOf(
            "ᴀ", "ʙ", "ᴄ", "ᴅ", "ᴇ", "ꜰ", "ɢ", "ʜ", "ɪ", "ᴊ", "ᴋ", "ʟ", "ᴍ",
            "ɴ", "ᴏ", "ᴘ", "ǫ", "ʀ", "ꜱ", "ᴛ", "ᴜ", "ᴠ", "ᴡ", "x", "ʏ", "ᴢ",
            "ᴀ", "ʙ", "ᴄ", "ᴅ", "ᴇ", "ꜰ", "ɢ", "ʜ", "ɪ", "ᴊ", "ᴋ", "ʟ", "ᴍ",
            "ɴ", "ᴏ", "ᴘ", "ǫ", "ʀ", "ꜱ", "ᴛ", "ᴜ", "ᴠ", "ᴡ", "x", "ʏ", "ᴢ",
            "𝟘", "𝟙", "𝟚", "𝟛", "𝟜", "𝟝", "𝟞", "𝟟", "𝟠", "𝟡", // Stylized numbers
            "!", "@", "#", "\$", "%", "^", "&", "*", "(", ")", "_", "+", "-",
            "=", "[", "]", "{", "}", ";", ":", "'", "\"", ",", ".", "<", ">",
            "/", "?", "\\", "|", "`", "~", " ", // Symbols and space
        )

        /**
         * Converts a string to stylised Unicode using a static character-array
         * lookup table. This is an alternative to [parseUni] that
         * does not require an instance.
         *
         * @param input the input string
         * @return the stylised string, with unmapped characters kept as-is
         */
        @JvmStatic
        fun parseUniStatic(input: String): String {
            val stylizedText = StringBuilder()
            for (c in input) {
                val index = NORMAL_CHARS.indexOf(c)
                if (index != -1) {
                    stylizedText.append(STYLIZED_CHARS[index])
                } else {
                    stylizedText.append(c) // Keep the character as-is if no mapping exists
                }
            }
            return stylizedText.toString()
        }

        /**
         * Serialises a [Location] to the format `world,x,y,z,yaw,pitch`.
         *
         * @param loc the location to serialise
         * @return a comma-separated string representation
         */
        @JvmStatic
        fun locationToString(loc: Location): String =
            loc.world!!.name + "," + loc.x + "," + loc.y + "," + loc.z + "," + loc.yaw + "," + loc.pitch

        /**
         * Parses a Bukkit [Color] from a string in the format `Color:[argb0xAARRGGBB]`.
         *
         * Returns `null` if the string is `null` or empty, and [Color.WHITE] if it
         * cannot be parsed.
         *
         * @param colorString the ARGB hex string to parse
         * @return the parsed [Color], or [Color.WHITE] as fallback
         */
        @JvmStatic
        fun parseColorFromString(colorString: String?): Color? {
            // Expected format: "Color:[argb0xFFFCBA03]"
            if (colorString.isNullOrEmpty()) {
                return null // Default fallback
            }

            try {
                val prefix = "Color:[argb0x"
                val suffix = "]"
                if (colorString.startsWith(prefix) && colorString.endsWith(suffix)) {
                    val hex = colorString.substring(prefix.length, colorString.length - suffix.length)
                    val argb = java.lang.Long.parseLong(hex, 16).toInt() // Must be long for unsigned ints > 0x7FFFFFFF

                    val red = (argb shr 16) and 0xFF
                    val green = (argb shr 8) and 0xFF
                    val blue = argb and 0xFF

                    return Color.fromRGB(red, green, blue)
                }
            } catch (e: Exception) {
                e.printStackTrace() // Log the error for debugging
            }
            return Color.WHITE // Default fallback
        }

        /**
         * Deserialises a location string in the format `world,x,y,z[,yaw,pitch]` back to
         * a Bukkit [Location].
         *
         * Yaw and pitch are optional and default to `0.0`. Returns `null` if the string
         * cannot be parsed or the world is not loaded.
         *
         * @param locationString the serialised location string
         * @return the corresponding [Location], or `null` on failure
         */
        @JvmStatic
        fun stringToLocation(locationString: String?): Location? {
            try {
                // Split the string by commas (Java's split: trailing empty parts are dropped)
                val parts = locationString!!.split(",").dropLastWhile { it.isEmpty() }
                require(parts.size >= 4) { "Location string must have at least 4 parts: world,x,y,z" }

                // Extract world name and coordinates
                val worldName = parts[0]
                val x = parts[1].toDouble()
                val y = parts[2].toDouble()
                val z = parts[3].toDouble()

                // Optional: Parse yaw and pitch if present
                val yaw = if (parts.size > 4) parts[4].toFloat() else 0.0f
                val pitch = if (parts.size > 5) parts[5].toFloat() else 0.0f

                // Get the world from the server
                val world = Bukkit.getWorld(worldName)
                    ?: throw IllegalArgumentException("World '$worldName' not found")

                // Return the location object
                return Location(world, x, y, z, yaw, pitch)
            } catch (e: Exception) {
                System.err.println("Failed to parse location string: $locationString")
                e.printStackTrace()
                return null // Return null if parsing fails
            }
        }

        /**
         * Formats a duration in seconds as a human-readable time string.
         *
         * Output format:
         * - When days > 0: `Dd HH:MM:SS`
         * - When hours > 0: `HH:MM:SS`
         * - When minutes > 0: `MM:SS`
         * - Otherwise: `SS`
         *
         * @param totalSeconds the total number of seconds remaining
         * @return a formatted time string
         */
        @JvmStatic
        fun formatCooldownTime(totalSeconds: Long): String {
            val days = totalSeconds / 86400
            val hours = (totalSeconds % 86400) / 3600
            val minutes = (totalSeconds % 3600) / 60
            val seconds = totalSeconds % 60

            if (days > 0) {
                return String.format("%dd %02d:%02d:%02d", days, hours, minutes, seconds)
            }
            if (hours > 0) {
                return String.format("%02d:%02d:%02d", hours, minutes, seconds)
            }
            if (minutes > 0) {
                return String.format("%02d:%02d", minutes, seconds)
            }
            return String.format("%02d", seconds)
        }

        /**
         * Converts a six-digit HTML hex colour string (with or without a leading
         * `#`) to a Bukkit [Color].
         *
         * @param hex the hex string, e.g. `"#FF8800"` or `"FF8800"`
         * @return the corresponding [Color], or `null` if the string
         *         is not a valid 6-digit hex value
         */
        @JvmStatic
        fun hexToBukkitColor(hex: String): Color? {
            val digits = if (hex.startsWith("#")) hex.substring(1) else hex

            if (digits.length != 6) {
                return null
            }

            return try {
                val red = Integer.parseInt(digits.substring(0, 2), 16)
                val green = Integer.parseInt(digits.substring(2, 4), 16)
                val blue = Integer.parseInt(digits.substring(4, 6), 16)

                Color.fromRGB(red, green, blue)
            } catch (e: NumberFormatException) {
                null
            }
        }
    }
}
