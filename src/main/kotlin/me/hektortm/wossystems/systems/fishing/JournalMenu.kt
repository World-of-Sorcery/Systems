package me.hektortm.wossystems.systems.fishing

import com.google.common.collect.HashMultimap
import me.hektortm.wosCore.Utils
import me.hektortm.wossystems.WoSSystems
import me.hektortm.wossystems.condition.Condition
import me.hektortm.wossystems.condition.WorldConditions
import me.hektortm.wossystems.database.DAOHub
import me.hektortm.wossystems.systems.crecipes.CrecipeRules
import me.hektortm.wossystems.systems.fishing.model.FishingCategory
import me.hektortm.wossystems.systems.fishing.model.FishingItem
import me.hektortm.wossystems.systems.fishing.model.HintKind
import me.hektortm.wossystems.systems.fishing.model.JournalAppearance
import me.hektortm.wossystems.systems.fishing.model.JournalButton
import me.hektortm.wossystems.systems.fishing.model.JournalEntry
import me.hektortm.wossystems.systems.fishing.model.JournalIcon
import me.hektortm.wossystems.text.ColorText
import net.kyori.adventure.text.Component
import net.kyori.adventure.text.format.TextDecoration
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer
import org.bukkit.Bukkit
import org.bukkit.Material
import org.bukkit.entity.Player
import org.bukkit.event.EventHandler
import org.bukkit.event.Listener
import org.bukkit.event.inventory.InventoryClickEvent
import org.bukkit.event.inventory.InventoryDragEvent
import org.bukkit.inventory.Inventory
import org.bukkit.inventory.InventoryHolder
import org.bukkit.inventory.ItemFlag
import org.bukkit.inventory.ItemStack
import org.bukkit.inventory.meta.ItemMeta
import org.bukkit.plugin.java.JavaPlugin
import java.util.logging.Level

/**
 * The fishing journal (`/fishing journal`): a chest configured by [JournalAppearance] in the fishing settings.
 * Nothing in it can be taken: every click is cancelled.
 *
 * Without categories it lists every catch (caught as its item, uncaught as `???`). With categories it shows a
 * navigable hierarchy (categories and nested subcategories), auto-centering sparse category lists, displaying an
 * Angler Summary & breadcrumb header tile, and listing caught catches inside each category.
 */
class JournalMenu(private val hub: DAOHub) : Listener {

    private val plugin: WoSSystems = JavaPlugin.getPlugin(WoSSystems::class.java)

    /** A category tile: caught/total across its whole subtree, plus how many direct subcategories it holds. */
    data class CategorySummary(
        val category: FishingCategory?,
        val caught: Int,
        val total: Int,
        val subcategoryCount: Int = 0,
    )

    /** Discovered/total progress and total fish caught for the Angler Summary tile. */
    data class SummaryStats(val caught: Int, val total: Int, val percent: Int, val totalFishCaught: Int)

    /** One resolved uncaught-fish lore line (`rich` = portal text with colour/hex/placeholders, else lang text). */
    data class HintLine(val text: String, val rich: Boolean)

    /** One clickable tile inside a category page: either a nested subcategory or a caught catch. */
    sealed interface TileEntry {
        data class CategoryTile(val summary: CategorySummary) : TileEntry
        data class CatchTile(val catch: FishingItem) : TileEntry
    }

    /** Saved position on the navigation stack so Back returns to the exact parent category and page. */
    private data class NavFrame(val category: FishingCategory?, val isOther: Boolean, val page: Int)

    private sealed class Holder(val appearance: JournalAppearance, count: Int, page: Int) : InventoryHolder {
        val pageSize: Int = maxOf(1, appearance.contentSlots.size)
        val pageCount: Int = pages(count, pageSize)
        var page: Int = clamp(page, pageCount)
        var slotCategories: Map<Int, CategorySummary> = emptyMap()
        lateinit var inv: Inventory

        override fun getInventory(): Inventory = inv
    }

    private class FlatHolder(appearance: JournalAppearance, val catches: List<FishingItem>, page: Int) :
        Holder(appearance, catches.size, page)

    private class CategoriesHolder(appearance: JournalAppearance, val summaries: List<CategorySummary>, page: Int) :
        Holder(appearance, summaries.size, page)

    private class CategoryHolder(
        appearance: JournalAppearance,
        val category: FishingCategory?,
        val isOther: Boolean,
        val tiles: List<TileEntry>,
        val stack: List<NavFrame>,
        page: Int,
    ) : Holder(appearance, tiles.size, page)

    /** Opens the journal of `p` on page `page` (counted from 0; a page outside the journal gives the nearest). */
    fun open(p: Player, page: Int = 0) {
        val settings = hub.fishingDAO.settings()
        val appearance = settings.journal
        val categories = settings.categories
        val holder = if (categories.isEmpty()) {
            FlatHolder(appearance, sorted(hub.fishingDAO.all()), page)
        } else {
            CategoriesHolder(
                appearance,
                categorySummaries(categories, hub.fishingDAO.all(), hub.fishingJournal.entries(p.uniqueId)),
                page,
            )
        }
        val rawTitle = appearance.title.ifBlank { lang("journal.title") }
        show(p, holder, titleWithGlyph(rawTitle, appearance.background, p))
    }

