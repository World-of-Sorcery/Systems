package me.hektortm.wossystems.systems.crecipes

import me.hektortm.wossystems.WoSSystems
import me.hektortm.wossystems.database.DAOHub
import me.hektortm.wossystems.systems.crecipes.model.Crecipe
import org.bukkit.Bukkit
import org.bukkit.Keyed
import org.bukkit.NamespacedKey
import org.bukkit.inventory.BlastingRecipe
import org.bukkit.inventory.CampfireRecipe
import org.bukkit.inventory.CookingRecipe
import org.bukkit.inventory.FurnaceRecipe
import org.bukkit.inventory.ItemStack
import org.bukkit.inventory.Recipe
import org.bukkit.inventory.RecipeChoice
import org.bukkit.inventory.ShapedRecipe
import org.bukkit.inventory.ShapelessRecipe
import org.bukkit.inventory.SmithingTransformRecipe
import org.bukkit.inventory.SmokingRecipe
import org.bukkit.inventory.recipe.CookingBookCategory
import org.bukkit.inventory.recipe.CraftingBookCategory
import java.util.Collections
import java.util.Locale
import org.bukkit.plugin.java.JavaPlugin

/**
 * Turns custom recipes into server recipes and keeps track of which server
 * recipe belongs to which custom recipe. The server recipes are what the
 * recipe book shows and fills in; for crafting and smithing the result is
 * still decided by [CrecipeManager].
 */
internal class CrecipeRegistry(private val hub: DAOHub) {

    private val plugin: WoSSystems = JavaPlugin.getPlugin(WoSSystems::class.java)

    /** Every server recipe of ours and the custom recipe it was made from. */
    private val registered = LinkedHashMap<NamespacedKey, Crecipe>()

    /** Those of them a recipe book can show (crafting, and cooking except the campfire). */
    private val book = LinkedHashMap<NamespacedKey, Crecipe>()

    fun recipeOf(key: NamespacedKey): Crecipe? = registered[key]

    fun bookEntries(): Map<NamespacedKey, Crecipe> = Collections.unmodifiableMap(book)

    /** Takes our recipes off the server. */
    fun clear() {
        for (key in registered.keys) Bukkit.removeRecipe(key, false)
        registered.clear()
        book.clear()
    }

    /**
     * Replaces the registered recipes with these and tells the players' clients.
     * A recipe that is not complete, or names an item that does not exist, is
     * left out with a warning; the ones that were registered are returned.
     */
    fun register(recipes: List<Crecipe>): List<Crecipe> {
        clear()
        val done = ArrayList<Crecipe>()
        for (recipe in recipes) {
            var problem = CrecipeRules.problem(recipe)
            try {
                if (problem == null) {
                    add(recipe)
                    done.add(recipe)
                    continue
                }
            } catch (e: RuntimeException) {
                // Unknown items throw our own message; the server may refuse a recipe too (a key taken twice).
                problem = e.message ?: e.toString()
                forget(recipe)
            }
            plugin.logger.warning("[Crecipes] " + recipe.id + " is left out: " + problem)
        }
        Bukkit.updateRecipes()
        return done
    }

    private fun forget(recipe: Crecipe) {
        registered.entries.removeIf { entry ->
            if (entry.value !== recipe) return@removeIf false
            Bukkit.removeRecipe(entry.key, false)
            true
        }
        book.values.removeIf { it === recipe }
    }

    private fun add(recipe: Crecipe) {
        val result = item(recipe.result) ?: throw unknown(recipe.result)
        result.amount = minOf(recipe.amount, result.maxStackSize)
        when (recipe.type) {
            Crecipe.SHAPED -> put(recipe, shaped(recipe, key(recipe, null), result), true)
            Crecipe.SHAPELESS -> put(recipe, shapeless(recipe, key(recipe, null), result), true)
            Crecipe.SMITHING -> put(recipe, smithing(recipe, key(recipe, null), result), false)
            else -> {
                val input = choice(recipe.slots[0])
                for (station in recipe.cooking.stations) {
                    put(recipe, cooking(recipe, station, key(recipe, station), result, input), "campfire" != station)
                }
            }
        }
    }

    private fun put(recipe: Crecipe, built: Recipe, inBook: Boolean) {
        val key = (built as Keyed).key
        check(!registered.containsKey(key) && Bukkit.addRecipe(built, false)) { "the server already has a recipe named $key" }
        registered[key] = recipe
        if (inBook) book[key] = recipe
    }

