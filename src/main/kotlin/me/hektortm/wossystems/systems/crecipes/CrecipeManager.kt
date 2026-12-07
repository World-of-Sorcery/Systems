package me.hektortm.wossystems.systems.crecipes

import me.hektortm.wossystems.WoSSystems
import me.hektortm.wossystems.action.ActionHandler
import me.hektortm.wossystems.condition.Condition
import me.hektortm.wossystems.condition.ConditionType
import me.hektortm.wossystems.database.DAOHub
import me.hektortm.wossystems.systems.citems.CitemManager
import me.hektortm.wossystems.systems.crecipes.model.Crecipe
import me.hektortm.wossystems.systems.debug.DebugFormat
import me.hektortm.wossystems.systems.quests.QuestHooks
import org.bukkit.Bukkit
import org.bukkit.Keyed
import org.bukkit.Material
import org.bukkit.NamespacedKey
import org.bukkit.entity.Player
import org.bukkit.inventory.ItemStack
import org.bukkit.inventory.Recipe
import org.bukkit.inventory.meta.Damageable
import java.util.concurrent.atomic.AtomicBoolean
import org.bukkit.plugin.java.JavaPlugin

/**
 * Custom recipes (Crecipes): recipes staff build in the portal. Each one is
 * registered as a server recipe ([CrecipeRegistry]), which gives the
 * recipe book entry and click-to-fill; what a grid really gives is decided
 * here, by custom item id ([CrecipeRules]), together with the recipe's
 * conditions. [CrecipeListener] asks this class on every change.
 */
class CrecipeManager(private val hub: DAOHub) {

    private val plugin: WoSSystems = JavaPlugin.getPlugin(WoSSystems::class.java)
    private val registry = CrecipeRegistry(hub)
    private val syncQueued = AtomicBoolean()

    /** The complete recipes by kind, in the order of their ids (the first match wins). */
    @Volatile
    private var crafting: List<Crecipe> = listOf()

    @Volatile
    private var smithing: List<Crecipe> = listOf()

    @Volatile
    private var cooking: List<Crecipe> = listOf()

    /**
     * The book entries whose recipe has conditions: only these can change for a player between two
     * registrations, so the timer checks only these. Made anew on every registration (every reload).
     */
    @Volatile
    private var conditionalBook: Map<NamespacedKey, Crecipe> = mapOf()

    init {
        // A changed custom item changes what a recipe shows and gives, so both lists lead to a new registration.
        hub.crecipeDAO.onChange { queueSync() }
        hub.citemDAO.onChange { queueSync() }
    }

    /** Registers the recipes and starts keeping the players' recipe books up to date. Main thread. */
    fun start() {
        sync()
        Bukkit.getScheduler().runTaskTimer(plugin, Runnable { refreshConditionalBooks() }, BOOK_PERIOD_TICKS, BOOK_PERIOD_TICKS)
    }

    /** Takes every custom recipe off the server again (the plugin is stopping). */
    fun stop() {
        registry.clear()
    }

    private fun queueSync() {
        if (!plugin.isEnabled || !syncQueued.compareAndSet(false, true)) return
        Bukkit.getScheduler().runTask(plugin, Runnable {
            syncQueued.set(false)
            sync()
        })
    }

    /** Registers the recipes as they are now, in place of the ones registered before. */
    private fun sync() {
        val all = hub.crecipeDAO.all().sortedBy { it.id }
        val registered = registry.register(all)

        val craft = ArrayList<Crecipe>()
        val smith = ArrayList<Crecipe>()
        val cook = ArrayList<Crecipe>()
        val layouts = HashMap<String, String?>()
        for (recipe in registered) {
            when (recipe.type) {
                Crecipe.COOKING -> cook.add(recipe)
                Crecipe.SMITHING -> smith.add(recipe)
                else -> {
                    craft.add(recipe)
                    val layout = CrecipeRules.layout(recipe)
                    if (layouts.containsKey(layout)) {
                        val first = layouts[layout]
                        plugin.logger.warning("[Crecipes] " + recipe.id + " has the same ingredients as " + first + ": " + first + " is the one players get.")
                    } else {
                        layouts[layout] = recipe.id
                    }
                }
            }
        }
        crafting = craft
        smithing = smith
        cooking = cook
        conditionalBook = registry.bookEntries().filterValues { hasConditions(it) }
        refreshBooks()
    }

    // ── what lies in a grid ────────────────────────────────────────────────────

    /** The key of an item for matching: null for nothing, the custom item's id, or the material. */
    fun keyOf(item: ItemStack?): String? {
        if (item == null || item.type.isAir || item.amount <= 0) return null
        val citem = CitemManager.citemIdOf(item)
        return if (citem != null) Crecipe.citemKey(citem) else Crecipe.itemKey(item.type.name)
    }

    private fun keys(vararg items: ItemStack?): List<String?> = items.map { keyOf(it) }

    /** Whether any of the items is a custom item. */
    fun holdsCitem(vararg items: ItemStack?): Boolean = items.any { it != null && CitemManager.citemIdOf(it) != null }

    /** The crafting recipe a grid holds (9 slots: a table or a crafter, 4: the inventory grid), or null. */
    fun matchCrafting(matrix: Array<ItemStack?>): Crecipe? {
        val recipes = crafting
        if (recipes.isEmpty() || matrix.size != 9 && matrix.size != 4) return null // cheapest first: no custom crafting recipe at all
        return CrecipeRules.findCrafting(recipes, keys(*matrix), if (matrix.size == 9) 3 else 2)
    }

