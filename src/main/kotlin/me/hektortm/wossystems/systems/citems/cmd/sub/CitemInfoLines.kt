package me.hektortm.wossystems.systems.citems.cmd.sub

import com.google.gson.JsonObject
import com.google.gson.JsonParser
import me.hektortm.wossystems.systems.citems.CitemRules
import net.kyori.adventure.text.minimessage.MiniMessage
import java.net.URLEncoder
import java.nio.charset.StandardCharsets

/** What `/citem info` read off the held item ([Info] reads it; [CitemInfoLines] lays it out). */
data class CitemInfoFacts(
    val undroppable: Boolean = false,
    val unusable: Boolean = false,
    val unplaceable: Boolean = false,
    val unwearable: Boolean = false,
    val unstashable: Boolean = false,
    val hideFlags: Boolean = false,
    /** [CitemRules.PLACE_NONE], [CitemRules.PLACE_SMALL] or [CitemRules.PLACE_NORMAL]. */
    val placeable: Int = CitemRules.PLACE_NONE,
    val frozen: Boolean = false,
    /** A frozen item's saved placeholder values: token → value. */
    val frozenValues: Map<String, String> = emptyMap(),
    /** The item's values with this copy's number: name → "3 / 5" (or "3" without a max). */
    val values: List<Pair<String, String>> = emptyList(),
    val model: String? = null,
    val tooltipStyle: String? = null,
    val hiddenTooltip: Boolean = false,
    val wand: Boolean = false,
    /** The bound wand's owner (name, or UUID when the name is unknown); null: not bound. */
    val wandOwner: String? = null,
    /** The magic component as kept on the item (JSON), or null. */
    val magic: String? = null,
    /** The data components set on the item beyond its material's defaults, by id. */
    val components: List<String> = emptyList(),
    val leftAction: String? = null,
    val rightAction: String? = null,
    val placedAction: String? = null,
    /** Placed, it is lit at full light ([me.hektortm.wossystems.systems.citems.Keys.BRIGHT]). */
    val bright: Boolean = false,
    /** The portal's address (the one the identifier links to); the action ids link to their interaction there. "": plain ids. */
    val portalUrl: String = "",
)

/**
 * The lines of `/citem info` after the material and identifier (MiniMessage). Values that
 * come from content (actions, saved values, names) are escaped, so a tag in them shows as text.
 */
object CitemInfoLines {
    private val mm = MiniMessage.miniMessage()

    fun lines(f: CitemInfoFacts): List<String> {
        val out = mutableListOf("<gray>Flags:")
        for ((label, on) in listOf(
            "Undroppable" to f.undroppable, "Unusable" to f.unusable, "Unplaceable" to f.unplaceable,
            "Unwearable" to f.unwearable, "Unstashable" to f.unstashable, "Hide Flags" to f.hideFlags,
        )) {
            out += entry(label, yesNo(on))
        }
        out += entry("Placeable", placeable(f.placeable))
        out += entry("Full Bright", yesNo(f.bright))
        out += entry("Frozen", yesNo(f.frozen))
        if (f.frozen) out += frozenValues(f.frozenValues)
        if (f.values.isNotEmpty()) {
            out += "<gray>Values:"
            for ((name, value) in f.values) out += entry(esc(name), esc(value))
        }

        out += "<gray>Model: <white>" + esc(f.model ?: "None")
        out += "<gray>Tooltip Style: <white>" + esc(f.tooltipStyle ?: "None")
        out += "<gray>Hidden Tooltip: <white>" + yesNo(f.hiddenTooltip)

        if (f.wand || f.magic != null) out += magic(f)

        out += "<gray>Components: <white>" + esc(f.components.joinToString(", ").ifEmpty { "None" })

        out += "<gray>Actions:"
        out += entry("Left-Click Action", action(f.leftAction, f.portalUrl))
        out += entry("Right-Click Action", action(f.rightAction, f.portalUrl))
        out += entry("Placed Action", action(f.placedAction, f.portalUrl))
        return out
    }

    /**
     * An action's interaction id; with the portal's address, a link that opens the interaction
     * there (request #14). The id is escaped as text and percent-encoded in the link.
     */
    private fun action(id: String?, portalUrl: String): String {
        if (id == null) return "None"
        if (portalUrl.isBlank()) return esc(id)
        val path = URLEncoder.encode(id, StandardCharsets.UTF_8).replace("+", "%20")
        val url = (portalUrl.trim().trimEnd('/') + "/dashboard/gamedesign/interactions/" + path).replace("'", "%27")
        // Looks like the identifier's link above it.
        return "<click:open_url:'$url'><hover:show_text:'<green>Click to open Interaction'><yellow><underlined>${esc(id)}</underlined></yellow></hover></click>"
    }

    private fun entry(label: String, value: String) = " <gray>- <yellow>$label: <white>$value"

    private fun yesNo(on: Boolean) = if (on) "Yes" else "No"

    private fun esc(text: String) = mm.escapeTags(text)

    private fun placeable(type: Int) = when (type) {
        CitemRules.PLACE_SMALL -> "Yes (small hitbox)"
        CitemRules.PLACE_NORMAL -> "Yes (full-block hitbox)"
        else -> "No"
    }

    private fun frozenValues(values: Map<String, String>): List<String> {
        if (values.isEmpty()) return listOf("   <gray>No values saved yet (saved when a player gets the item)")
        return values.map { (token, value) -> "   <gray>${esc(token)}: <white>${esc(value)}" }
    }

    private fun magic(f: CitemInfoFacts): List<String> {
        val wand = when {
            !f.wand -> "No"
            f.wandOwner != null -> "Yes, bound to " + esc(f.wandOwner)
            else -> "Yes, not bound to a player yet"
        }
        val out = mutableListOf("<gray>Magic:", entry("Wand", wand))
        if (f.magic != null) {
            val o = parse(f.magic)
            out += entry("Slot", esc(o?.let { text(it, "slot") } ?: "any"))
            out += entry("Attributes", if (o == null) "unreadable" else attributes(o))
        }
        return out
    }

    /** The bonuses as MagicAttributes reads them (spec §6.3); zero ones are left out. */
    private fun attributes(o: JsonObject): String {
        val parts = listOfNotNull(
            number(o, "max_mana")?.let { "max mana +$it" },
            number(o, "mana_regen")?.let { "mana regen +$it/s" },
            number(o, "cooldown_reduction")?.let { "cooldowns -$it %" },
            number(o, "spell_damage")?.let { "spell damage +$it %" },
        )
        return parts.joinToString(", ").ifEmpty { "none" }
    }

    private fun parse(json: String): JsonObject? = try {
        JsonParser.parseString(json).takeIf { it.isJsonObject }?.asJsonObject
    } catch (e: RuntimeException) {
        null
    }

    private fun text(o: JsonObject, key: String): String? {
        val e = o.get(key)
        return if (e != null && e.isJsonPrimitive) e.asString else null
    }

    /** A non-zero number as written without a needless ".0" (20, 1.5); null for none or 0. */
    private fun number(o: JsonObject, key: String): String? {
        val e = o.get(key)
        if (e == null || !e.isJsonPrimitive || !e.asJsonPrimitive.isNumber) return null
        val d = e.asDouble
        if (d == 0.0) return null
        return if (d == Math.floor(d) && !d.isInfinite()) d.toLong().toString() else d.toString()
    }
}
