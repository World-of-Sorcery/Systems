package me.hektortm.wossystems.systems.citems

import com.google.gson.JsonArray
import com.google.gson.JsonElement
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import net.kyori.adventure.text.Component
import net.kyori.adventure.text.minimessage.MiniMessage
import org.bukkit.Bukkit
import org.bukkit.Color
import org.bukkit.DyeColor
import org.bukkit.Material
import org.bukkit.NamespacedKey
import org.bukkit.Registry
import org.bukkit.attribute.AttributeModifier
import org.bukkit.block.banner.Pattern
import org.bukkit.inventory.EquipmentSlotGroup
import org.bukkit.inventory.ItemFlag
import org.bukkit.inventory.ItemRarity
import org.bukkit.inventory.ItemStack
import org.bukkit.inventory.meta.ArmorMeta
import org.bukkit.inventory.meta.BannerMeta
import org.bukkit.inventory.meta.BookMeta
import org.bukkit.inventory.meta.Damageable
import org.bukkit.inventory.meta.EnchantmentStorageMeta
import org.bukkit.inventory.meta.ItemMeta
import org.bukkit.inventory.meta.MapMeta
import org.bukkit.inventory.meta.Repairable
import org.bukkit.inventory.meta.SkullMeta
import org.bukkit.inventory.meta.trim.ArmorTrim
import org.bukkit.persistence.PersistentDataType
import java.net.URI
import java.nio.charset.StandardCharsets
import java.util.Locale
import java.util.UUID

/**
 * Converts a CitemWebData JSON object into a Bukkit ItemStack.
 * Targets Paper 1.21.x
 */
