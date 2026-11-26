package me.hektortm.wossystems.systems.citems

import com.google.gson.JsonObject
import me.hektortm.wosCore.server.ServerIdentity
import me.hektortm.wossystems.placeholder.Placeholders
import me.hektortm.wossystems.systems.guis.GuiRules
import java.util.Locale
import kotlin.math.roundToInt

/**
 * The rules of custom items that need no server: how the portal's values are
 * read, and the custom (small caps) font.
 */
object CitemRules {

    /** Not placeable. */
    const val PLACE_NONE = 0
    /** Placed with a small hitbox (a dead coral fan). */
    const val PLACE_SMALL = 1
    /** Placed with a full-block hitbox (a barrier). */
    const val PLACE_NORMAL = 2

    private const val SMALL_CAPS = "ᴀʙᴄᴅᴇꜰɢʜɪᴊᴋʟᴍɴᴏᴘǫʀꜱᴛᴜᴠᴡxʏᴢ"
    /** 𝟘, the first of the ten font digits. */
    private const val FONT_ZERO = 0x1D7D8
    private const val FORMAT_CODES = "0123456789abcdefklmnorx"

    /** A placed item's rotation step, in degrees. */
    private const val TURN_STEP = 45

    /** Whether the item data marks the one wand item (magic spec §6.2): `"wand": true`. */
    @JvmStatic
    fun isWand(data: JsonObject): Boolean {
        val w = data.get("wand")
        return w != null && w.isJsonPrimitive && w.asJsonPrimitive.isBoolean && w.asBoolean
    }

    /** The item data's magic component as JSON (kept on the item for the engine), or null for none (spec §6.3). */
    @JvmStatic
    fun magicComponent(data: JsonObject): String? {
        val m = data.get("magic")
        return if (m != null && m.isJsonObject) m.toString() else null
    }

    /**
     * The item data's tooltip style: `"ns:name"` as written, a bare name is
     * ours (`wos`); null for none or a value that is no valid key.
     */
    @JvmStatic
    fun tooltipStyle(data: JsonObject): GuiRules.Key? {
        val t = data.get("tooltip")
        if (t == null || !t.isJsonPrimitive) return null
        return GuiRules.resourceKey(t.asString, "wos")
    }

    /**
     * Whether placing a custom item (as a block or as a display) is refused on this server.
     * Only a server whose tag was set explicitly to `live` refuses. A server without a
     * tag is the pre-network legacy single server: its `isLive()` is true by default,
     * but it places citems today, and a release before the network exists must not stop that.
     * Hub, backend and staging may place them.
     */
    @JvmStatic
    fun placeRefused(identity: ServerIdentity): Boolean = identity.configured() && identity.isLive

    /**
     * The yaw of an item placed by a player looking along `playerYaw`: turned
     * to face them, at the nearest 45° step, as 0 up to (not including) 360.
     */
    @JvmStatic
    fun facingYaw(playerYaw: Float): Float {
        val steps = ((playerYaw + 180f) / TURN_STEP).roundToInt()
        return Math.floorMod(steps * TURN_STEP, 360).toFloat()
    }

    /**
     * The portal's placeable flag as the number stored on the item: "small",
     * "normal" (older items: "large"), anything else is not placeable.
     */
    @JvmStatic
    fun placeable(flag: String?): Int {
        if (flag == null) return PLACE_NONE
        return when (flag.trim { it <= ' ' }.lowercase(Locale.ROOT)) {
            "small" -> PLACE_SMALL
            "normal", "large" -> PLACE_NORMAL
            else -> PLACE_NONE
        }
    }

    /**
     * `text` in the custom font: letters as small caps, digits as font
     * digits. Colour codes (`&a`, `§l`), tags (`<#FF0000>`,
     * `<gradient:…>`) and `{placeholders}` are kept as written, so
     * they still work.
     */
    @JvmStatic
    fun stylize(text: String?): String? {
        if (text == null || text.isEmpty()) return text
        val out = StringBuilder(text.length + 8)
        var i = 0
        while (i < text.length) {
            val keep = verbatimLength(text, i)
            if (keep > 0) {
                out.append(text, i, i + keep)
                i += keep
                continue
            }
            appendStyled(out, text[i])
            i++
        }
        return out.toString()
    }

    /** How many characters from `i` are a code, tag or placeholder (0: none). */
    private fun verbatimLength(text: String, i: Int): Int {
        val c = text[i]
        if ((c == '§' || c == '&') && i + 1 < text.length &&
            FORMAT_CODES.indexOf(Character.toLowerCase(text[i + 1])) >= 0
        ) {
            return 2
        }
        if (c == '<') return enclosedLength(text, i, '<', '>', false)
        if (c == '{') return enclosedLength(text, i, '{', '}', true)
        return 0
    }

    /** The length of a tag or placeholder starting at `open`, or 0 if it isn't one. */
    private fun enclosedLength(text: String, open: Int, opening: Char, closing: Char, placeholder: Boolean): Int {
        val close = text.indexOf(closing, open + 1)
        if (close < 0) return 0
        val inner = text.indexOf(opening, open + 1)
        if (inner in 0 until close) return 0
        val content = text.substring(open + 1, close)
        val matches = if (placeholder) Placeholders.parse(content) != null else isTag(content)
        return if (matches) close - open + 1 else 0
    }

    /** What is between `<` and `>` of a tag: `#FF0000`, `bold`, `/gradient` … not "a < b > c". */
    private fun isTag(content: String): Boolean {
        if (content.isEmpty() || content.indexOf(' ') >= 0) return false
        val first = content[0]
        return first == '#' || first == '/' || first == '!' || isAsciiLetter(first)
    }

    private fun isAsciiLetter(c: Char): Boolean = c in 'a'..'z' || c in 'A'..'Z'

    private fun appendStyled(out: StringBuilder, c: Char) {
        if (isAsciiLetter(c)) out.append(SMALL_CAPS[Character.toLowerCase(c) - 'a'])
        else if (c in '0'..'9') out.appendCodePoint(FONT_ZERO + (c - '0'))
        else out.append(c)
    }
}
