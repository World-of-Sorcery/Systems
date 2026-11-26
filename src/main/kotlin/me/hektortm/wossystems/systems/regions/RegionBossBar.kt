package me.hektortm.wossystems.systems.regions

import me.hektortm.wossystems.text.LettersBg
import me.hektortm.wossystems.text.LettersBg.BORDER_LEFT
import me.hektortm.wossystems.text.LettersBg.BORDER_RIGHT
import me.hektortm.wossystems.text.LettersBg.NEGATIVE_SPACE
import net.kyori.adventure.bossbar.BossBar
import net.kyori.adventure.text.Component
import net.kyori.adventure.text.serializer.gson.GsonComponentSerializer
import org.bukkit.entity.Player
import java.util.UUID
import java.util.regex.Matcher
import java.util.regex.Pattern

class RegionBossBar {
    private val bossbars = HashMap<UUID, BossBar>()

    fun createBossBar(p: Player) {
        val regionBar = BossBar.bossBar(
            Component.text(""),
            1.0f,
            BossBar.Color.WHITE,
            BossBar.Overlay.PROGRESS,
        )
        regionBar.addViewer(p)
        bossbars[p.uniqueId] = regionBar
    }

    fun updateBossBar(p: Player, regionName: String) {
        val bossBar = bossbars[p.uniqueId] ?: return

        if (regionName.isEmpty()) {
            bossBar.name(Component.text(""))
            return
        }

        // Apply the color to the text
        val formattedName = applyColorAndNegativeSpace(regionName)

        val borderLeft = BORDER_LEFT.letter + NEGATIVE_SPACE.letter
        val borderRight = BORDER_RIGHT.letter

        val title = String.format("$borderLeft%s$borderRight", formattedName)

        val rawJson = String.format(
            """
            [
                {"text":"%s", "shadow_color":0}
            ]
            """.trimIndent() + "\n",
            title,
        )

        val component = GsonComponentSerializer.gson().deserialize(rawJson)
        bossBar.name(component)
    }

    fun removeBossBar(p: Player) {
        bossbars.remove(p.uniqueId)?.removeViewer(p)
    }

    private fun applyColorAndNegativeSpace(input: String): String {
        val result = StringBuilder()

        // Step 1: Replace hex colors (&#rrggbb → §x§r§r§g§g§b§b)
        val hexMatcher = HEX_COLOR_PATTERN.matcher(input)
        val hexBuffer = StringBuffer()
        while (hexMatcher.find()) {
            val hex = hexMatcher.group(1) // e.g., "ffaa00"
            val replacement = StringBuilder("§x")
            for (c in hex) {
                replacement.append('§').append(c)
            }
            hexMatcher.appendReplacement(hexBuffer, Matcher.quoteReplacement(replacement.toString()))
        }
        hexMatcher.appendTail(hexBuffer)
        var coloredInput = hexBuffer.toString()

        // Step 2: Replace legacy codes (&a, &l → §a, §l)
        coloredInput = LEGACY_COLOR_PATTERN.matcher(coloredInput).replaceAll("§\$1")

        // Step 3: Apply character mapping and preserve current formatting
        val currentFormat = StringBuilder() // Holds active formatting (e.g., §6§l)
        val chars = coloredInput.toCharArray()

        var i = 0
        while (i < chars.size) {
            val c = chars[i]

            // Handle § formatting codes
            if (c == '§' && i + 1 < chars.size) {
                currentFormat.append(c).append(chars[i + 1])
                i += 2 // Skip formatting code
                continue
            }

            val letterEnum: LettersBg? = when {
                Character.isLetter(c) -> try {
                    LettersBg.valueOf(c.toString())
                } catch (ignored: IllegalArgumentException) {
                    null
                }
                Character.isDigit(c) -> when (c) {
                    '0' -> LettersBg.ZERO
                    '1' -> LettersBg.ONE
                    '2' -> LettersBg.TWO
                    '3' -> LettersBg.THREE
                    '4' -> LettersBg.FOUR
                    '5' -> LettersBg.FIVE
                    '6' -> LettersBg.SIX
                    '7' -> LettersBg.SEVEN
                    '8' -> LettersBg.EIGHT
                    '9' -> LettersBg.NINE
                    else -> null
                }
                c == ' ' -> LettersBg.SPACE
                c == ':' -> LettersBg.COLON
                else -> null
            }

            if (letterEnum != null) {
                result.append(currentFormat).append(letterEnum.letter).append(NEGATIVE_SPACE.letter)
            } else {
                result.append(currentFormat).append(c).append(NEGATIVE_SPACE.letter)
            }
            i++
        }

        return result.toString()
    }

    private companion object {
        val HEX_COLOR_PATTERN: Pattern = Pattern.compile("(?i)&?#([A-Fa-f0-9]{6})")
        val LEGACY_COLOR_PATTERN: Pattern = Pattern.compile("&([0-9a-fk-orA-FK-OR])")
    }
}
