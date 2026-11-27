package me.hektortm.wossystems.systems.magic.cast

import com.google.gson.JsonArray
import com.google.gson.JsonObject
import kotlin.math.pow

/**
 * The notes of a Song node (2026-11-03): which sound plays at which tick, at which pitch.
 * A note is `{sound, note 0–24, volume 0–2, wait ticks}` as the API checks it; this
 * only reads, so a bad entry (no sound) is skipped but its wait still counts.
 */
object Song {

    /** One sound of the song: `tick` counted from the song's start. */
    @JvmRecord
    data class Note(val sound: String, val pitch: Float, val volume: Float, val tick: Int)

    /** A note block's pitch: 12 is the sound's own pitch, each step a semitone, 0 and 24 an octave down / up. */
    @JvmStatic
    fun pitch(note: Int): Float = 2.0.pow((maxOf(0, minOf(24, note)) - 12) / 12.0).toFloat()

    /** Every note of `list` with the tick it sounds at, played `loops` times in a row. */
    @JvmStatic
    fun schedule(list: JsonArray, loops: Int): List<Note> {
        val once = ArrayList<Note>()
        var tick = 0
        for (e in list) {
            if (!e.isJsonObject) continue
            val o = e.asJsonObject
            val sound = string(o, "sound")
            if (sound.isNotBlank()) {
                once.add(Note(sound, pitch(number(o, "note", 12.0).toInt()), maxOf(0.0, minOf(2.0, number(o, "volume", 1.0))).toFloat(), tick))
            }
            tick += maxOf(0.0, minOf(200.0, number(o, "wait", 0.0))).toInt()
        }
        val out = ArrayList<Note>()
        for (play in 0 until maxOf(1, loops)) {
            for (n in once) out.add(Note(n.sound, n.pitch, n.volume, n.tick + play * tick))
        }
        return out
    }

    private fun string(o: JsonObject, key: String): String {
        val v = o.get(key)
        return if (v != null && v.isJsonPrimitive && v.asJsonPrimitive.isString) v.asString else ""
    }

    private fun number(o: JsonObject, key: String, fallback: Double): Double {
        val v = o.get(key)
        return if (v != null && v.isJsonPrimitive && v.asJsonPrimitive.isNumber) v.asDouble else fallback
    }
}
