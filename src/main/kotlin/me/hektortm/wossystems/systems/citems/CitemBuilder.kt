package me.hektortm.wossystems.systems.citems

import com.google.gson.JsonObject
import com.google.gson.JsonParser
import org.bukkit.Bukkit
import org.bukkit.Material
import org.bukkit.NamespacedKey
import org.bukkit.inventory.ItemStack
import org.bukkit.inventory.meta.ItemMeta
import org.bukkit.inventory.meta.SkullMeta
import org.bukkit.persistence.PersistentDataType
import java.net.URI
import java.nio.charset.StandardCharsets
import java.util.UUID

/**
 * Builds a custom item from its data (the portal's JSON) into a Bukkit ItemStack (Paper 1.21.x).
 *
 * The parts: the material and the parser-applied components ([base], [CitemComponents]),
 * the name and lore ([CitemText]), the tags ([CitemTags]), the look (glint, model, skull,
 * tooltip style; here) and the components set through `ItemMeta` ([CitemMeta]).
 */
object CitemBuilder {

    private const val NS = "wos"

    @JvmField
    val KEY_LORE_PAGES = NamespacedKey(NS, "lore_pages")

    @JvmField
    val KEY_LORE_PAGE = NamespacedKey(NS, "lore_page")

    /** The display name as typed, on items whose name has placeholders. */
    @JvmField
    val KEY_NAME_TEMPLATE = NamespacedKey(NS, "name_template")

    /** Set on items whose name and lore use the custom font. */
    @JvmField
    val KEY_CUSTOM_FONT = NamespacedKey(NS, "custom_font")

    @JvmStatic
    fun build(id: String?, rawJson: String): ItemStack = build(id, JsonParser.parseString(rawJson).asJsonObject)

    @JvmStatic
    fun build(id: String?, data: JsonObject): ItemStack {
        val matName = data.stringOr("material", "PAPER")
        var material = Material.matchMaterial(matName)
        if (material == null || material == Material.AIR) {
            Bukkit.getLogger().warning("[CitemBuilder] Unknown material: $matName, falling back to PAPER")
            material = Material.PAPER
        }

        legacyDyeColor(data)

        // Components without ItemMeta code of their own (equippable, glider,
        // use_cooldown, anything newer) are applied by the server's item parser.
        val item = base(id, material, data)
        val meta = item.itemMeta ?: return item

        // The name and lore are stored as typed; the custom font is applied here.
        val font = data.boolOr("custom_font", false)
        if (font) meta.persistentDataContainer.set(KEY_CUSTOM_FONT, PersistentDataType.BOOLEAN, true)

        CitemText.apply(meta, data, font)
        CitemTags.apply(meta, id!!, data)
        applyLook(id, meta, data)

        if (data.has("attributes") && data.get("attributes").isJsonArray) {
            CitemMeta.applyAttributes(meta, data.getAsJsonArray("attributes"))
        }
        if (data.has("components") && data.get("components").isJsonObject) {
            CitemMeta.applyComponents(meta, data.getAsJsonObject("components"))
        }

        item.itemMeta = meta
        return item
    }

    /** The enchanted glow, the item model, a head's skin and the tooltip style. */
    private fun applyLook(id: String, meta: ItemMeta, data: JsonObject) {
        // Enchanted glow (no real enchantments — just visual shimmer)
        if (data.boolOr("enchanted", false)) meta.setEnchantmentGlintOverride(true)

        // Paper 1.21.4+: the item model ("name" is ours, "ns:name" as written)
        if (data.has("model") && !data.get("model").isJsonNull) {
            val modelStr = data.get("model").asString.trim { it <= ' ' }
            if (modelStr.isNotEmpty()) {
                meta.itemModel = NamespacedKey.fromString(if (modelStr.contains(":")) modelStr else "$NS:$modelStr")
            }
        }

        if (data.has("skull_texture") && !data.get("skull_texture").isJsonNull && meta is SkullMeta) {
            applySkullTexture(meta, data.get("skull_texture").asString)
        }

        // "ns:name" as written, a bare name is ours (wos); the pack holds its
        // sprites as <ns>:tooltip/<name>_background and _frame.
        val tooltip = CitemRules.tooltipStyle(data)
        if (tooltip != null) {
            meta.tooltipStyle = NamespacedKey(tooltip.namespace(), tooltip.path())
        } else if (data.has("tooltip") && data.get("tooltip").isJsonPrimitive && data.get("tooltip").asString.isNotBlank()) {
            Bukkit.getLogger().warning("[CitemBuilder] " + id + ": invalid tooltip style '" + data.get("tooltip").asString + "', ignored")
        }
    }

    /**
     * Items saved before the dye color became the dyed_color component hold it
     * as "dye_color": it is applied as that component (unless the item has one).
     */
    private fun legacyDyeColor(data: JsonObject) {
        if (!data.has("dye_color") || !data.get("dye_color").isJsonPrimitive) return
        if (!data.has("components") || !data.get("components").isJsonObject) data.add("components", JsonObject())
        val components = data.getAsJsonObject("components")
        if (!components.has("minecraft:dyed_color") && !components.has("dyed_color")) {
            components.add("minecraft:dyed_color", data.get("dye_color"))
        }
    }

    /**
     * The item with its parser-applied components (see [CitemComponents]).
     * A component the server refuses (a typo, a field of another version) is
     * skipped with a warning; the others still apply.
     */
    private fun base(citemId: String?, material: Material, data: JsonObject): ItemStack {
        if (!material.isItem || !data.has("components") || !data.get("components").isJsonObject) {
            return ItemStack(material)
        }
        val components = CitemComponents.vanilla(data.getAsJsonObject("components"))
        if (components.isEmpty()) return ItemStack(material)

        val itemId = material.key.toString()
        val all = parse(CitemComponents.itemString(itemId, components))
        if (all != null) return all

        // Something in there is invalid: find out which, keep the rest.
        val valid = LinkedHashMap<String, String>()
        for ((key, value) in components) {
            if (parse(CitemComponents.itemString(itemId, mapOf(key to value))) != null) {
                valid[key] = value
            } else {
                Bukkit.getLogger().warning("[CitemBuilder] " + citemId + ": component " + key +
                    " is not valid on this server and was skipped: " + value)
            }
        }
        val rest = if (valid.isEmpty()) null else parse(CitemComponents.itemString(itemId, valid))
        return rest ?: ItemStack(material)
    }

    /** The item for a /give-style string, or null when the server can't parse it. */
    private fun parse(itemString: String): ItemStack? =
        try {
            Bukkit.getItemFactory().createItemStack(itemString)
        } catch (invalid: IllegalArgumentException) {
            null
        }

    @Suppress("DEPRECATION") // setOwnerProfile, as before
    private fun applySkullTexture(meta: SkullMeta, textureUrl: String) {
        try {
            // A random id made every build of the item (a restart, a reload) a different item: heads
            // given before no longer stacked with heads given after.
            val profile = Bukkit.createProfile(UUID.nameUUIDFromBytes(textureUrl.toByteArray(StandardCharsets.UTF_8)), null)
            val textures = profile.textures
            textures.skin = URI.create(textureUrl).toURL()
            profile.setTextures(textures)
            meta.ownerProfile = profile
        } catch (e: Exception) {
            Bukkit.getLogger().warning("[CitemBuilder] Invalid skull texture URL: $textureUrl")
        }
    }
}
