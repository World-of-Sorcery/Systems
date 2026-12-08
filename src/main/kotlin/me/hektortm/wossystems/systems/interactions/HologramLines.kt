package me.hektortm.wossystems.systems.interactions

import com.github.retrooper.packetevents.protocol.entity.data.EntityData
import com.github.retrooper.packetevents.protocol.entity.data.EntityDataTypes
import com.github.retrooper.packetevents.util.Quaternion4f
import com.github.retrooper.packetevents.util.Vector3f
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import me.hektortm.wossystems.placeholder.Placeholders
import me.hektortm.wossystems.systems.interactions.model.InteractionHologram
import me.hektortm.wossystems.systems.interactions.model.InteractionKey
import me.hektortm.wossystems.text.ColorText
import net.kyori.adventure.text.Component
import org.bukkit.entity.Player

/**
 * What a hologram says and how its text display looks: the lines with their placeholders
 * filled in, and the entity metadata built from the text and the hologram's settings JSON.
 *
 * A line whose placeholders are the same for every player (none, or only glyphs, shifts,
 * glyph-sheet texts and global stats; see [Placeholders.perPlayer]) is filled in once per
 * pass of the interaction task and shared by every viewer; every other line per viewer.
 *
 * @param resolve fills in a text's placeholders for a player (null: none) at a binding
 */
class HologramLines(private val resolve: (String?, Player?, InteractionKey?) -> String?) {

    /** This pass's lines that read the same for everyone, as filled in. */
    private val shared = HashMap<String, String?>()

    /** Whether a line reads differently per player, by its text (cleared with the pass). */
    private val perPlayer = HashMap<String, Boolean>()

    /** Starts a pass of the interaction task: shared lines are filled in again. */
    fun beginPass() {
        shared.clear()
        perPlayer.clear()
    }

    /**
     * The text with its {placeholder} tokens filled in for the player at this
     * binding (so local cooldowns show); unknown ones stay as written.
     */
    fun text(line: String?, player: Player, key: InteractionKey?): String? {
        if (line == null || perPlayer.getOrPut(line) { Placeholders.perPlayer(line) }) return resolve(line, player, key)
        if (shared.containsKey(line)) return shared[line]
        val text = resolve(line, null, key)
        shared[line] = text
        return text
    }

    /** The resolved lines and the settings of the visible holograms: a change needs a metadata update. */
    fun contentFingerprint(player: Player, holograms: List<InteractionHologram>, key: InteractionKey?): String {
        val sb = StringBuilder()
        for (h in holograms) {
            for (line in h.hologram) sb.append(text(line, player, key)).append('\n')
            sb.append(h.settings).append('\u0000')
        }
        return sb.toString()
    }

    /** Every line of the visible holograms in one component, or null when they have no lines. */
    fun combined(player: Player, holograms: List<InteractionHologram>, key: InteractionKey?): Component? {
        val lines = holograms.flatMap { h -> h.hologram.map { ColorText.component(text(it, player, key)) } }
        if (lines.isEmpty()) return null
        var combined = lines[0]
        for (i in 1 until lines.size) combined = combined.append(Component.newline()).append(lines[i])
        return combined
    }

    /**
     * The full metadata of a TextDisplay: the text, and what the settings of the first
     * visible hologram that has some set. Used by the spawn and the live update alike.
     */
    fun metadata(text: Component, holograms: List<InteractionHologram>): List<EntityData<*>> =
        metadata(text, parseSettings(holograms.map { it.settings }.firstOrNull { it != null && it.isNotBlank() }))

    // ── Metadata index constants for Display / TextDisplay entities (MC 1.21.x) ──
    private enum class Meta(val index: Int) {
        // Display base
        INTERPOLATION_DELAY(8),
        INTERPOLATION_DURATION(9),
        TRANSLATION(11),
        SCALE(12),
        LEFT_ROTATION(13),
        RIGHT_ROTATION(14),
        BILLBOARD(15),
        VIEW_RANGE(17),
        SHADOW_RADIUS(18),
        SHADOW_STRENGTH(19),
        WIDTH(20),
        HEIGHT(21),
        GLOW_COLOR(22),
        // TextDisplay specific
        TEXT(23),
        LINE_WIDTH(24),
        BACKGROUND(25),
        TEXT_OPACITY(26),
        STYLE_FLAGS(27),
    }

    /** Which axis the TextDisplay rotates around to face the player. */
    private enum class Billboard(val value: Byte) {
        /** No rotation — fixed in world space. */
        FIXED(0),
        /** Rotates around the vertical (Y) axis only. */
        VERTICAL(1),
        /** Rotates around the horizontal axis only. */
        HORIZONTAL(2),
        /** Always faces the player (full billboard). */
        CENTER(3),
    }

