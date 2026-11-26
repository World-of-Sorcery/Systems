package me.hektortm.wossystems.systems.guis

import com.google.gson.JsonArray
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import me.hektortm.wosCore.api.WosApi
import me.hektortm.wossystems.condition.Condition
import me.hektortm.wossystems.condition.ConditionDAO
import me.hektortm.wossystems.content.ApiSource
import me.hektortm.wossystems.content.ContentRegistry
import me.hektortm.wossystems.content.ContentStore
import me.hektortm.wossystems.content.Json
import me.hektortm.wossystems.systems.guis.model.BackgroundRule
import me.hektortm.wossystems.systems.guis.model.CheckType
import me.hektortm.wossystems.systems.guis.model.GUI
import me.hektortm.wossystems.systems.guis.model.GUICheck
import me.hektortm.wossystems.systems.guis.model.GUIItemBehaviour
import me.hektortm.wossystems.systems.guis.model.GUIPage
import me.hektortm.wossystems.systems.guis.model.GUISlot
import me.hektortm.wossystems.systems.guis.model.GUISlotConfig
import org.bukkit.Material
import org.bukkit.enchantments.Enchantment
import org.bukkit.inventory.ItemFlag
import org.bukkit.inventory.ItemStack
import java.util.Locale
import java.util.logging.Logger

/**
 * GUI definitions (`/v1/content/guis/{id}`). One API call returns the whole
 * GUI — pages, slots, slot configs and their conditions — which is assembled into
 * the [GUI] model once and cached.
 */
class GUIDAO(registry: ContentRegistry, api: WosApi, private val conditionDAO: ConditionDAO, private val log: Logger) {
    private val store: ContentStore<GUI> = registry.register(ContentStore("guis", "GUI",
        ApiSource.tree(api, "/v1/content/guis", { map(it) }, log)))

    /** The GUI, or `null` if it does not exist. */
    fun getGUIbyId(id: String?): GUI? = store.get(id)

    // ── tree → model ────────────────────────────────────────────────────────

    private fun map(tree: JsonObject): GUI {
        val g = Json.`object`(tree, "gui")
        val guiId = Json.str(g, "id")

        conditionDAO.replaceChildren(setOf("guislot", "guibg"), guiId!!, Json.array(tree, "conditions"))

        // conditions keyed by "<gui>:<page>:<slot>:<config>"
        val conditions = HashMap<String?, MutableList<Condition>>()
        for (el in Json.array(tree, "conditions")) {
            val c = el.asJsonObject
            conditions.computeIfAbsent(Json.str(c, "type_id")) { ArrayList() }
                .add(Condition(Json.str(c, "condition_key"), Json.str(c, "value"), Json.str(c, "parameter")))
        }

        // configs grouped by (page, slot)
        val configs = HashMap<String, MutableList<GUISlotConfig>>()
        for (el in Json.array(tree, "configs")) {
            val c = el.asJsonObject
            val page = Json.integer(c, "page_id", 0)
            val slot = Json.integer(c, "slot_id", 0)
            val configId = Json.str(c, "config_id")
            val material = Json.str(c, "material")
            val displayName = Json.str(c, "display_name")
            val lore = Json.str(c, "lore") // JSON array text; GUIManager.parseLore reads it
            val enchanted = Json.bool(c, "enchanted", false)
            val conds: List<Condition> = conditions["$guiId:$page:$slot:$configId"] ?: listOf()

            configs.computeIfAbsent("$page:$slot") { ArrayList() }.add(GUISlotConfig(
                guiId, page, slot, configId,
                Json.str(c, "matchtype"),
                Json.integer(c, "amount", 1),
                Json.bool(c, "visible", true),
                material, displayName, lore,
                Json.str(c, "model"),
                Json.str(c, "color"),
                Json.str(c, "tooltip"),
                enchanted,
                buildItemStack(material, displayName, Json.strings(c, "lore"), enchanted),
                Json.strings(c, "global_actions"),
                Json.strings(c, "right_actions"),
                Json.strings(c, "left_actions"),
                Json.bool(c, "confirm", false),
                Json.str(c, "sound"),
                buildChecks(guiId, Json.array(c, "checks")),
                conds,
                behaviour(c)))
        }

        val slots = HashMap<Int, MutableList<GUISlot>>()
        for (el in Json.array(tree, "slots")) {
            val s = el.asJsonObject
            val page = Json.integer(s, "page_id", 0)
            val slot = Json.integer(s, "slot_id", 0)
            slots.computeIfAbsent(page) { ArrayList() }.add(GUISlot(
                guiId, page, slot, Json.bool(s, "active", true),
                configs["$page:$slot"] ?: ArrayList()))
        }

        val pages = ArrayList<GUIPage>()
        for (el in Json.array(tree, "pages")) {
            val page = Json.integer(el.asJsonObject, "page_id", 0)
            pages.add(GUIPage(guiId, page, slots[page] ?: ArrayList()))
        }

        return GUI(guiId,
            Json.integer(g, "size", 1),
            Json.str(g, "title"),
            Json.str(g, "type"),
            pages,
            Json.strings(g, "open_actions"),
            Json.strings(g, "close_actions"),
            Json.strings(g, "cooldown_actions"),
            Json.str(g, "post_use", "stay"),
            Json.str(g, "post_use_target"),
            // Absent (an API that doesn't know it yet): the page turn. Empty: none.
            Json.str(g, "page_sound", GuiRules.PAGE_TURN_SOUND),
            blankToNull(Json.str(g, "background")),
            backgroundRules(guiId, Json.array(g, "background_rules"), conditions))
    }

