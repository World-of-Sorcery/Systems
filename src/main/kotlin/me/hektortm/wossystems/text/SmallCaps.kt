package me.hektortm.wossystems.text

/** Text in small capitals (`abc` → `ᴀʙᴄ`), digits as double-struck digits; the rest is kept. */
object SmallCaps {

    private const val NORMAL_CHARS =
        "abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789!@#\$%^&*()_+-=[]{};:'\",.<>/?\\|`~ "
    private val STYLIZED_CHARS = arrayOf(
        "ᴀ", "ʙ", "ᴄ", "ᴅ", "ᴇ", "ꜰ", "ɢ", "ʜ", "ɪ", "ᴊ", "ᴋ", "ʟ", "ᴍ",
        "ɴ", "ᴏ", "ᴘ", "ǫ", "ʀ", "ꜱ", "ᴛ", "ᴜ", "ᴠ", "ᴡ", "x", "ʏ", "ᴢ",
        "ᴀ", "ʙ", "ᴄ", "ᴅ", "ᴇ", "ꜰ", "ɢ", "ʜ", "ɪ", "ᴊ", "ᴋ", "ʟ", "ᴍ",
        "ɴ", "ᴏ", "ᴘ", "ǫ", "ʀ", "ꜱ", "ᴛ", "ᴜ", "ᴠ", "ᴡ", "x", "ʏ", "ᴢ",
        "𝟘", "𝟙", "𝟚", "𝟛", "𝟜", "𝟝", "𝟞", "𝟟", "𝟠", "𝟡",
        "!", "@", "#", "\$", "%", "^", "&", "*", "(", ")", "_", "+", "-",
        "=", "[", "]", "{", "}", ";", ":", "'", "\"", ",", ".", "<", ">",
        "/", "?", "\\", "|", "`", "~", " ",
    )

    @JvmStatic
    fun convert(input: String): String {
        val out = StringBuilder(input.length)
        for (c in input) {
            val index = NORMAL_CHARS.indexOf(c)
            if (index != -1) out.append(STYLIZED_CHARS[index]) else out.append(c)
        }
        return out.toString()
    }
}