    private companion object {
        /** Parses a settings JSON string into a JsonObject, or returns null if absent/invalid. */
        fun parseSettings(settingsJson: String?): JsonObject? {
            if (settingsJson == null || settingsJson.isBlank()) return null
            return try {
                JsonParser.parseString(settingsJson).asJsonObject
            } catch (ignored: Exception) {
                null
            }
        }

        fun metadata(text: Component, settings: JsonObject?): List<EntityData<*>> {
            val metadata = ArrayList<EntityData<*>>()
            metadata.add(EntityData(Meta.TEXT.index, EntityDataTypes.ADV_COMPONENT, text))

            // Billboard — default: VERTICAL; overridden by settings
            var billboard = Billboard.VERTICAL.value
            if (settings != null && settings.has("billboard")) {
                billboard = when (settings.get("billboard").asString) {
                    "fixed" -> Billboard.FIXED.value
                    "horizontal" -> Billboard.HORIZONTAL.value
                    "center" -> Billboard.CENTER.value
                    else -> Billboard.VERTICAL.value
                }
            }
            metadata.add(EntityData(Meta.BILLBOARD.index, EntityDataTypes.BYTE, billboard))
            if (settings == null) return metadata

            // Style flags: shadow (bit 0), see_through (bit 1), default_background (bit 2), alignment (bits 3-4)
            var styleFlags = 0
            if (settings.has("shadow") && settings.get("shadow").asBoolean) styleFlags = styleFlags or 0x01
            if (settings.has("see_through") && settings.get("see_through").asBoolean) styleFlags = styleFlags or 0x02
            if (settings.has("default_background") && settings.get("default_background").asBoolean) styleFlags = styleFlags or 0x04
            if (settings.has("alignment")) {
                val alignBits = when (settings.get("alignment").asString) {
                    "left" -> 1
                    "right" -> 2
                    else -> 0 // center
                }
                styleFlags = styleFlags or (alignBits shl 3)
            }
            // Always sent, also 0: the live update after an edit in the portal reuses the entity, so
            // a flag turned off (see-through, shadow …) stayed on in game when nothing was sent.
            metadata.add(EntityData(Meta.STYLE_FLAGS.index, EntityDataTypes.BYTE, styleFlags.toByte()))

            if (settings.has("line_width")) metadata.add(EntityData(Meta.LINE_WIDTH.index, EntityDataTypes.INT, settings.get("line_width").asInt))
            if (settings.has("background")) metadata.add(EntityData(Meta.BACKGROUND.index, EntityDataTypes.INT, settings.get("background").asInt))
            if (settings.has("text_opacity")) metadata.add(EntityData(Meta.TEXT_OPACITY.index, EntityDataTypes.BYTE, settings.get("text_opacity").asByte))
            if (settings.has("shadow_radius")) metadata.add(EntityData(Meta.SHADOW_RADIUS.index, EntityDataTypes.FLOAT, settings.get("shadow_radius").asFloat))
            if (settings.has("shadow_strength")) metadata.add(EntityData(Meta.SHADOW_STRENGTH.index, EntityDataTypes.FLOAT, settings.get("shadow_strength").asFloat))
            if (settings.has("width")) metadata.add(EntityData(Meta.WIDTH.index, EntityDataTypes.FLOAT, settings.get("width").asFloat))
            if (settings.has("height")) metadata.add(EntityData(Meta.HEIGHT.index, EntityDataTypes.FLOAT, settings.get("height").asFloat))
            if (settings.has("glow_color_override")) metadata.add(EntityData(Meta.GLOW_COLOR.index, EntityDataTypes.INT, settings.get("glow_color_override").asInt))
            if (settings.has("view_range")) metadata.add(EntityData(Meta.VIEW_RANGE.index, EntityDataTypes.FLOAT, settings.get("view_range").asFloat))
            if (settings.has("interpolation_duration")) {
                metadata.add(EntityData(Meta.INTERPOLATION_DURATION.index, EntityDataTypes.INT, settings.get("interpolation_duration").asInt))
            }
            if (settings.has("start_interpolation")) {
                metadata.add(EntityData(Meta.INTERPOLATION_DELAY.index, EntityDataTypes.INT, settings.get("start_interpolation").asInt))
            }

            // Brightness override — skipped intentionally.
            // PacketEvents encodes OPTIONAL_INT as boolean+VarInt, but MC protocol expects
            // the compact OptVarInt format (value+1). Sending it corrupts the packet stream
            // and causes the client to disconnect with a network protocol error.

            if (settings.has("transformation")) {
                val transform = settings.getAsJsonObject("transformation")
                if (transform.has("translation")) {
                    val arr = transform.getAsJsonArray("translation")
                    metadata.add(EntityData(Meta.TRANSLATION.index, EntityDataTypes.VECTOR3F,
                        Vector3f(arr.get(0).asFloat, arr.get(1).asFloat, arr.get(2).asFloat)))
                }
                if (transform.has("scale")) {
                    val arr = transform.getAsJsonArray("scale")
                    metadata.add(EntityData(Meta.SCALE.index, EntityDataTypes.VECTOR3F,
                        Vector3f(arr.get(0).asFloat, arr.get(1).asFloat, arr.get(2).asFloat)))
                }
                if (transform.has("left_rotation")) {
                    val arr = transform.getAsJsonArray("left_rotation")
                    metadata.add(EntityData(Meta.LEFT_ROTATION.index, EntityDataTypes.QUATERNION,
                        Quaternion4f(arr.get(0).asFloat, arr.get(1).asFloat, arr.get(2).asFloat, arr.get(3).asFloat)))
                }
                if (transform.has("right_rotation")) {
                    val arr = transform.getAsJsonArray("right_rotation")
                    metadata.add(EntityData(Meta.RIGHT_ROTATION.index, EntityDataTypes.QUATERNION,
                        Quaternion4f(arr.get(0).asFloat, arr.get(1).asFloat, arr.get(2).asFloat, arr.get(3).asFloat)))
                }
            }
            return metadata
        }
    }
}