    private fun buildChecks(guiId: String?, arr: JsonArray): List<GUICheck> {
        val checks = ArrayList<GUICheck>()
        for (el in arr) {
            try {
                val obj = if (el.isJsonObject) el.asJsonObject else JsonParser.parseString(el.asString).asJsonObject
                val type = CheckType.valueOf(obj.get("type").asString.uppercase(Locale.ROOT))
                val id = if (obj.has("id") && !obj.get("id").isJsonNull) obj.get("id").asString else null
                checks.add(GUICheck(type, id, obj.get("amount").asInt))
            } catch (e: Exception) {
                log.warning("GUIDAO: " + guiId + ": skipped invalid check " + el + " — " + e.message)
            }
        }
        return checks
    }

    companion object {
        /** The background rules of a GUI, each with its `guibg` conditions ("<gui>:<rule id>"). */
        private fun backgroundRules(guiId: String?, arr: JsonArray, conditions: Map<String?, List<Condition>>): List<BackgroundRule> {
            val rules = ArrayList<BackgroundRule>()
            for (el in arr) {
                if (!el.isJsonObject) continue
                val r = el.asJsonObject
                val glyph = blankToNull(Json.str(r, "background")) ?: continue
                val id = Json.integer(r, "id", 0)
                rules.add(BackgroundRule(id, glyph, Json.str(r, "matchtype", "all"), conditions["$guiId:$id"] ?: listOf()))
            }
            return rules
        }

        /** A config's cost, cooldown, trade, extra click types and post-use (defaults when absent). */
        @JvmStatic
        fun behaviour(c: JsonObject): GUIItemBehaviour = GUIItemBehaviour(
            blankToNull(Json.str(c, "head_texture")),
            blankToNull(Json.str(c, "citem_id")),
            Json.bool(c, "citem_name", true),
            Json.str(c, "citem_lore", "citem"),
            blankToNull(Json.str(c, "cost_currency")),
            Json.integer(c, "cost_amount", 0),
            Json.bool(c, "show_cost", false),
            blankToNull(Json.str(c, "cooldown_id")),
            Json.strings(c, "cooldown_actions"),
            Json.strings(c, "shift_left_actions"),
            Json.strings(c, "shift_right_actions"),
            Json.strings(c, "drop_actions"),
            trade(Json.`object`(c, "trade")),
            Json.bool(c, "clickable", true),
            Json.str(c, "post_use", "default"),
            blankToNull(Json.str(c, "post_use_target")))

        @JvmStatic
        fun trade(t: JsonObject): GUIItemBehaviour.Trade = GUIItemBehaviour.Trade(
            tradeEntries(Json.array(t, "take")), tradeEntries(Json.array(t, "give")),
            Json.bool(t, "show", false), Json.bool(t, "show_give", false))

        private fun tradeEntries(arr: JsonArray): List<GUIItemBehaviour.Entry> {
            val out = ArrayList<GUIItemBehaviour.Entry>()
            for (el in arr) {
                if (!el.isJsonObject) continue
                val e = el.asJsonObject
                val type = Json.str(e, "type")
                val id = Json.str(e, "id")
                val amount = Json.integer(e, "amount", 0)
                if (type != null && id != null && id.isNotBlank() && amount > 0) out.add(GUIItemBehaviour.Entry(type, id, amount))
            }
            return out
        }

        private fun blankToNull(s: String?): String? = if (s == null || s.isBlank()) null else s

        @Suppress("DEPRECATION") // setDisplayName / setLore, as before
        private fun buildItemStack(materialName: String?, displayName: String?, lore: List<String>, enchanted: Boolean): ItemStack {
            val material = (if (materialName != null) Material.getMaterial(materialName.uppercase(Locale.ROOT)) else null) ?: Material.PAPER

            val item = ItemStack(material)
            val meta = item.itemMeta ?: return item

            if (displayName != null && displayName.isNotEmpty()) meta.setDisplayName(displayName)
            if (lore.isNotEmpty()) meta.lore = lore
            if (enchanted) {
                meta.addItemFlags(ItemFlag.HIDE_ENCHANTS)
                meta.addEnchant(Enchantment.UNBREAKING, 1, true)
            }
            item.itemMeta = meta
            return item
        }
    }
}
