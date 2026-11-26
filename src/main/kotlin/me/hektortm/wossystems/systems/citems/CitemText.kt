package me.hektortm.wossystems.systems.citems

import com.google.gson.JsonArray
import com.google.gson.JsonObject
import net.kyori.adventure.text.Component
import net.kyori.adventure.text.minimessage.MiniMessage
import org.bukkit.inventory.meta.ItemMeta
import org.bukkit.persistence.PersistentDataType

/**
 * A custom item's name and lore: how its text is read (legacy & / § codes, hex tags,
 * gradients, the custom font) and how the name and lore pages are put on the item.
 */
object CitemText {

    private val MM: MiniMessage = MiniMessage.miniMessage()

    // Maps legacy §/& color codes to <#HEX> MiniMessage equivalents
    private val LEGACY_TO_MM: Map<Char, String> = mapOf(
        '0' to "<#000000>", '1' to "<#0000AA>", '2' to "<#00AA00>",
        '3' to "<#00AAAA>", '4' to "<#AA0000>", '5' to "<#AA00AA>",
        '6' to "<#FFAA00>", '7' to "<#AAAAAA>", '8' to "<#555555>",
        '9' to "<#5555FF>", 'a' to "<#55FF55>", 'b' to "<#55FFFF>",
        'c' to "<#FF5555>", 'd' to "<#FF55FF>", 'e' to "<#FFFF55>",
        'f' to "<#FFFFFF>",
        'k' to "<obfuscated>", 'l' to "<bold>", 'o' to "<italic>", 'm' to "<strikethrough>",
        'n' to "<underlined>", 'r' to "<reset>",
    )

    /**
     * Puts the name and the first lore page on the item. The name is kept as typed when it has
     * placeholders, and every page when there is more than one or any has placeholders (for the
     * F-key page switch and for filling them in per player, see [CitemManager.personalize]).
     */
    fun apply(meta: ItemMeta, data: JsonObject, font: Boolean) {
        if (data.has("display_name") && !data.get("display_name").isJsonNull) {
            val name = data.get("display_name").asString
            meta.displayName(text(name, font))
            // Kept as typed so its placeholders can be filled in per player
            if (name.indexOf('{') >= 0) {
                meta.persistentDataContainer.set(CitemBuilder.KEY_NAME_TEMPLATE, PersistentDataType.STRING, name)
            }
        }

        // Prefer lore_pages; fall back to lore array
        val loreLines = ArrayList<String>()
        var pages = JsonArray()
        if (data.has("lore_pages") && data.get("lore_pages").isJsonArray) {
            pages = data.getAsJsonArray("lore_pages")
            // Show only page 0 initially
            if (pages.size() > 0 && pages.get(0).isJsonArray) {
                for (line in pages.get(0).asJsonArray) loreLines.add(line.asString)
            }
        } else if (data.has("lore") && data.get("lore").isJsonArray) {
            val page = data.getAsJsonArray("lore")
            for (line in page) loreLines.add(line.asString)
            pages.add(page)
        }
        // Store all pages in PDC: for F-key cycling, and for lore with placeholders
        if (pages.size() > 1 || pages.toString().indexOf('{') >= 0) {
            meta.persistentDataContainer.set(CitemBuilder.KEY_LORE_PAGES, PersistentDataType.STRING, pages.toString())
            meta.persistentDataContainer.set(CitemBuilder.KEY_LORE_PAGE, PersistentDataType.INTEGER, 0)
        }
        if (loreLines.isNotEmpty()) meta.lore(loreLines.map { text(it, font) })
    }

    /**
     * Parses a string that may contain:
     *   - Legacy §/& color codes
     *   - <#RRGGBB> hex color tags
     *   - <gradient:#FROM:#TO>text</gradient>
     * All three are normalised to MiniMessage before parsing.
     */
    @JvmStatic
    fun parseText(raw: String?): Component {
        if (raw == null || raw.isEmpty()) return Component.empty()
        return MM.deserialize("<!italic>" + preprocessLegacy(raw))
    }

    /** A name or lore line: [parseText], in the custom font when the item uses it. */
    @JvmStatic
    fun text(raw: String?, font: Boolean): Component = parseText(if (font) CitemRules.stylize(raw) else raw)

    /**
     * Converts §x / &x legacy codes to their MiniMessage equivalents so that
     * MiniMessage.deserialize() can handle everything in one pass.
     */
    private fun preprocessLegacy(raw: String): String {
        val sb = StringBuilder(raw.length)
        var i = 0
        while (i < raw.length) {
            val c = raw[i]
            if ((c == '§' || c == '&') && i + 1 < raw.length) {
                val mm = LEGACY_TO_MM[Character.toLowerCase(raw[i + 1])]
                if (mm != null) {
                    sb.append(mm)
                    i += 2
                    continue
                }
            }
            // A § MiniMessage doesn't know makes it throw, and the item then fails to load: drop it.
            if (c != '§') sb.append(c)
            i++
        }
        return sb.toString()
    }
}