    private fun key(recipe: Crecipe, station: String?): NamespacedKey = NamespacedKey(plugin, CrecipeRules.keyName(recipe.id!!, station))

    // ── one kind each ──────────────────────────────────────────────────────────

    private fun shaped(recipe: Crecipe, key: NamespacedKey, result: ItemStack): ShapedRecipe {
        val shape = CrecipeRules.shape(recipe.slots)
        val rows = Array(shape.height) { "" }
        val choices = LinkedHashMap<Char, RecipeChoice>()
        for (row in 0 until shape.height) {
            val line = StringBuilder()
            for (column in 0 until shape.width) {
                val slot = shape.at(column, row)
                val letter = if (slot.isEmpty) ' ' else 'a' + choices.size
                if (!slot.isEmpty) choices[letter] = choice(slot)
                line.append(letter)
            }
            rows[row] = line.toString()
        }
        val out = ShapedRecipe(key, result)
        out.shape(*rows)
        choices.forEach { (letter, choice) -> out.setIngredient(letter, choice) }
        out.category = craftingTab(recipe.category)
        return out
    }

    private fun shapeless(recipe: Crecipe, key: NamespacedKey, result: ItemStack): ShapelessRecipe {
        val out = ShapelessRecipe(key, result)
        for (slot in recipe.slots) out.addIngredient(choice(slot))
        out.category = craftingTab(recipe.category)
        return out
    }

    private fun smithing(recipe: Crecipe, key: NamespacedKey, result: ItemStack): SmithingTransformRecipe {
        val slots = recipe.slots
        // "Keep the base item's enchantments" is done by the manager, which sets the result itself.
        return SmithingTransformRecipe(key, result, choiceOrNone(slots[0]), choice(slots[1]), choiceOrNone(slots[2]), false)
    }

    private fun cooking(recipe: Crecipe, station: String, key: NamespacedKey, result: ItemStack, input: RecipeChoice): CookingRecipe<*> {
        val experience = recipe.cooking.experience
        val ticks = recipe.cooking.ticks
        val out: CookingRecipe<*> = when (station) {
            "furnace" -> FurnaceRecipe(key, result, input, experience, ticks)
            "blast_furnace" -> BlastingRecipe(key, result, input, experience, ticks)
            "smoker" -> SmokingRecipe(key, result, input, experience, ticks)
            "campfire" -> CampfireRecipe(key, result, input, experience, ticks)
            else -> throw IllegalArgumentException("its station '$station' is unknown")
        }
        out.category = cookingTab(recipe.category)
        return out
    }

    // ── items ──────────────────────────────────────────────────────────────────

    /** A fresh copy of the item (one of it), or null if the custom item or material does not exist. */
    fun item(item: Crecipe.Item): ItemStack? {
        if (item.isCitem) return hub.citemDAO.getCitem(item.id)
        val material = CrecipeManager.material(item.id) ?: return null
        return ItemStack(material)
    }

    private fun choiceOrNone(slot: Crecipe.Slot): RecipeChoice = if (slot.isEmpty) RecipeChoice.empty() else choice(slot)

    /**
     * What a slot accepts, for the server: only vanilla items become a choice
     * of materials; a slot with a custom item wants its items exactly as they
     * are defined, which is also what the recipe book then shows.
     */
    private fun choice(slot: Crecipe.Slot): RecipeChoice {
        val exact = ArrayList<ItemStack>()
        val materials = ArrayList<org.bukkit.Material>()
        var custom = false
        for (item in slot.items) {
            val stack = item(item) ?: throw unknown(item)
            stack.amount = 1
            exact.add(stack)
            if (item.isCitem) custom = true else materials.add(stack.type)
        }
        return if (custom) RecipeChoice.ExactChoice(exact) else RecipeChoice.MaterialChoice(materials)
    }

    private companion object {
        fun craftingTab(category: String): CraftingBookCategory =
            try {
                CraftingBookCategory.valueOf(category.uppercase(Locale.ROOT))
            } catch (e: IllegalArgumentException) {
                CraftingBookCategory.MISC
            }

        fun cookingTab(category: String): CookingBookCategory =
            try {
                CookingBookCategory.valueOf(category.uppercase(Locale.ROOT))
            } catch (e: IllegalArgumentException) {
                CookingBookCategory.MISC
            }

        fun unknown(item: Crecipe.Item): IllegalArgumentException =
            IllegalArgumentException("there is no " + (if (item.isCitem) "custom item" else "item") + " '" + item.id + "'")
    }
}