@Suppress("DEPRECATION", "UnstableApiUsage") // the ItemMeta setters and registries, as before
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

    // ── Entry points ──────────────────────────────────────────────────────────

    @JvmStatic
    fun build(id: String?, rawJson: String): ItemStack = build(id, JsonParser.parseString(rawJson).asJsonObject)

    @JvmStatic
    fun build(id: String?, data: JsonObject): ItemStack {
        // ── Material ─────────────────────────────────────────────────────────
        val matName = getString(data, "material", "PAPER")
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

        // ── Font ─────────────────────────────────────────────────────────────
        // The name and lore are stored as typed; the custom font is applied here.
        val font = getBoolean(data, "custom_font", false)
        if (font) {
            meta.persistentDataContainer.set(KEY_CUSTOM_FONT, PersistentDataType.BOOLEAN, true)
        }

        // ── Display name ─────────────────────────────────────────────────────
        if (data.has("display_name") && !data.get("display_name").isJsonNull) {
            val name = data.get("display_name").asString
            meta.displayName(text(name, font))
            // Kept as typed so its placeholders can be filled in per player
            if (name.indexOf('{') >= 0) {
                meta.persistentDataContainer.set(KEY_NAME_TEMPLATE, PersistentDataType.STRING, name)
            }
        }

        // ── Lore ─────────────────────────────────────────────────────────────
        // Prefer lore_pages; fall back to lore array
        val loreLines = ArrayList<String>()
        var pages = JsonArray()
        if (data.has("lore_pages") && data.get("lore_pages").isJsonArray) {
            pages = data.getAsJsonArray("lore_pages")
            // Show only page 0 initially
            if (pages.size() > 0 && pages.get(0).isJsonArray) {
                for (line in pages.get(0).asJsonArray) {
                    loreLines.add(line.asString)
                }
            }
        } else if (data.has("lore") && data.get("lore").isJsonArray) {
            val page = data.getAsJsonArray("lore")
            for (line in page) {
                loreLines.add(line.asString)
            }
            pages.add(page)
        }
        // Store all pages in PDC: for F-key cycling, and for lore with placeholders
        if (pages.size() > 1 || pages.toString().indexOf('{') >= 0) {
            meta.persistentDataContainer.set(KEY_LORE_PAGES, PersistentDataType.STRING, pages.toString())
            meta.persistentDataContainer.set(KEY_LORE_PAGE, PersistentDataType.INTEGER, 0)
        }

        meta.persistentDataContainer.set(Keys.ID.get(), PersistentDataType.STRING, id!!)

        // An item that was only created (never saved from its editor) has no update id yet.
        meta.persistentDataContainer.set(Keys.UUUID.get(), PersistentDataType.STRING, getString(data, "update_uuid", "").trim { it <= ' ' })
        // Magic: the wand flag and the magic component, kept on the item for the engine.
        if (CitemRules.isWand(data)) meta.persistentDataContainer.set(Keys.WAND.get(), PersistentDataType.BOOLEAN, true)
        val magic = CitemRules.magicComponent(data)
        if (magic != null) meta.persistentDataContainer.set(Keys.MAGIC.get(), PersistentDataType.STRING, magic)

        if (data.has("flags") && data.get("flags").isJsonObject) {
            val flags = data.getAsJsonObject("flags")
            val placeableVal = if (flags.has("placeable") && !flags.get("placeable").isJsonNull) {
                CitemRules.placeable(flags.get("placeable").asString)
            } else {
                CitemRules.PLACE_NONE
            }
            meta.persistentDataContainer.set(Keys.PLACEABLE.get(), PersistentDataType.INTEGER, placeableVal)

            if (getBoolean(flags, "unstashable", false)) {
                meta.persistentDataContainer.set(Keys.UNSTASHABLE.get(), PersistentDataType.BOOLEAN, true)
            }

            if (getBoolean(flags, "unplaceable", false)) {
                meta.persistentDataContainer.set(Keys.UNPLACEABLE.get(), PersistentDataType.BOOLEAN, true)
            }

            if (getBoolean(flags, "unwearable", false)) {
                meta.persistentDataContainer.set(Keys.UNWEARABLE.get(), PersistentDataType.BOOLEAN, true)
            }

            if (flags.has("undroppable") && !flags.get("undroppable").isJsonNull) {
                val undroppable = flags.get("undroppable").asBoolean
                meta.persistentDataContainer.set(Keys.UNDROPPABLE.get(), PersistentDataType.BOOLEAN, undroppable)
            }

            if (flags.has("unusable") && !flags.get("unusable").isJsonNull) {
                val unusable = flags.get("unusable").asBoolean
                meta.persistentDataContainer.set(Keys.UNUSABLE.get(), PersistentDataType.BOOLEAN, unusable)
            }
        }

        if (loreLines.isNotEmpty()) {
            val loreComponents = ArrayList<Component>()
            for (line in loreLines) {
                loreComponents.add(text(line, font))
            }
            meta.lore(loreComponents)
        }

        // ── Enchanted glow (no real enchantments — just visual shimmer) ──────
        if (getBoolean(data, "enchanted", false)) {
            meta.setEnchantmentGlintOverride(true)
        }

        // ── Custom model / item model ─────────────────────────────────────────
        // Paper 1.21.4+: meta.setItemModel(NamespacedKey)
        // Fall back to legacy CustomModelData int if the value looks numeric
        if (data.has("model") && !data.get("model").isJsonNull) {
            val modelStr = data.get("model").asString.trim { it <= ' ' }
            if (modelStr.isNotEmpty()) {
                val ns = if (modelStr.contains(":")) modelStr else "$NS:$modelStr"
                meta.itemModel = NamespacedKey.fromString(ns)
            }
        }

        // ── Skull texture ─────────────────────────────────────────────────────
        if (data.has("skull_texture") && !data.get("skull_texture").isJsonNull && meta is SkullMeta) {
            applySkullTexture(meta, data.get("skull_texture").asString)
        }

        // ── Custom tooltip style ─────────────────────────────────────────────
        // "ns:name" as written, a bare name is ours (wos); the pack holds its
        // sprites as <ns>:tooltip/<name>_background and _frame.
        val tooltip = CitemRules.tooltipStyle(data)
        if (tooltip != null) {
            meta.tooltipStyle = NamespacedKey(tooltip.namespace(), tooltip.path())
        } else if (data.has("tooltip") && data.get("tooltip").isJsonPrimitive &&
            data.get("tooltip").asString.isNotBlank()
        ) {
            Bukkit.getLogger().warning("[CitemBuilder] " + id + ": invalid tooltip style '" +
                data.get("tooltip").asString + "', ignored")
        }

        // ── Click interactions ────────────────────────────────────────────────
        if (data.has("action-left") && !data.get("action-left").isJsonNull) {
            meta.persistentDataContainer.set(Keys.LEFT_ACTION.get(), PersistentDataType.STRING, data.get("action-left").asString)
        }
        if (data.has("action-right") && !data.get("action-right").isJsonNull) {
            meta.persistentDataContainer.set(Keys.RIGHT_ACTION.get(), PersistentDataType.STRING, data.get("action-right").asString)
        }
        if (data.has("action-placed") && !data.get("action-placed").isJsonNull) {
            meta.persistentDataContainer.set(Keys.PLACED_ACTION.get(), PersistentDataType.STRING, data.get("action-placed").asString)
        }

        // ── Attributes ────────────────────────────────────────────────────────
        if (data.has("attributes") && data.get("attributes").isJsonArray) {
            applyAttributes(meta, data.getAsJsonArray("attributes"))
        }

        // ── Components ───────────────────────────────────────────────────────
        if (data.has("components") && data.get("components").isJsonObject) {
            applyComponents(meta, data.getAsJsonObject("components"))
        }

        item.itemMeta = meta
        return item
    }

    // ── Components ────────────────────────────────────────────────────────────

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

    /** The components applied through ItemMeta ([CitemComponents.TYPED]). */
    private fun applyComponents(meta: ItemMeta, components: JsonObject) {
        for ((key, value) in components.entrySet()) {
            val id = CitemComponents.namespaced(key.trim { it <= ' ' })
            val v: JsonElement = value

            when (id) {
                // ── Display ───────────────────────────────────────────────────
                "minecraft:rarity" -> {
                    try {
                        meta.setRarity(ItemRarity.valueOf(v.asString.uppercase(Locale.ROOT)))
                    } catch (ignored: IllegalArgumentException) {
                    }
                }
                "minecraft:enchantment_glint_override" ->
                    meta.setEnchantmentGlintOverride(v.isJsonPrimitive && v.asString != "false")
                // TODO: Components?
                "minecraft:hide_tooltip" ->
                    meta.isHideTooltip = true
                "minecraft:hide_additional_tooltip" ->
                    // The dye line ("Dyed" / "Color: #000000") is not part of the additional tooltip
                    meta.addItemFlags(ItemFlag.HIDE_ADDITIONAL_TOOLTIP, ItemFlag.HIDE_DYE)
                "minecraft:item_name" -> {
                    // item_name stores a raw text component JSON string
                    val nameStr = v.asString
                    meta.itemName(parseText(nameStr))
                }
                // ── Durability ────────────────────────────────────────────────
                "minecraft:damage" -> {
                    if (meta is Damageable) meta.damage = v.asInt
                }
                "minecraft:max_damage" -> {
                    if (meta is Damageable) meta.setMaxDamage(v.asInt)
                }
                "minecraft:unbreakable" -> {
                    meta.isUnbreakable = true
                    // hide tooltip if show_in_tooltip is false
                    if (v.isJsonObject) {
                        val show = getBooleanFromObj(v.asJsonObject, "show_in_tooltip", true)
                        if (!show) meta.addItemFlags(ItemFlag.HIDE_UNBREAKABLE)
                    }
                }
                "minecraft:repair_cost" -> {
                    if (meta is Repairable) meta.repairCost = v.asInt
                }

                // ── Stack & Use ───────────────────────────────────────────────
                "minecraft:max_stack_size" ->
                    meta.setMaxStackSize(v.asInt)

                // ── Enchantments ──────────────────────────────────────────────
                "minecraft:enchantments" -> {
                    if (v.isJsonObject) applyEnchantments(meta, v.asJsonObject, false)
                }
                "minecraft:stored_enchantments" -> {
                    if (v.isJsonObject && meta is EnchantmentStorageMeta) {
                        applyStoredEnchantments(meta, v.asJsonObject)
                    }
                }

                // ── Food ──────────────────────────────────────────────────────
                "minecraft:food" -> {
                    if (v.isJsonObject) applyFood(meta, v.asJsonObject)
                }

                // ── Trim ──────────────────────────────────────────────────────
                "minecraft:trim" -> {
                    if (v.isJsonObject && meta is ArmorMeta) {
                        applyTrim(meta, v.asJsonObject)
                    }
                }

                // ── Banner / Shield ───────────────────────────────────────────
                "minecraft:banner_patterns" -> {
                    if (v.isJsonArray && meta is BannerMeta) {
                        applyBannerPatterns(meta, v.asJsonArray)
                    }
                }

                // ── Map ───────────────────────────────────────────────────────
                "minecraft:map_color" -> {
                    if (meta is MapMeta) {
                        meta.color = Color.fromRGB(v.asInt)
                    }
                }
                "minecraft:map_id" -> {
                    if (meta is MapMeta) meta.mapId = v.asInt
                }

                // ── Written book ──────────────────────────────────────────────
                "minecraft:written_book_content" -> {
                    if (v.isJsonObject && meta is BookMeta) {
                        applyBook(meta, v.asJsonObject)
                    }
                }

                // ── Misc ──────────────────────────────────────────────────────
                "minecraft:fire_resistant" ->
                    meta.isFireResistant = true

                // Every other component was applied by the item parser (see base()).
                else -> {}
            }
        }
    }

    // ── Sub-appliers ──────────────────────────────────────────────────────────

    private fun applyAttributes(meta: ItemMeta, attrs: JsonArray) {
        for (el in attrs) {
            if (!el.isJsonObject) continue
            val a = el.asJsonObject

            val attrId = getString(a, "attribute", "")
            val slotStr = getString(a, "slot", "any")
            val amount = if (a.has("amount")) a.get("amount").asDouble else 0.0
            val opStr = getString(a, "operation", "add_value")
            val modId = getString(a, "id", attrId + "_modifier")

            val attribute = Registry.ATTRIBUTE.get(NamespacedKey.fromString(attrId)!!) ?: continue

            val op = when (opStr) {
                "add_multiplied_base" -> AttributeModifier.Operation.ADD_SCALAR
                "add_multiplied_total" -> AttributeModifier.Operation.MULTIPLY_SCALAR_1
                else -> AttributeModifier.Operation.ADD_NUMBER
            }

            val slot = when (slotStr) {
                "mainhand" -> EquipmentSlotGroup.MAINHAND
                "offhand" -> EquipmentSlotGroup.OFFHAND
                "head" -> EquipmentSlotGroup.HEAD
                "chest" -> EquipmentSlotGroup.CHEST
                "legs" -> EquipmentSlotGroup.LEGS
                "feet" -> EquipmentSlotGroup.FEET
                "body" -> EquipmentSlotGroup.BODY
                else -> EquipmentSlotGroup.ANY
            }

            val modKey = NamespacedKey.fromString(if (modId.contains(":")) modId else "$NS:$modId")!!
            meta.addAttributeModifier(attribute, AttributeModifier(modKey, amount, op, slot))
        }
    }

    @Suppress("UNUSED_PARAMETER") // ignoreLevelRestriction: as before
    private fun applyEnchantments(meta: ItemMeta, enchants: JsonObject, ignoreLevelRestriction: Boolean) {
        for ((key, value) in enchants.entrySet()) {
            val ench = Registry.ENCHANTMENT.get(NamespacedKey.fromString(key)!!)
            if (ench != null) meta.addEnchant(ench, value.asInt, true)
        }
    }

    private fun applyStoredEnchantments(meta: EnchantmentStorageMeta, enchants: JsonObject) {
        for ((key, value) in enchants.entrySet()) {
            val ench = Registry.ENCHANTMENT.get(NamespacedKey.fromString(key)!!)
            if (ench != null) meta.addStoredEnchant(ench, value.asInt, true)
        }
    }

    private fun applyFood(meta: ItemMeta, food: JsonObject) {
        val f = meta.food
        f.nutrition = getInt(food, "nutrition", 4)
        f.saturation = getFloat(food, "saturation", 2.4f)
        f.setCanAlwaysEat(getBoolean(food, "can_always_eat", false))
        meta.setFood(f)
    }

    private fun applyTrim(am: ArmorMeta, trim: JsonObject) {
        val mat = Registry.TRIM_MATERIAL.get(NamespacedKey.fromString(getString(trim, "material", "minecraft:iron"))!!)
        val pat = Registry.TRIM_PATTERN.get(NamespacedKey.fromString(getString(trim, "pattern", "minecraft:sentry"))!!)
        if (mat != null && pat != null) am.trim = ArmorTrim(mat, pat)
    }

    private fun applyBannerPatterns(bm: BannerMeta, layers: JsonArray) {
        for (el in layers) {
            if (!el.isJsonObject) continue
            val layer = el.asJsonObject
            val pt = Registry.BANNER_PATTERN.get(NamespacedKey.fromString(getString(layer, "pattern", "minecraft:base"))!!)
            val color = try {
                DyeColor.valueOf(getString(layer, "color", "white").uppercase(Locale.ROOT))
            } catch (e: IllegalArgumentException) {
                DyeColor.WHITE
            }
            if (pt != null) bm.addPattern(Pattern(color, pt))
        }
    }

    private fun applyBook(bm: BookMeta, book: JsonObject) {
        if (book.has("title")) bm.title = book.get("title").asString
        if (book.has("author")) bm.author = book.get("author").asString
        if (book.has("pages") && book.get("pages").isJsonArray) {
            val pages = ArrayList<Component>()
            for (p in book.getAsJsonArray("pages")) {
                pages.add(parseText(p.asString))
            }
            bm.pages(pages)
        }
        // generation: 0 original, 1 copy of original, 2 copy of copy, 3 tattered
        val generations = BookMeta.Generation.entries
        val generation = getInt(book, "generation", 0)
        bm.generation = if (generation >= 0 && generation < generations.size) generations[generation] else BookMeta.Generation.ORIGINAL
    }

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

    // ── Text parsing ──────────────────────────────────────────────────────────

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
                val code = Character.toLowerCase(raw[i + 1])
                val mm = LEGACY_TO_MM[code]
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

    // ── Helpers ───────────────────────────────────────────────────────────────

    @Suppress("unused") // as before
    private fun parseColor(s: String?): Color {
        if (s == null || s.isBlank()) return Color.WHITE
        return try {
            if (s.startsWith("#")) Color.fromRGB(s.substring(1).toInt(16)) else Color.fromRGB(s.toInt()) // decimal
        } catch (e: NumberFormatException) {
            Color.WHITE
        }
    }

    private fun getString(o: JsonObject, key: String, def: String): String =
        if (o.has(key) && !o.get(key).isJsonNull) o.get(key).asString else def

    private fun getInt(o: JsonObject, key: String, def: Int): Int =
        if (o.has(key) && o.get(key).isJsonPrimitive) o.get(key).asInt else def

    private fun getFloat(o: JsonObject, key: String, def: Float): Float =
        if (o.has(key) && o.get(key).isJsonPrimitive) o.get(key).asFloat else def

    private fun getBoolean(o: JsonObject, key: String, def: Boolean): Boolean =
        if (o.has(key) && o.get(key).isJsonPrimitive) o.get(key).asBoolean else def

    private fun getBooleanFromObj(o: JsonObject, key: String, def: Boolean): Boolean = getBoolean(o, key, def)
}