    /** Opens `category` (or the uncategorized bucket when `isOther` is true) with navigation `stack`. */
    private fun openCategory(
        p: Player,
        category: FishingCategory?,
        isOther: Boolean,
        stack: List<NavFrame>,
        page: Int = 0,
    ) {
        val settings = hub.fishingDAO.settings()
        val appearance = settings.journal
        val categories = settings.categories
        val tiles = nodeTiles(
            categories,
            if (isOther) null else category?.id,
            hub.fishingDAO.all(),
            hub.fishingJournal.entries(p.uniqueId),
            includeUncaught = appearance.showUncaught,
        )
        val holder = CategoryHolder(appearance, category, isOther, tiles, stack, page)
        val template = appearance.categoryTitle.ifBlank { lang("journal.category-title") }
        val rawTitle = put(
            template,
            "%category%",
            categoryName(category),
            "%path%",
            breadcrumbPath(categories, category, isOther, includeRoot = false),
        )
        val bg = appearance.categoryBackground.ifBlank { appearance.background }
        show(p, holder, titleWithGlyph(rawTitle, bg, p))
    }

    private fun show(p: Player, holder: Holder, title: Component) {
        holder.inv = Bukkit.createInventory(holder, holder.appearance.rows * 9, title)
        fill(p, holder)
        p.openInventory(holder.inv)
    }

    private fun fill(p: Player, holder: Holder) {
        val inv = holder.inv
        val appearance = holder.appearance
        val size = inv.size
        inv.clear()
        holder.slotCategories = emptyMap()

        fillBackground(p, inv, appearance.filler)

        val entries = hub.fishingJournal.entries(p.uniqueId)
        val allCatches = hub.fishingDAO.all()
        val settings = hub.fishingDAO.settings()
        val categories = settings.categories
        val levelsOn = settings.levelsOn

        when (holder) {
            is FlatHolder -> {
                val shown = slice(holder.catches, holder.page, holder.pageSize)
                val slots = layoutSlots(appearance.contentSlots, shown.size, center = false)
                for ((i, catch) in shown.withIndex()) {
                    slots.getOrNull(i)?.let { inv.setItem(it, tile(p, catch, entries[catch.id], appearance, levelsOn)) }
                }
            }
            is CategoriesHolder -> {
                val shown = slice(holder.summaries, holder.page, holder.pageSize)
                val center = appearance.centerSmallLists && holder.pageCount == 1
                val slots = layoutSlots(appearance.contentSlots, shown.size, center)
                val map = HashMap<Int, CategorySummary>(shown.size)
                for ((i, summary) in shown.withIndex()) {
                    val slot = slots.getOrNull(i) ?: continue
                    inv.setItem(slot, categoryTile(p, summary, appearance))
                    map[slot] = summary
                }
                holder.slotCategories = map
            }
            is CategoryHolder -> {
                val shown = slice(holder.tiles, holder.page, holder.pageSize)
                val onlyCategories = holder.tiles.isNotEmpty() && holder.tiles.all { it is TileEntry.CategoryTile }
                val center = appearance.centerSmallLists && onlyCategories && holder.pageCount == 1
                val slots = layoutSlots(appearance.contentSlots, shown.size, center)
                val map = HashMap<Int, CategorySummary>()
                for ((i, entry) in shown.withIndex()) {
                    val slot = slots.getOrNull(i) ?: continue
                    when (entry) {
                        is TileEntry.CategoryTile -> {
                            inv.setItem(slot, categoryTile(p, entry.summary, appearance))
                            map[slot] = entry.summary
                        }
                        is TileEntry.CatchTile -> inv.setItem(slot, tile(p, entry.catch, entries[entry.catch.id], appearance, levelsOn))
                    }
                }
                holder.slotCategories = map
                if (holder.tiles.isEmpty()) {
                    val emptySlot = layoutSlots(appearance.contentSlots, 1, center = true).firstOrNull() ?: EMPTY_SLOT
                    if (emptySlot in 0 until size) {
                        inv.setItem(emptySlot, iconItem(p, appearance.emptyItem, Material.GRAY_DYE, lang("journal.category-empty")))
                    }
                }
            }
        }

        fillChrome(p, inv, holder, categories, allCatches, entries)
    }

    private fun fillBackground(p: Player, inv: Inventory, filler: JournalIcon?) {
        if (filler == null) return
        val item = resolveIcon(p, filler) ?: return
        item.amount = 1
        item.editMeta { meta ->
            meta.displayName(Component.empty())
            meta.lore(null)
            meta.isHideTooltip = true
            hideItemClutter(meta)
        }
        for (slot in 0 until inv.size) inv.setItem(slot, item)
    }

