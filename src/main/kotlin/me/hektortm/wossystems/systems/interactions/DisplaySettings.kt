package me.hektortm.wossystems.systems.interactions

import com.google.gson.JsonElement
import com.google.gson.JsonObject
import com.google.gson.JsonParser

/**
 * What one interaction display shows and how, read from its settings JSON.
 * Reading never fails: a missing or unreadable value gets its default.
 * No server types, so it can be unit-tested.
 */
@JvmRecord
data class DisplaySettings(
    val kind: Kind,
    val block: String,
    val item: String,
    val itemModel: String,
    val head: String,
    val citem: String,
    val itemDisplay: String,
    val offset: Vec3,
    val yaw: Float,
    val pitch: Float,
    val translation: Vec3,
    val scale: Vec3,
    val leftRotationDeg: Vec3,
    val rightRotationDeg: Vec3,
    val billboard: String,
    val brightness: Brightness?,
    val glowing: Boolean,
    val glowColor: Int,
    val viewRange: Float,
    val shadowRadius: Float,
    val shadowStrength: Float,
    val width: Float,
    val height: Float,
    val bob: Bob,
    val spin: Spin,
    val touch: Touch,
) {

    enum class Kind { BLOCK, ITEM, CITEM }

    @JvmRecord
    data class Vec3(val x: Double, val y: Double, val z: Double) {
        companion object {
            @JvmField
            val ZERO = Vec3(0.0, 0.0, 0.0)

            @JvmField
            val ONE = Vec3(1.0, 1.0, 1.0)
        }
    }

    /** Light levels 0–15 that replace the world's light on the display. */
    @JvmRecord
    data class Brightness(val block: Int, val sky: Int)

    /** Floating up and down: `height` blocks from lowest to highest point, one cycle per `periodTicks`. */
    @JvmRecord
    data class Bob(val enabled: Boolean, val height: Double, val periodTicks: Int)

    /** Turning around an axis ('x', 'y' or 'z'): one full turn per `periodTicks`. */
    @JvmRecord
    data class Spin(val enabled: Boolean, val periodTicks: Int, val axis: Char, val reverse: Boolean)

    /** The box that runs the interaction: by walking into it, by clicking it, or both. */
    @JvmRecord
    data class Touch(val walk: Boolean, val click: Boolean, val width: Double, val height: Double) {
        fun enabled(): Boolean = walk || click
    }

    fun animated(): Boolean = bob.enabled || spin.enabled

    companion object {
        /** The fastest animation: half a second per cycle or turn. */
        const val MIN_PERIOD_TICKS = 10

        @JvmStatic
        fun parse(json: String?): DisplaySettings {
            val o = jsonObject(json)
            val transformation = child(o, "transformation")
            val animation = child(o, "animation")
            val bob = child(animation, "bob")
            val spin = child(animation, "spin")
            val touch = child(o, "touch")
            val brightness = if (o.has("brightness") && o.get("brightness").isJsonObject) o.getAsJsonObject("brightness") else null

            return DisplaySettings(
                kind(text(o, "kind", "item")),
                text(o, "block", "minecraft:stone"),
                text(o, "item", "minecraft:stone"),
                text(o, "item_model", ""),
                text(o, "head", ""),
                text(o, "citem", ""),
                text(o, "item_display", "none"),
                vec3(o, "offset", Vec3.ZERO),
                number(o, "yaw", 0.0).toFloat(),
                number(o, "pitch", 0.0).toFloat(),
                vec3(transformation, "translation", Vec3.ZERO),
                vec3(transformation, "scale", Vec3.ONE),
                vec3(transformation, "left_rotation_deg", Vec3.ZERO),
                vec3(transformation, "right_rotation_deg", Vec3.ZERO),
                text(o, "billboard", "fixed"),
                if (brightness == null) null else Brightness(level(brightness, "block"), level(brightness, "sky")),
                flag(o, "glowing"),
                number(o, "glow_color_override", 0.0).toInt(),
                number(o, "view_range", 1.0).toFloat(),
                number(o, "shadow_radius", 0.0).toFloat(),
                number(o, "shadow_strength", 1.0).toFloat(),
                number(o, "width", 0.0).toFloat(),
                number(o, "height", 0.0).toFloat(),
                Bob(flag(bob, "enabled"), number(bob, "height", 0.25), periodTicks(bob, 3.0)),
                Spin(flag(spin, "enabled"), periodTicks(spin, 4.0), axis(text(spin, "axis", "y")), flag(spin, "reverse")),
                // "enabled" is how the first version stored "walk".
                Touch(flag(touch, "walk") || flag(touch, "enabled"), flag(touch, "click"),
                    maxOf(0.0, number(touch, "width", 1.0)), maxOf(0.0, number(touch, "height", 1.0))),
            )
        }

        private fun jsonObject(json: String?): JsonObject {
            if (json == null || json.isBlank()) return JsonObject()
            return try {
                val e = JsonParser.parseString(json)
                if (e.isJsonObject) e.asJsonObject else JsonObject()
            } catch (e: RuntimeException) {
                JsonObject()
            }
        }

        private fun child(o: JsonObject, key: String): JsonObject {
            val e = o.get(key)
            return if (e != null && e.isJsonObject) e.asJsonObject else JsonObject()
        }

        private fun isNumber(e: JsonElement?): Boolean = e != null && e.isJsonPrimitive && e.asJsonPrimitive.isNumber

        private fun number(o: JsonObject, key: String, fallback: Double): Double {
            val e = o.get(key)
            if (!isNumber(e)) return fallback
            val value = e!!.asDouble
            return if (value.isFinite()) value else fallback
        }

        private fun text(o: JsonObject, key: String, fallback: String): String {
            val e = o.get(key)
            if (e == null || !e.isJsonPrimitive || !e.asJsonPrimitive.isString) return fallback
            val value = e.asString.trim { it <= ' ' }
            return value.ifEmpty { fallback }
        }

        private fun flag(o: JsonObject, key: String): Boolean {
            val e = o.get(key)
            return e != null && e.isJsonPrimitive && e.asJsonPrimitive.isBoolean && e.asBoolean
        }

        private fun vec3(o: JsonObject, key: String, fallback: Vec3): Vec3 {
            val e = o.get(key)
            if (e == null || !e.isJsonArray) return fallback
            val a = e.asJsonArray
            if (a.size() != 3 || !isNumber(a.get(0)) || !isNumber(a.get(1)) || !isNumber(a.get(2))) return fallback
            return Vec3(a.get(0).asDouble, a.get(1).asDouble, a.get(2).asDouble)
        }

        private fun level(brightness: JsonObject, key: String): Int = maxOf(0.0, minOf(15.0, number(brightness, key, 15.0))).toInt()

        /** Seconds per cycle in the JSON, ticks here; never faster than [MIN_PERIOD_TICKS]. */
        private fun periodTicks(o: JsonObject, fallbackSeconds: Double): Int =
            maxOf(MIN_PERIOD_TICKS.toLong(), Math.round(number(o, "period", fallbackSeconds) * 20)).toInt()

        private fun kind(kind: String): Kind {
            if ("block".equals(kind, ignoreCase = true)) return Kind.BLOCK
            if ("citem".equals(kind, ignoreCase = true)) return Kind.CITEM
            return Kind.ITEM
        }

        private fun axis(axis: String): Char {
            val c = Character.toLowerCase(axis[0])
            return if (c == 'x' || c == 'z') c else 'y'
        }
    }
}
