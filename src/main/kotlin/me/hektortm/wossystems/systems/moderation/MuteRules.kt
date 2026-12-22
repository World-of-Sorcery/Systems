package me.hektortm.wossystems.systems.moderation

import java.util.Locale

object MuteRules {
    /** Vanilla talk under its plain name; /tell, /msg and /w are the plugin's there, and only vanilla with the prefix. */
    private val TALK = setOf("me", "teammsg", "tm")
    private val WHISPER = setOf("tell", "msg", "w")
    private const val VANILLA = "minecraft:"

    /** Whether a typed command line is one of vanilla's ways to talk, which don't know about mutes. */
    fun isVanillaTalk(command: String): Boolean {
        val name = command.removePrefix("/").substringBefore(' ').lowercase(Locale.ROOT)
        val plain = name.removePrefix(VANILLA)
        return plain in TALK || (name.startsWith(VANILLA) && plain in WHISPER)
    }

    /** The plugin's /msg for vanilla's own whisper (/minecraft:tell …), which no report could show; null for anything else. */
    fun asPluginMsg(command: String): String? {
        val name = command.removePrefix("/").substringBefore(' ').lowercase(Locale.ROOT)
        if (!name.startsWith(VANILLA) || name.removePrefix(VANILLA) !in WHISPER) return null
        return "/msg" + command.removePrefix("/").drop(name.length)
    }
}