    private fun fillChrome(
        p: Player,
        inv: Inventory,
        holder: Holder,
        categories: List<FishingCategory>,
        allCatches: Collection<FishingItem>,
        entries: Map<String, JournalEntry>,
    ) {
        val appearance = holder.appearance
        val size = inv.size

        if (appearance.showSummary) {
            placeButton(inv, size, appearance.button("summary")) { btn ->
                summaryTile(p, holder, btn, categories, allCatches, entries)
            }
        }
        if (hasPrevious(holder.page)) {
            placeButton(inv, size, appearance.button("prev")) { btn ->
                buttonItem(p, btn, Material.ARROW, lang("journal.previous"))
            }
        }
        if (hasNext(holder.page, holder.pageCount)) {
            placeButton(inv, size, appearance.button("next")) { btn ->
                buttonItem(p, btn, Material.ARROW, lang("journal.next"))
            }
        }
        if (holder is CategoryHolder) {
            placeButton(inv, size, appearance.button("back")) { btn ->
                buttonItem(p, btn, Material.BOOK, lang("journal.back"))
            }
            if (holder.stack.size >= 2) {
                placeButton(inv, size, appearance.button("home")) { btn ->
                    buttonItem(p, btn, Material.COMPASS, lang("journal.home"))
                }
            }
        }
        placeButton(inv, size, appearance.button("page")) { btn ->
            val template = btn.label.ifBlank { lang("journal.page") }
            val label = put(template, "%page%", (holder.page + 1).toString(), "%pages%", holder.pageCount.toString())
            iconItem(p, btn.item, Material.PAPER, label)
        }
        placeButton(inv, size, appearance.button("close")) { btn ->
            buttonItem(p, btn, Material.BARRIER, lang("journal.close"))
        }
    }

    private fun placeButton(inv: Inventory, size: Int, btn: JournalButton?, build: (JournalButton) -> ItemStack) {
        if (btn == null || btn.slot !in 0 until size) return
        inv.setItem(btn.slot, build(btn))
    }

    private fun summaryTile(
        p: Player,
        holder: Holder,
        btn: JournalButton,
        categories: List<FishingCategory>,
        allCatches: Collection<FishingItem>,
        entries: Map<String, JournalEntry>,
    ): ItemStack {
        val appearance = holder.appearance
        val lore = ArrayList<Component>()
        val pathText = when (holder) {
            is CategoryHolder -> breadcrumbPath(categories, holder.category, holder.isOther, includeRoot = true)
            else -> lang("journal.breadcrumb-root")
        }
        lore.add(richText(put(lang("journal.breadcrumb-line"), "%path%", pathText), p))
        if (appearance.loreDividers) lore.add(text(lang("journal.divider")))

        val overall = summaryStats(allCatches, entries)
        if (holder is CategoryHolder) {
            val known = categories.mapTo(HashSet()) { it.id }
            val scopeCatches = if (holder.isOther) {
                allCatches.filter { it.category !in known }
            } else {
                val ids = holder.category?.let { descendantIds(categories, it.id) } ?: emptySet()
                allCatches.filter { it.category in ids }
            }
            val scope = summaryStats(scopeCatches, entries)
            lore.add(
                text(
                    put(
                        lang("journal.summary-scope"),
                        "%caught%", scope.caught.toString(),
                        "%total%", scope.total.toString(),
                        "%percent%", scope.percent.toString(),
                    ),
                ),
            )
        }
        lore.add(
            text(
                put(
                    lang("journal.summary-overall"),
                    "%caught%", overall.caught.toString(),
                    "%total%", overall.total.toString(),
                    "%percent%", overall.percent.toString(),
                ),
            ),
        )
        lore.add(text(put(lang("journal.summary-total-caught"), "%total_caught%", overall.totalFishCaught.toString())))

        val item = resolveIcon(p, btn.item) ?: ItemStack(Material.WRITABLE_BOOK)
        item.amount = 1
        item.editMeta { meta ->
            meta.displayName(richText(btn.label.ifBlank { lang("journal.summary-title") }, p))
            meta.lore(lore)
            hideItemClutter(meta)
        }
        return item
    }

    private fun categoryTile(p: Player, summary: CategorySummary, appearance: JournalAppearance): ItemStack {
        val lore = ArrayList<Component>()
        val description = summary.category?.description.orEmpty()
        if (description.isNotBlank()) {
            description.lines().mapTo(lore) { richText(it, p) }
            lore.add(if (appearance.loreDividers) text(lang("journal.divider")) else Component.empty())
        }
        if (summary.subcategoryCount > 0) {
            lore.add(text(put(lang("journal.category-subcategories"), "%subcategories%", summary.subcategoryCount.toString())))
        }
        val progress = put(lang("journal.category-progress"), "%caught%", summary.caught.toString(), "%total%", summary.total.toString())
        lore.add(text(progress))
        if (appearance.loreDividers) lore.add(text(lang("journal.divider")))
        val hintKey = if (summary.subcategoryCount > 0) "journal.category-browse" else "journal.category-open"
        lore.add(text(lang(hintKey)))

        val item = categoryIcon(p, summary.category)
        item.amount = 1
        item.editMeta { meta ->
            meta.displayName(richText(categoryName(summary.category), p))
            meta.lore(lore)
            hideItemClutter(meta)
        }
        return item
    }

