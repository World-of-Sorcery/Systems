package me.hektortm.wossystems.systems.citems

import com.google.gson.JsonArray
import com.google.gson.JsonObject
import org.bukkit.Color
import org.bukkit.DyeColor
import org.bukkit.NamespacedKey
import org.bukkit.Registry
import org.bukkit.attribute.AttributeModifier
import org.bukkit.block.banner.Pattern
import org.bukkit.inventory.EquipmentSlotGroup
import org.bukkit.inventory.ItemFlag
import org.bukkit.inventory.ItemRarity
import org.bukkit.inventory.meta.ArmorMeta
import org.bukkit.inventory.meta.BannerMeta
import org.bukkit.inventory.meta.BookMeta
import org.bukkit.inventory.meta.Damageable
import org.bukkit.inventory.meta.EnchantmentStorageMeta
import org.bukkit.inventory.meta.ItemMeta
import org.bukkit.inventory.meta.MapMeta
import org.bukkit.inventory.meta.Repairable
import org.bukkit.inventory.meta.trim.ArmorTrim
import java.util.Locale

/**
 * The components a custom item gets through `ItemMeta` ([CitemComponents.TYPED]) and its
 * attribute modifiers. Every other component is applied by the server's item parser when the
 * item is made (see [CitemBuilder]).
 */
@Suppress("DEPRECATION") // the ItemMeta setters and registries, as before
internal object CitemMeta {

    private const val NS = "wos"

    /** The components applied through ItemMeta ([CitemComponents.TYPED]). */
    fun applyComponents(meta: ItemMeta, components: JsonObject) {
        for ((key, v) in components.entrySet()) {
            when (CitemComponents.namespaced(key.trim { it <= ' ' })) {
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
                "minecraft:hide_tooltip" -> meta.isHideTooltip = true
                // The dye line ("Dyed" / "Color: #000000") is not part of the additional tooltip
                "minecraft:hide_additional_tooltip" -> meta.addItemFlags(ItemFlag.HIDE_ADDITIONAL_TOOLTIP, ItemFlag.HIDE_DYE)
                // item_name stores a raw text component JSON string
                "minecraft:item_name" -> meta.itemName(CitemText.parseText(v.asString))
                // ── Durability ────────────────────────────────────────────────
                "minecraft:damage" -> if (meta is Damageable) meta.damage = v.asInt
                "minecraft:max_damage" -> if (meta is Damageable) meta.setMaxDamage(v.asInt)
                "minecraft:unbreakable" -> {
                    meta.isUnbreakable = true
                    // hide tooltip if show_in_tooltip is false
                    if (v.isJsonObject && !v.asJsonObject.boolOr("show_in_tooltip", true)) meta.addItemFlags(ItemFlag.HIDE_UNBREAKABLE)
                }
                "minecraft:repair_cost" -> if (meta is Repairable) meta.repairCost = v.asInt
                // ── Stack & Use ───────────────────────────────────────────────
                "minecraft:max_stack_size" -> meta.setMaxStackSize(v.asInt)
                // ── Enchantments ──────────────────────────────────────────────
                "minecraft:enchantments" -> if (v.isJsonObject) applyEnchantments(meta, v.asJsonObject)
                "minecraft:stored_enchantments" ->
                    if (v.isJsonObject && meta is EnchantmentStorageMeta) applyStoredEnchantments(meta, v.asJsonObject)
                // ── Food ──────────────────────────────────────────────────────
                "minecraft:food" -> if (v.isJsonObject) applyFood(meta, v.asJsonObject)
                // ── Trim ──────────────────────────────────────────────────────
                "minecraft:trim" -> if (v.isJsonObject && meta is ArmorMeta) applyTrim(meta, v.asJsonObject)
                // ── Banner / Shield ───────────────────────────────────────────
                "minecraft:banner_patterns" -> if (v.isJsonArray && meta is BannerMeta) applyBannerPatterns(meta, v.asJsonArray)
                // ── Map ───────────────────────────────────────────────────────
                "minecraft:map_color" -> if (meta is MapMeta) meta.color = Color.fromRGB(v.asInt)
                "minecraft:map_id" -> if (meta is MapMeta) meta.mapId = v.asInt
                // ── Written book ──────────────────────────────────────────────
                "minecraft:written_book_content" -> if (v.isJsonObject && meta is BookMeta) applyBook(meta, v.asJsonObject)
                // ── Misc ──────────────────────────────────────────────────────
                "minecraft:fire_resistant" -> meta.isFireResistant = true
                // Every other component was applied by the item parser (see CitemBuilder.base).
                else -> {}
            }
        }
    }

    fun applyAttributes(meta: ItemMeta, attrs: JsonArray) {
        for (el in attrs) {
            if (!el.isJsonObject) continue
            val a = el.asJsonObject

            val attrId = a.stringOr("attribute", "")
            val slotStr = a.stringOr("slot", "any")
            val amount = if (a.has("amount")) a.get("amount").asDouble else 0.0
            val opStr = a.stringOr("operation", "add_value")
            val modId = a.stringOr("id", attrId + "_modifier")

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

    private fun applyEnchantments(meta: ItemMeta, enchants: JsonObject) {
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
        f.nutrition = food.intOr("nutrition", 4)
        f.saturation = food.floatOr("saturation", 2.4f)
        f.setCanAlwaysEat(food.boolOr("can_always_eat", false))
        meta.setFood(f)
    }

    private fun applyTrim(am: ArmorMeta, trim: JsonObject) {
        val mat = Registry.TRIM_MATERIAL.get(NamespacedKey.fromString(trim.stringOr("material", "minecraft:iron"))!!)
        val pat = Registry.TRIM_PATTERN.get(NamespacedKey.fromString(trim.stringOr("pattern", "minecraft:sentry"))!!)
        if (mat != null && pat != null) am.trim = ArmorTrim(mat, pat)
    }

    private fun applyBannerPatterns(bm: BannerMeta, layers: JsonArray) {
        for (el in layers) {
            if (!el.isJsonObject) continue
            val layer = el.asJsonObject
            val pt = Registry.BANNER_PATTERN.get(NamespacedKey.fromString(layer.stringOr("pattern", "minecraft:base"))!!)
            val color = try {
                DyeColor.valueOf(layer.stringOr("color", "white").uppercase(Locale.ROOT))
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
            bm.pages(book.getAsJsonArray("pages").map { CitemText.parseText(it.asString) })
        }
        // generation: 0 original, 1 copy of original, 2 copy of copy, 3 tattered
        val generations = BookMeta.Generation.entries
        val generation = book.intOr("generation", 0)
        bm.generation = if (generation >= 0 && generation < generations.size) generations[generation] else BookMeta.Generation.ORIGINAL
    }
}