    /** The smithing recipe for what lies in the three slots, or null. */
    fun matchSmithing(template: ItemStack?, base: ItemStack?, addition: ItemStack?): Crecipe? {
        val recipes = smithing
        if (recipes.isEmpty()) return null
        val inputs = keys(template, base, addition)
        return recipes.firstOrNull { CrecipeRules.matchesSmithing(it.slots, inputs) }
    }

    /** Whether the server recipe is one of ours. */
    fun isOurs(recipe: Recipe?): Boolean = recipe is Keyed && registry.recipeOf(recipe.key) != null

    /**
     * Whether a station may cook a custom item: only through a custom cooking
     * recipe for that station which lists the item.
     *
     * @param station furnace, blast_furnace, smoker or campfire
     */
    fun mayCook(citemId: String, station: String): Boolean {
        val key = Crecipe.citemKey(citemId)
        return cooking.any { it.cooking.stations.contains(station) && it.slots[0].keys.contains(key) }
    }

    // ── conditions ─────────────────────────────────────────────────────────────

    private fun conditions(recipe: Crecipe): List<Condition> = hub.conditionDAO.getConditions(ConditionType.RECIPE, recipe.id + ":craft")

    fun hasConditions(recipe: Crecipe): Boolean = conditions(recipe).isNotEmpty()

    /** Whether the player's conditions let them craft the recipe. */
    fun allowed(player: Player, recipe: Crecipe): Boolean {
        val conditions = conditions(recipe)
        val met = conditions.count { plugin.conditionHandler.evaluate(player, it, null) }
        return CrecipeRules.allowed(recipe.matchtype, conditions.size, met)
    }

    /** Tells a player in debug mode which recipe their grid holds and, if it is withheld, each condition. */
    fun debug(player: Player, recipe: Crecipe, allowed: Boolean) {
        if (!plugin.debugMode.isOn(player)) return
        player.sendMessage(DebugFormat.header("crecipe", recipe.id, recipe.type, if (allowed) null else "withheld"))
        if (allowed) return
        for (c in conditions(recipe)) {
            player.sendMessage(
                DebugFormat.condition(
                    c.name, c.value, c.parameter,
                    plugin.conditionHandler.evaluate(player, c, null), plugin.conditionHandler.actual(player, c, null),
                ),
            )
        }
    }

    // ── the result ─────────────────────────────────────────────────────────────

    /**
     * What the recipe gives, or null if its item no longer exists.
     *
     * @param player whose values fill in a custom item's placeholders (null: none)
     * @param base   smithing: the item being upgraded, for "keep the base item's enchantments and damage"
     */
    fun result(recipe: Crecipe, player: Player?, base: ItemStack?): ItemStack? {
        val item = registry.item(recipe.result) ?: return null
        item.amount = minOf(recipe.amount, item.maxStackSize)
        if (recipe.keepBase && base != null) keepBase(item, base)
        if (player != null) plugin.citemManager.personalize(item, player)
        return item
    }

    /** How many of the items the player carries (inventory, armour, off hand and cursor) are the same kind as `like`. */
    fun carried(player: Player, like: ItemStack): Int {
        val key = keyOf(like) ?: return 0
        var found = player.inventory.contents.sumOf { if (key == keyOf(it)) it!!.amount else 0 }
        val cursor = player.itemOnCursor
        if (key == keyOf(cursor)) found += cursor.amount
        return found
    }

    /**
     * After a craft that made `crafted` items: tells quests waiting for
     * the recipe, then runs the recipe's commands for the player.
     */
    fun crafted(player: Player, recipe: Crecipe, crafted: Int) {
        if (crafted <= 0 || !player.isOnline) return
        QuestHooks.report(player, "crecipe", "crafted", mapOf("crecipe" to recipe.id, "amount" to crafted.toString()))
        if (recipe.commands.isEmpty()) return
        plugin.actionHandler.executeActions(
            player, CrecipeRules.fill(recipe.commands, crafted),
            ActionHandler.SourceType.CRECIPE, recipe.id, null, "crafted $crafted",
        )
    }

    // ── the recipe book ────────────────────────────────────────────────────────

    /** Gives every online player's recipe book the recipes their conditions pass and takes the others out. */
    fun refreshBooks() {
        for (player in Bukkit.getOnlinePlayers()) refreshBook(player)
    }

    fun refreshBook(player: Player) {
        refreshBook(player, registry.bookEntries())
    }

    /** The timer: only the entries with conditions can have changed; nothing to do while no recipe has any. */
    private fun refreshConditionalBooks() {
        val entries = conditionalBook
        if (entries.isEmpty()) return
        for (player in Bukkit.getOnlinePlayers()) refreshBook(player, entries)
    }

    private fun refreshBook(player: Player, entries: Map<NamespacedKey, Crecipe>) {
        val update = CrecipeRules.bookUpdate(entries.keys, { allowed(player, entries.getValue(it)) }, { player.hasDiscoveredRecipe(it) })
        for (key in update.discover) player.discoverRecipe(key)
        for (key in update.undiscover) player.undiscoverRecipe(key)
    }

    companion object {
        /** How often every online player's recipe book is compared with their conditions. */
        private const val BOOK_PERIOD_TICKS = 100L

        /** The material a vanilla ingredient or result names, or null if there is no such item. */
        @JvmStatic
        fun material(id: String): Material? {
            val material = Material.matchMaterial(id)
            return if (material != null && material.isItem && !material.isAir) material else null
        }

        private fun keepBase(result: ItemStack, base: ItemStack) {
            result.addUnsafeEnchantments(base.enchantments)
            val from = base.itemMeta
            val to = result.itemMeta
            if (from is Damageable && to is Damageable && from.hasDamage()) {
                to.damage = from.damage
                result.itemMeta = to
            }
        }
    }
}