    private fun categoryIcon(p: Player, category: FishingCategory?): ItemStack {
        val icon = category?.icon.orEmpty()
        val item = when {
            icon.isBlank() -> null
            category?.iconKind == "citem" -> hub.citemDAO.getCitem(icon)?.let { plugin.citemManager.personalize(it, p) }
            else -> Material.matchMaterial(icon)?.takeIf { it.isItem && !it.isAir }?.let { ItemStack(it) }
        }
        return item ?: ItemStack(Material.COD)
    }

    private fun resolveIcon(p: Player, icon: JournalIcon?): ItemStack? {
        if (icon == null || icon.id.isBlank()) return null
        return if (icon.kind == "citem") {
            hub.citemDAO.getCitem(icon.id)?.let { plugin.citemManager.personalize(it, p) }
        } else {
            Material.matchMaterial(icon.id)?.takeIf { it.isItem && !it.isAir }?.let { ItemStack(it) }
        }
    }

    private fun buttonItem(p: Player, btn: JournalButton, fallback: Material, defaultLabel: String): ItemStack =
        iconItem(p, btn.item, fallback, btn.label.ifBlank { defaultLabel })

    private fun iconItem(p: Player, icon: JournalIcon?, fallback: Material, label: String): ItemStack {
        val item = resolveIcon(p, icon) ?: ItemStack(fallback)
        item.amount = 1
        item.editMeta { meta ->
            meta.displayName(richText(label, p))
            meta.lore(null)
            hideItemClutter(meta)
        }
        return item
    }

    private fun hideItemClutter(meta: ItemMeta) {
        if (meta.attributeModifiers == null) meta.attributeModifiers = HashMultimap.create()
        meta.addItemFlags(
            ItemFlag.HIDE_ATTRIBUTES,
            ItemFlag.HIDE_ENCHANTS,
            ItemFlag.HIDE_UNBREAKABLE,
            ItemFlag.HIDE_ADDITIONAL_TOOLTIP,
            ItemFlag.HIDE_DESTROYS,
            ItemFlag.HIDE_ARMOR_TRIM,
            ItemFlag.HIDE_PLACED_ON,
            ItemFlag.HIDE_STORED_ENCHANTS,
            ItemFlag.HIDE_DYE,
        )
    }

    private fun breadcrumbPath(
        categories: List<FishingCategory>,
        category: FishingCategory?,
        isOther: Boolean,
        includeRoot: Boolean,
    ): String {
        val sep = lang("journal.breadcrumb-separator")
        val parts = ArrayList<String>()
        if (includeRoot) parts.add(lang("journal.breadcrumb-root"))
        if (isOther) {
            parts.add(lang("journal.uncategorized"))
        } else if (category != null) {
            val trail = breadcrumb(categories, category.id)
            if (trail.isEmpty()) parts.add(category.name) else trail.mapTo(parts) { it.name }
        }
        return parts.joinToString(sep)
    }

    private fun titleWithGlyph(rawTitle: String, background: String, p: Player): Component {
        val prefixed = if (background.isBlank()) rawTitle else "{glyph:$background}$rawTitle"
        return richText(prefixed, p)
    }

    private fun categoryName(category: FishingCategory?): String = category?.name ?: lang("journal.uncategorized")

    private fun tile(
        p: Player,
        catch: FishingItem,
        entry: JournalEntry?,
        appearance: JournalAppearance,
        levelsOn: Boolean,
    ): ItemStack {
        val rarityLine = put(lang("journal.rarity"), "%rarity%", rarityName(catch))
        if (entry == null || entry.caught <= 0) {
            return unknownTile(p, catch, appearance, levelsOn, rarityLine)
        }
        val lines = ArrayList<String>()
        lines.add(put(lang("journal.caught"), "%caught%", entry.caught.toString()))
        entry.bestSize?.let { lines.add(put(lang("journal.best"), "%best%", FishingRules.sizeText(it))) }
        lines.add(rarityLine)

        val base = hub.citemDAO.getCitem(catch.citem)
            ?: return named(Material.PAPER, "§f" + (catch.id ?: ""), lines)
        // If the citem places {size} in its own lore, fill it with the player's best size instead of leaving {size} raw.
        if (entry.bestSize != null && FishSize.hasPlaceholder(base)) FishSize.setValue(base, entry.bestSize)
        val item = plugin.citemManager.personalize(base, p)
        item.amount = 1
        val meta = item.itemMeta ?: return item
        val lore = ArrayList(meta.lore() ?: emptyList())
        for (line in lines) lore.add(text(line))
        meta.lore(lore)
        item.itemMeta = meta
        return item
    }

    private fun unknownTile(
        p: Player,
        catch: FishingItem,
        appearance: JournalAppearance,
        levelsOn: Boolean,
        rarityLine: String,
    ): ItemStack {
        val catchConditions = catch.id?.let { hub.fishingDAO.conditions(it) } ?: emptyList()
        val lines = resolveUncaughtHints(
            catch = catch,
            catchConditions = catchConditions,
            levelsOn = levelsOn,
            rarityLine = rarityLine,
            locationTemplate = lang("journal.location"),
            locationAnywhere = lang("journal.location-anywhere"),
            conditionsTemplate = lang("journal.conditions"),
            isUnlocked = { kind -> isHintUnlocked(p, catch, kind) },
        )
        val lore = lines.map { if (it.rich) richText(it.text, p) else text(it.text) }
        val label = appearance.unknownLabel.ifBlank { lang("journal.unknown") }
        val item = resolveIcon(p, appearance.unknownItem) ?: ItemStack(Material.GRAY_DYE)
        item.amount = 1
        item.editMeta { meta ->
            meta.displayName(richText(label, p))
            meta.lore(if (lore.isEmpty()) null else lore)
            hideItemClutter(meta)
        }
        return item
    }

    private fun isHintUnlocked(p: Player, catch: FishingItem, kind: HintKind): Boolean {
        val hint = catch.hints[kind]
        if (!hint.enabled) return false
        val reqs = catch.id?.let { hub.fishingDAO.hintConditions(it, kind) } ?: emptyList()
        if (reqs.isEmpty()) return true
        val met = reqs.count { plugin.conditionHandler.evaluate(p, it, null) }
        return CrecipeRules.allowed(hint.matchtype, reqs.size, met)
    }

    private fun lang(key: String): String = plugin.langManager.getMessage(LANG, key)

    private fun rarityName(catch: FishingItem): String = lang("rarity." + catch.rarity.key)

    private fun named(material: Material, name: String, lore: List<String> = emptyList()): ItemStack {
        val item = ItemStack(material)
        item.editMeta { meta ->
            meta.displayName(text(name))
            if (lore.isNotEmpty()) meta.lore(lore.map { text(it) })
            hideItemClutter(meta)
        }
        return item
    }

    /** A language-file text as a component: `%colour%` codes and `§` codes read, never italic. */
    private fun text(raw: String): Component =
        LegacyComponentSerializer.legacySection().deserialize(Utils.replaceColorPlaceholders(raw))
            .decoration(TextDecoration.ITALIC, false)

    /**
     * A text written in the portal as a component: placeholders and `{glyph:...}` filled in for `p`, then every
     * colour form ([ColorText], and `%colour%`) read, never italic.
     */
    private fun richText(raw: String, p: Player): Component {
        val filled = plugin.placeholderResolver.resolvePlaceholders(raw, p) ?: raw
        return ColorText.component(Utils.replaceColorPlaceholders(ColorText.hex(filled))).decoration(TextDecoration.ITALIC, false)
    }

    private fun put(text: String, vararg pairs: String): String {
        var out = text
        for (i in 0 until pairs.size - 1 step 2) out = out.replace(pairs[i], pairs[i + 1])
        return out
    }

    @EventHandler
    fun onClick(event: InventoryClickEvent) {
        val holder = event.inventory.holder as? Holder ?: return
        event.isCancelled = true
        val p = event.whoClicked as? Player ?: return
        if (event.clickedInventory !== event.view.topInventory) return

        val slot = event.slot
        val appearance = holder.appearance
        val prevSlot = appearance.button("prev")?.slot ?: -1
        val nextSlot = appearance.button("next")?.slot ?: -1
        val backSlot = appearance.button("back")?.slot ?: -1
        val homeSlot = appearance.button("home")?.slot ?: -1
        val closeSlot = appearance.button("close")?.slot ?: -1

        when {
            slot == prevSlot && hasPrevious(holder.page) -> turn(p, holder, holder.page - 1)
            slot == nextSlot && hasNext(holder.page, holder.pageCount) -> turn(p, holder, holder.page + 1)
            slot == closeSlot -> later(p) { p.closeInventory() }
            holder is CategoryHolder && slot == homeSlot && holder.stack.size >= 2 -> later(p) { open(p, 0) }
            holder is CategoryHolder && slot == backSlot -> {
                val prev = holder.stack.lastOrNull()
                val rest = if (holder.stack.size > 1) holder.stack.dropLast(1) else emptyList()
                later(p) {
                    if (prev == null || rest.isEmpty()) {
                        open(p, prev?.page ?: 0)
                    } else {
                        openCategory(p, prev.category, prev.isOther, rest, prev.page)
                    }
                }
            }
            else -> {
                val clicked = holder.slotCategories[slot] ?: return
                val nextStack = when (holder) {
                    is CategoriesHolder -> listOf(NavFrame(null, false, holder.page))
                    is CategoryHolder -> holder.stack + NavFrame(holder.category, holder.isOther, holder.page)
                    is FlatHolder -> return
                }
                later(p) { openCategory(p, clicked.category, clicked.category == null, nextStack) }
            }
        }
    }

    private fun turn(p: Player, holder: Holder, page: Int) = guarded(p) {
        holder.page = page
        fill(p, holder)
    }

    /** Another menu can't be opened while the click is handled: a tick later. */
    private fun later(p: Player, task: () -> Unit) {
        Bukkit.getScheduler().runTask(plugin, Runnable { if (p.isOnline) guarded(p, task) })
    }

    private fun guarded(p: Player, task: () -> Unit) {
        try {
            task()
        } catch (e: Exception) {
            plugin.logger.log(Level.WARNING, "[Fishing] the journal page of ${p.name} failed", e)
            p.closeInventory()
        }
    }

    @EventHandler
    fun onDrag(event: InventoryDragEvent) {
        if (event.inventory.holder is Holder) event.isCancelled = true
    }

    companion object {
        private const val LANG = "fishing"

        /** Default tiles per page when called without custom content slots. */
        const val PAGE_SIZE = 45
        private const val EMPTY_SLOT = 22

        /** The catches in the journal's order: by rarity (lowest first), then by id. */
        fun sorted(items: Collection<FishingItem>): List<FishingItem> =
            items.sortedWith(compareBy<FishingItem> { it.rarity }.thenBy { it.id ?: "" })

        /** The catches of one page (counted from 0) of the journal order; empty for a page outside it. */
        fun page(items: Collection<FishingItem>, page: Int, pageSize: Int = PAGE_SIZE): List<FishingItem> =
            slice(sorted(items), page, pageSize)

        /** One page (counted from 0) of a list in its own order; empty for a page outside it. */
        fun <T> slice(items: List<T>, page: Int, pageSize: Int = PAGE_SIZE): List<T> {
            val size = maxOf(1, pageSize)
            return if (page < 0) emptyList() else items.drop(page * size).take(size)
        }

        /** Direct children of [parentId] (`""` = root categories), preserving configured order. */
        fun childrenOf(categories: List<FishingCategory>, parentId: String): List<FishingCategory> =
            categories.filter { it.parentId == parentId }

        /** [categoryId] and all recursive subcategory ids beneath it (cycle-safe). */
        fun descendantIds(categories: List<FishingCategory>, categoryId: String): Set<String> {
            val byParent = categories.groupBy { it.parentId }
            val result = LinkedHashSet<String>()
            val queue = ArrayDeque<String>()
            queue.add(categoryId)
            while (queue.isNotEmpty()) {
                val id = queue.removeFirst()
                if (!result.add(id)) continue
                byParent[id]?.forEach { child -> queue.add(child.id) }
            }
            return result
        }

        /** Ordered path from root category down to [categoryId] (cycle-safe; empty if unknown or null). */
        fun breadcrumb(categories: List<FishingCategory>, categoryId: String?): List<FishingCategory> {
            if (categoryId.isNullOrBlank()) return emptyList()
            val byId = categories.associateBy { it.id }
            val path = ArrayList<FishingCategory>()
            val visited = HashSet<String>()
            var cur = byId[categoryId]
            while (cur != null && visited.add(cur.id)) {
                path.add(cur)
                cur = if (cur.parentId.isEmpty()) null else byId[cur.parentId]
            }
            path.reverse()
            return path
        }

        /**
         * Category summaries under [parentId] (`""` = root). Counts caught/total recursively across each
         * category's subtree. At root, appends a trailing `Other` summary (`category == null`) only when
         * uncategorized or orphaned catches exist.
         */
        fun categorySummaries(
            categories: List<FishingCategory>,
            catches: Collection<FishingItem>,
            entries: Map<String, JournalEntry>,
            parentId: String = "",
        ): List<CategorySummary> {
            val known = categories.mapTo(HashSet()) { it.id }
            val children = childrenOf(categories, parentId)
            val out = children.mapTo(ArrayList(children.size + 1)) { cat ->
                val subtree = descendantIds(categories, cat.id)
                val own = catches.filter { it.category in subtree }
                val subCount = childrenOf(categories, cat.id).size
                CategorySummary(cat, own.count { isCaught(it, entries) }, own.size, subCount)
            }
            if (parentId.isEmpty()) {
                val rest = catches.filter { it.category !in known }
                if (rest.isNotEmpty()) {
                    out.add(CategorySummary(null, rest.count { isCaught(it, entries) }, rest.size, 0))
                }
            }
            return out
        }

        /**
         * Tiles shown inside [categoryId] (`null` = uncategorized/Other): direct subcategories first,
         * followed by catches directly in [categoryId] (all when [includeUncaught] is true, caught-only otherwise).
         */
        fun nodeTiles(
            categories: List<FishingCategory>,
            categoryId: String?,
            catches: Collection<FishingItem>,
            entries: Map<String, JournalEntry>,
            includeUncaught: Boolean = false,
        ): List<TileEntry> {
            val known = categories.mapTo(HashSet()) { it.id }
            val out = ArrayList<TileEntry>()
            if (categoryId != null) {
                categorySummaries(categories, catches, entries, categoryId).mapTo(out) { TileEntry.CategoryTile(it) }
            }
            catchesInCategory(catches, categoryId, known, entries, includeUncaught).mapTo(out) { TileEntry.CatchTile(it) }
            return out
        }

        /** Catches directly in [categoryId] (`null` = uncategorized/orphaned), optionally including uncaught placeholders. */
        fun catchesInCategory(
            catches: Collection<FishingItem>,
            categoryId: String?,
            knownCategoryIds: Set<String>,
            entries: Map<String, JournalEntry>,
            includeUncaught: Boolean,
        ): List<FishingItem> = sorted(
            catches.filter { inCategory(it, categoryId, knownCategoryIds) && (includeUncaught || isCaught(it, entries)) },
        )

        /** The catches directly in [categoryId] (`null` = uncategorized/orphaned) that the player has caught. */
        fun caughtInCategory(
            catches: Collection<FishingItem>,
            categoryId: String?,
            knownCategoryIds: Set<String>,
            entries: Map<String, JournalEntry>,
        ): List<FishingItem> = catchesInCategory(catches, categoryId, knownCategoryIds, entries, includeUncaught = false)

        /**
         * Resolves the uncaught placeholder lore lines for [catch] based on its per-fish [FishingItem.hints].
         * Each hint kind must be enabled and pass [isUnlocked] (its unlock conditions); hand-written text
         * overrides auto-generated text when non-blank.
         */
        fun resolveUncaughtHints(
            catch: FishingItem,
            catchConditions: List<Condition>,
            levelsOn: Boolean,
            rarityLine: String,
            locationTemplate: String,
            locationAnywhere: String,
            conditionsTemplate: String,
            isUnlocked: (HintKind) -> Boolean,
        ): List<HintLine> {
            val out = ArrayList<HintLine>()
            var locationAutoShown = false

            for (kind in HintKind.entries) {
                val hint = catch.hints[kind]
                if (!hint.enabled || !isUnlocked(kind)) continue
                if (hint.text.isNotBlank()) {
                    hint.text.lines().mapTo(out) { HintLine(it, rich = true) }
                    continue
                }
                when (kind) {
                    HintKind.RARITY -> out.add(HintLine(rarityLine, rich = false))
                    HintKind.LOCATION -> {
                        val locations = locationHints(catch, catchConditions)
                        val line = if (locations.isEmpty()) {
                            locationAnywhere
                        } else {
                            locationTemplate.replace("%location%", locations.joinToString(", "))
                        }
                        out.add(HintLine(line, rich = false))
                        locationAutoShown = true
                    }
                    HintKind.CONDITIONS -> {
                        val hints = conditionHints(catch, catchConditions, levelsOn, includeBiome = !locationAutoShown)
                        if (hints.isNotEmpty()) {
                            val sep = if (catch.matchtype.equals("one", ignoreCase = true) && hints.size > 1) " or " else ", "
                            out.add(HintLine(conditionsTemplate.replace("%conditions%", hints.joinToString(sep)), rich = false))
                        }
                    }
                    HintKind.CUSTOM -> Unit // custom hints require hand-written text
                }
            }
            return out
        }

        /** Human-readable locations (regions, biomes, worlds) for an uncaught fish hint. Empty = everywhere. */
        fun locationHints(catch: FishingItem, conditions: List<Condition>): List<String> {
            val out = LinkedHashSet<String>()
            catch.regions.mapNotNull { humanizeId(it).takeIf(String::isNotEmpty) }.forEach { out.add(it) }
            for (c in conditions) {
                val key = c.name?.trim()?.lowercase() ?: continue
                val value = c.value?.trim().orEmpty()
                if (value.isEmpty()) continue
                when (key) {
                    "is_in_region", "is_in_biome", "in_world" -> humanizeId(value).takeIf(String::isNotEmpty)?.let { out.add(it) }
                }
            }
            return out.toList()
        }

        /** Human-readable condition hints (weather, time of day, level, biome, etc.) for an uncaught fish. */
        fun conditionHints(
            catch: FishingItem,
            conditions: List<Condition>,
            levelsOn: Boolean,
            includeBiome: Boolean = true,
        ): List<String> {
            val out = LinkedHashSet<String>()
            if (levelsOn && catch.minLevel > 0) out.add("Fishing Lv. ${catch.minLevel}+")
            for (c in conditions) {
                describeCondition(c, includeBiome)?.let { out.add(it) }
            }
            return out.toList()
        }

        /** Formats one [Condition] as a player-friendly hint, or `null` if covered by Location hints. */
        fun describeCondition(condition: Condition, includeBiome: Boolean = true): String? {
            val key = condition.name?.trim()?.lowercase() ?: return null
            val v = condition.value?.trim().orEmpty()
            return when (key) {
                "is_weather" -> when (v.lowercase()) {
                    "clear" -> "Clear weather"
                    "rain" -> "Raining"
                    "thunder" -> "Thunderstorm"
                    else -> null
                }
                "is_not_weather" -> when (v.lowercase()) {
                    "clear" -> "Not clear"
                    "rain" -> "Not raining"
                    "thunder" -> "No thunderstorm"
                    else -> null
                }
                "time_between" -> parseTimeRange(v, condition.parameter)
                "time_not_between" -> parseTimeRange(v, condition.parameter)?.let { "Outside $it" }
                "is_in_biome" -> if (includeBiome && v.isNotEmpty()) "Biome: ${humanizeId(v)}" else null
                "is_not_in_biome" -> if (v.isNotEmpty()) "Not in ${humanizeId(v)}" else null
                "is_in_region", "in_world" -> null
                "is_not_in_region" -> if (v.isNotEmpty()) "Outside ${humanizeId(v)}" else null
                "is_sneaking" -> "Sneaking"
                "is_not_sneaking" -> "Not sneaking"
                else -> "Special requirement"
            }
        }

        private fun parseTimeRange(startRaw: String?, endRaw: String?): String? =
            try {
                describeTimeRange(WorldConditions.parseTick(startRaw), WorldConditions.parseTick(endRaw))
            } catch (_: NumberFormatException) {
                null
            }

        /** Friendly label for a Minecraft day tick range (0 = 06:00, 6000 = 12:00, 13000 = night). */
        fun describeTimeRange(startTick: Int, endTick: Int): String = when {
            startTick in 0..1000 && endTick in 11500..13000 -> "Daytime"
            startTick in 12000..13500 && endTick in 22500..23999 -> "Nighttime"
            (startTick >= 22000 && endTick <= 2000) || (startTick == 0 && endTick in 1000..2500) -> "Dawn"
            startTick in 11500..12500 && endTick in 13000..14000 -> "Sunset"
            else -> "${formatTick(startTick)}–${formatTick(endTick)}"
        }

        private fun formatTick(tick: Int): String {
            val totalMinutes = ((tick + 6000) % 24000) * 60 / 1000
            val hours = (totalMinutes / 60) % 24
            val mins = totalMinutes % 60
            return "%02d:%02d".format(hours, mins)
        }

        /** Turns an id like `minecraft:warm_ocean` or `pirate_cove` into `Warm Ocean` / `Pirate Cove`. */
        fun humanizeId(raw: String): String {
            val clean = raw.trim().substringAfter(':')
            if (clean.isEmpty()) return ""
            return clean.split('_', '-', ' ')
                .filter { it.isNotEmpty() }
                .joinToString(" ") { part ->
                    part.lowercase().replaceFirstChar { it.uppercaseChar() }
                }
        }

        /**
         * Picks which chest slots [count] tiles occupy. When [center] is true and [count] fits in the middle
         * row of [contentSlots], tiles are symmetrically centered (with 1-slot gaps when they fit).
         */
        fun layoutSlots(contentSlots: List<Int>, count: Int, center: Boolean): List<Int> {
            if (count <= 0 || contentSlots.isEmpty()) return emptyList()
            if (!center) return contentSlots.take(count)
            val rows = contentSlots.groupBy { it / 9 }.values.toList()
            val row = rows[(rows.size - 1) / 2]
            if (count > row.size) return contentSlots.take(count)
            if (count == 1) return listOf(row[row.size / 2])
            if (2 * count - 1 <= row.size) {
                val start = (row.size - (2 * count - 1)) / 2
                return (0 until count).map { row[start + it * 2] }
            }
            val start = (row.size - count) / 2
            return (0 until count).map { row[start + it] }
        }

        /** Overall or scoped discovery stats for the Angler Summary tile. */
        fun summaryStats(catches: Collection<FishingItem>, entries: Map<String, JournalEntry>): SummaryStats {
            val total = catches.size
            val caught = catches.count { isCaught(it, entries) }
            val percent = if (total == 0) 0 else (caught * 100) / total
            val totalFish = entries.values.sumOf { maxOf(0, it.caught) }
            return SummaryStats(caught, total, percent, totalFish)
        }

        private fun inCategory(catch: FishingItem, categoryId: String?, known: Set<String>): Boolean =
            if (categoryId == null) catch.category !in known else catch.category == categoryId

        private fun isCaught(catch: FishingItem, entries: Map<String, JournalEntry>): Boolean = (entries[catch.id]?.caught ?: 0) > 0

        /** How many pages `count` tiles take; an empty journal still has its one page. */
        fun pages(count: Int, pageSize: Int = PAGE_SIZE): Int {
            val size = maxOf(1, pageSize)
            return maxOf(1, (count + size - 1) / size)
        }

        fun hasPrevious(page: Int): Boolean = page > 0

        fun hasNext(page: Int, pages: Int): Boolean = page < pages - 1

        /** `page` held inside `0 until pages`. */
        fun clamp(page: Int, pages: Int): Int = page.coerceIn(0, maxOf(0, pages - 1))
    }
}
