package me.hektortm.wossystems.systems.interactions

import me.hektortm.wossystems.WoSSystems
import me.hektortm.wossystems.action.ActionHandler
import me.hektortm.wossystems.condition.Condition
import me.hektortm.wossystems.condition.ConditionHandler
import me.hektortm.wossystems.condition.ConditionType
import me.hektortm.wossystems.database.DAOHub
import me.hektortm.wossystems.systems.debug.DebugFormat
import me.hektortm.wossystems.systems.debug.DebugLabels
import me.hektortm.wossystems.systems.interactions.InterListener.Companion.buildKey
import me.hektortm.wossystems.systems.interactions.model.Interaction
import me.hektortm.wossystems.systems.interactions.model.InteractionAction
import me.hektortm.wossystems.systems.interactions.model.InteractionKey
import me.hektortm.wossystems.systems.interactions.npclook.NpcLookManager
import me.hektortm.wossystems.systems.quests.QuestHooks
import net.citizensnpcs.api.CitizensAPI
import org.bukkit.Bukkit
import org.bukkit.Location
import org.bukkit.World
import org.bukkit.entity.LivingEntity
import org.bukkit.entity.Player
import org.bukkit.scheduler.BukkitRunnable
import java.util.UUID
import java.util.logging.Level
import org.bukkit.plugin.java.JavaPlugin

/**
 * Central service for the interaction system.
 *
 * Provides two main responsibilities:
 *  1. **Visual tick** ([interactionTask]) — a repeating [BukkitRunnable] that loads all
 *     interactions from the cache each second and spawns the configured particles, holograms
 *     and displays around every block location and Citizens NPC that has an interaction bound
 *     to it.
 *  2. **Interaction execution** ([triggerInteraction]) — evaluates each [InteractionAction]'s
 *     conditions using [ConditionHandler] and, for every passing action group, dispatches the
 *     action list to [ActionHandler].
 *
 * @param hub the DAO hub used to access interaction and condition data
 */
class InteractionManager(private val hub: DAOHub) {

    private val plugin: WoSSystems = JavaPlugin.getPlugin(WoSSystems::class.java)
    private val conditions: ConditionHandler = plugin.conditionHandler
    private val actionHandler: ActionHandler = plugin.actionHandler
    val hologramManager: HologramManager = HologramManager(hub)
    val displayManager: DisplayManager = DisplayManager(hub, this)
    val npcLooks: NpcLookManager = NpcLookManager(hub, hub.npcSkins) { line, player, key ->
        plugin.placeholderResolver.resolvePlaceholders(line, player, key)
    }

    /** player → (interaction id → when they last ran it by clicking). */
    private val lastClicks = HashMap<UUID, MutableMap<String?, Long>>()

    /** Drawing failures already logged (see [reportOnce]). */
    private val reported = HashSet<String>()

    private val particleHandler by lazy { ParticleHandler(hub) }

    /** Redraws a binding at once when what a player looks at changes (is_looking_at). */
    val lookWatcher = LookWatcher(this)

    /** The last pass's NPCs with looks, by NPC id (a redraw needs the interactions bound to one). */
    private var lastLooks: Map<Int, LookTarget> = emptyMap()

    /** A player and where they stand, read once per pass of the interaction task. */
    private class Viewer(val player: Player, val world: World?, val x: Double, val y: Double, val z: Double) {

        /** Whether the player is in the same world and close enough to see anything drawn there. */
        fun near(location: Location): Boolean {
            if (world != location.world) return false
            val dx = x - location.x
            val dy = y - location.y
            val dz = z - location.z
            return dx * dx + dy * dy + dz * dz <= VISUAL_RANGE_SQUARED
        }

        companion object {
            fun of(player: Player): Viewer {
                val at = player.location
                return Viewer(player, at.world, at.x, at.y, at.z)
            }
        }
    }

    /**
     * As [triggerInteraction], for a click: a player's clicks on one
     * interaction closer together than [CLICK_COOLDOWN_MS] count as one
     * (a click arrives once per hand, and again while the button is held).
     */
    fun triggerByClick(interactionId: String?, player: Player, key: InteractionKey?) {
        val now = System.currentTimeMillis()
        val last = lastClicks.computeIfAbsent(player.uniqueId) { HashMap() }.put(interactionId, now)
        if (last != null && now - last < CLICK_COOLDOWN_MS) return
        // A quest or sequence waiting on this click takes it (or the recipe menu opens): the actions don't run.
        if (plugin.questEngine?.clicks?.click(player, interactionId, key) == true) return
        triggerInteraction(interactionId, player, key)
    }

    /** Forgets a player's click cooldowns (on quit). */
    fun removeClickCooldowns(player: Player) {
        lastClicks.remove(player.uniqueId)
    }

    internal fun getInteraction(id: String?): Interaction? = hub.interactionDAO.getInteractionByID(id)

    /**
     * Starts the repeating per-tick visual task for all interactions.
     *
     * Every 20 ticks (once per second) the task loads the full interaction
     * cache asynchronously and then, back on the main thread, spawns particles
     * and manages holograms and displays for each interaction's block locations
     * and bound NPCs for every online player near them. A second, faster task animates the
     * displays and checks which players walked into one.
     */
    fun interactionTask() {
        plugin.logger.info("[InteractionManager] Starting interaction task.")

        object : BukkitRunnable() {
            override fun run() {
                // Load interaction data off the main thread, then process visuals on main thread
                Bukkit.getScheduler().runTaskAsynchronously(plugin, Runnable {
                    val interactions = hub.interactionDAO.cache()
                    plugin.logger.fine("[InteractionManager] Tick — loaded " + interactions.size + " interaction(s).")
                    Bukkit.getScheduler().runTask(plugin, Runnable { pass(interactions, particleHandler) })
                })
            }
        }.runTaskTimer(plugin, 0L, 20L)

        Bukkit.getPluginManager().registerEvents(hologramManager, plugin)
        Bukkit.getPluginManager().registerEvents(displayManager, plugin)
        Bukkit.getPluginManager().registerEvents(npcLooks, plugin)
        displayManager.listenForClicks()
        npcLooks.listen()
        Bukkit.getPluginManager().registerEvents(lookWatcher, plugin)
        Bukkit.getScheduler().runTaskTimer(plugin, Runnable { lookWatcher.tick() }, LOOK_TICKS, LOOK_TICKS)
        Bukkit.getScheduler().runTaskTimer(plugin, Runnable { displayManager.tick() }, DisplayManager.TICK_STEP.toLong(), DisplayManager.TICK_STEP.toLong())
    }

    /** One place the pass draws at: an interaction's bound block, bound NPC or placed item. */
    internal class Target(
        val inter: Interaction,
        val location: Location,
        val npc: Boolean,
        val key: InteractionKey,
        val height: Double,
        /** The bound NPC's entity (null at a block or placed item). */
        val entity: LivingEntity? = null,
    )

    /** A bound NPC and every interaction bound to it that has NPC looks, in a fixed order. */
    private class LookTarget(val npcId: Int, val entity: LivingEntity, val key: InteractionKey, val inters: MutableList<Interaction>)

    /**
     * One pass of the visual tick, on the main thread: every place there is something to draw goes
     * into a chunk index, then each online player gets what stands within reach of them.
     */
    private fun pass(interactions: List<Interaction>, particleHandler: ParticleHandler) {
        val labels = plugin.debugLabels
        labels.beginPass()
        hologramManager.beginPass()
        displayManager.beginPass()
        npcLooks.beginPass()
        // One failing binding must not stop the pass: everything after it would not be
        // drawn, and without endPass nothing removed (unbound, deleted) would go away.
        try {
            val targets = ChunkIndex<Target>()
            val byId = HashMap<String?, Interaction>()
            val looks = LinkedHashMap<Int, LookTarget>()
            // By id, so the looks of several interactions on one NPC stack the same way every pass.
            for (inter in interactions.sortedBy { it.interactionId }) {
                byId[inter.interactionId] = inter
                for (location in ArrayList(inter.blockLocations)) addBlock(targets, "block", inter, location)
                for (id in ArrayList(inter.npcIDs)) addNpc(targets, looks, inter, id)
            }
            // Placed custom items show their placed interaction's visuals like a bound block.
            for (placed in hub.citemDAO.placedActions()) {
                val inter = byId[placed.interactionId]
                if (inter != null && hasVisuals(inter)) addBlock(targets, "placed", inter, placed.block)
            }
            lastLooks = looks
            if (targets.size == 0) {
                lookWatcher.clear()
                return
            }
            // Per interaction: the distances its visual rows' is_looking_at conditions use (empty: none).
            val lookParams = HashMap<String?, List<Pair<String?, String?>>>()
            for (player in Bukkit.getOnlinePlayers()) {
                val viewer = Viewer.of(player)
                val world = viewer.world ?: continue
                // Looks first (holograms sit on the disguised height), and as far as the client sees NPCs.
                for (look in looks.values) handleLook(player, viewer, look)
                val watch = ArrayList<Pair<Target, List<Pair<String?, String?>>>>()
                for (target in targets.near(world.name, viewer.x, viewer.z, VISUAL_RANGE)) {
                    // Out of sight: nothing is drawn, and the end of the pass removes what was.
                    if (!viewer.near(target.location)) continue
                    draw(player, target, particleHandler, labels)
                    val params = lookParams.getOrPut(target.inter.interactionId) { lookingChecks(target.inter) }
                    if (params.isNotEmpty()) watch.add(target to params)
                }
                lookWatcher.watch(player, watch)
            }
        } catch (e: RuntimeException) {
            reportOnce("pass", e)
        } finally {
            hologramManager.endPass()
            displayManager.endPass()
            npcLooks.endPass()
            labels.endPass()
        }
    }

    /**
     * Draws one binding again for one player at once (the looked-at state changed): the NPC's
     * look first, then particles, holograms, displays and labels, as the pass does.
     */
    internal fun redraw(player: Player, target: Target) {
        val spot = LookRules.parseKey(target.key.key)
        if (spot is LookRules.Spot.Npc) lastLooks[spot.id]?.let { handleLook(player, Viewer.of(player), it) }
        draw(player, target, particleHandler, plugin.debugLabels)
    }

    /** The distances (parameters) of the is_looking_at conditions on the interaction's visual rows. */
    /** The distinct (value, parameter) pairs of the looking conditions on the interaction's visual rows. */
    private fun lookingChecks(inter: Interaction): List<Pair<String?, String?>> {
        val id = inter.interactionId
        val rows = inter.particles.map { ConditionType.PARTICLE to "$id:${it.particleId}" } +
            inter.holograms.map { ConditionType.HOLOGRAM to "$id:${it.hologramID}" } +
            inter.displays.map { ConditionType.DISPLAY to "$id:${it.displayID}" } +
            inter.npcLooks.map { ConditionType.NPCLOOK to "$id:${it.npcLookId}" }
        val out = LinkedHashSet<Pair<String?, String?>>()
        for ((type, typeId) in rows) {
            for (c in hub.conditionDAO.getConditions(type, typeId)) {
                if (LookRules.usesLooking(listOf(c.name))) out.add(c.value?.trim()?.ifEmpty { null } to c.parameter?.trim()?.ifEmpty { null })
            }
        }
        return out.toList()
    }

    /** One NPC's look for one player, when they are close enough to see the NPC at all. */
    private fun handleLook(player: Player, viewer: Viewer, look: LookTarget) {
        val at = look.entity.location
        if (viewer.world != at.world) return
        val dx = viewer.x - at.x
        val dz = viewer.z - at.z
        if (dx * dx + dz * dz > LOOK_RANGE * LOOK_RANGE) return
        try {
            npcLooks.handle(player, look.entity, look.npcId, look.key, look.inters)
        } catch (e: RuntimeException) {
            reportOnce("looks at " + look.key.key, e)
        }
    }

    /** A bound block or placed item (skipped in a world that isn't loaded). */
    private fun addBlock(targets: ChunkIndex<Target>, kind: String, inter: Interaction, location: Location) {
        val world = location.world ?: return
        val key = buildKey(location)
        targets.put(kind + "|" + inter.interactionId + "|" + key.key, world.name, location.x, location.z, Target(inter, location, false, key, 0.0))
    }

    /** A bound Citizens NPC where it stands now (skipped while it is not spawned). */
    private fun addNpc(targets: ChunkIndex<Target>, looks: MutableMap<Int, LookTarget>, inter: Interaction, npcId: Int) {
        val npc = CitizensAPI.getNPCRegistry().getById(npcId)
        if (npc == null || !npc.isSpawned || npc.entity == null) return
        val entity = npc.entity as? LivingEntity
        val at = npc.entity.location
        val key = InteractionKey("npc:$npcId")
        targets.put("npc|" + inter.interactionId + "|" + npcId, at.world.name, at.x, at.z,
            Target(inter, at, true, key, npc.entity.height, entity))
        if (entity != null && inter.npcLooks.isNotEmpty()) {
            looks.getOrPut(npcId) { LookTarget(npcId, entity, key, ArrayList()) }.inters.add(inter)
        }
    }

    /** Particles, holograms, displays and debug labels of one interaction at one place, for one player near it. */
    private fun draw(player: Player, target: Target, particleHandler: ParticleHandler, labels: DebugLabels) {
        val inter = target.inter
        // At an NPC each player gets their own copy, so nothing drawn below can move another's.
        val location = if (target.npc) target.location.clone() else target.location
        // A disguised NPC has the look's height for this player.
        val height = target.entity?.let { npcLooks.height(player, it.entityId) } ?: target.height
        try {
            particleHandler.spawnParticlesForPlayer(player, inter, location, target.npc, target.key)
            hologramManager.handleHolograms(player, inter, location, target.npc, target.key, height)
            displayManager.handleDisplays(player, inter, location, target.npc, target.key)
            labels.show(player, inter.interactionId!!, target.key, location, target.npc, height)
        } catch (e: RuntimeException) {
            reportOnce(inter.interactionId + " at " + target.key.key, e)
        }
    }

    /** Logs a drawing failure with its stack trace once per place and error, not once a second. */
    private fun reportOnce(where: String, e: RuntimeException) {
        if (reported.add("$where $e")) {
            plugin.logger.log(Level.WARNING, "[InteractionManager] Drawing $where failed", e)
        }
    }

    /** Debug mode's lines about a row that didn't run: which rule it has and each condition, met or not. */
    private fun skippedLines(
        player: Player,
        interactionId: String?,
        action: InteractionAction,
        conditionList: List<Condition>,
        key: InteractionKey?,
        values: Map<String, String>?,
    ): List<String> {
        val one = "one".equals(action.matchType, ignoreCase = true)
        val lines = ArrayList<String>()
        lines.add(DebugFormat.header("interaction", interactionId, "row " + action.actionId,
            if (one) "skipped: needs one of these, none is met" else "skipped: needs all of these"))
        for (condition in conditionList) {
            lines.add(DebugFormat.condition(condition.name, condition.value, condition.parameter,
                conditions.evaluate(player, condition, key, values), conditions.actual(player, condition, key, values)))
        }
        return lines
    }

    /**
     * Triggers an interaction for a player, evaluating conditions and
     * executing the resulting action lists.
     *
     * Each [InteractionAction] in the interaction is checked against
     * its associated [Condition] list. If the match type is
     * `"one"`, any passing condition is sufficient; otherwise all
     * conditions must pass. Actions whose conditions fail are skipped.
     * Action groups with behaviour `"continue"` allow subsequent groups
     * to also run; any other behaviour value stops processing after the first
     * passing group. Spell rows are skipped: they run only by [triggerBySpell].
     *
     * @param interactionId the ID of the interaction to trigger
     * @param player        the player who triggered the interaction
     * @param key           the [InteractionKey] scoping local cooldowns
     *                      (may be `null` for global triggers)
     */
    fun triggerInteraction(interactionId: String?, player: Player, key: InteractionKey?) {
        triggerInteraction(interactionId, player, key, null)
    }

    /**
     * A spell hit the interaction's block, NPC or placed item (spell locks, [SpellHits]):
     * its spell rows run for the caster, knowing the spell. An interaction without spell rows
     * (or that doesn't exist) does nothing.
     *
     * @param level the caster's level of the spell
     */
    fun triggerBySpell(interactionId: String?, caster: Player, key: InteractionKey?, spellId: String, spellName: String, level: Int) {
        if (!reactsToSpells(interactionId)) return
        triggerInteraction(interactionId, caster, key, SpellHits.values(spellId, spellName, level))
    }

    /** Whether the interaction has a spell row. */
    fun reactsToSpells(interactionId: String?): Boolean {
        val inter = getInteraction(interactionId) ?: return false
        return inter.actions.any { SpellHits.isSpellRow(rowConditions(interactionId, it)) }
    }

    private fun rowConditions(interactionId: String?, action: InteractionAction): List<Condition> =
        hub.conditionDAO.getConditions(ConditionType.INTERACTION, interactionId + ":" + action.actionId)

    /**
     * As [triggerInteraction]; `values` are the run's local values: a spell hit's
     * ([SpellHits.values]) runs only the spell rows, anything else (null) only the other rows.
     */
    private fun triggerInteraction(interactionId: String?, player: Player, bindingKey: InteractionKey?, values: Map<String, String>?) {
        val key = bindingKey?.forInteraction(interactionId)
        val inter = getInteraction(interactionId)
        if (inter == null) {
            player.sendMessage("§cThis is not configured correctly. Please message a Staff member.")
            return
        }
        QuestHooks.report(player, "interaction", "triggered", mapOf("interaction" to interactionId))

        val debug = plugin.debugMode
        val hitBy = SpellHits.spell(values)

        for (action in inter.actions) {
            val conditionList = rowConditions(interactionId, action)
            if (SpellHits.isSpellRow(conditionList) != (hitBy != null)) continue
            if (conditionList.isNotEmpty()) {
                val shouldRun = if ("one".equals(action.matchType, ignoreCase = true)) {
                    conditionList.any { conditions.evaluate(player, it, key, values) }
                } else {
                    conditionList.all { conditions.evaluate(player, it, key, values) }
                }

                if (!shouldRun) {
                    // Scheduled like the rows that run, so the debug lines keep the rows' order.
                    if (debug.isOn(player)) {
                        val lines = skippedLines(player, interactionId, action, conditionList, key, values)
                        Bukkit.getScheduler().runTask(plugin, Runnable { lines.forEach { debug.tell(player, it) } })
                    }
                    continue
                }
            }

            val detail = "row " + action.actionId + " (" + action.behaviour + ")" + (if (hitBy == null) "" else ", hit by spell $hitBy")
            Bukkit.getScheduler().runTask(plugin, Runnable {
                actionHandler.executeActions(player, action.actions, ActionHandler.SourceType.INTERACTION, interactionId, key, detail, values)
            })

            if (!"continue".equals(action.behaviour, ignoreCase = true)) break
        }
    }

    private companion object {
        /** How far the visuals reach: the displays' range, the furthest of them (holograms and labels end sooner). */
        const val VISUAL_RANGE_SQUARED = DisplayManager.RENDER_DISTANCE_SQUARED

        /** The same in blocks: which chunks around a player the pass looks at. */
        const val VISUAL_RANGE = 16.0

        /** How far NPC looks are kept: Spigot's default tracking range of players, the furthest NPCs are seen. */
        const val LOOK_RANGE = 128.0

        /** How often (ticks) the looked-at state is checked for a fast redraw. */
        const val LOOK_TICKS = 2L
        const val CLICK_COOLDOWN_MS = 250L

        /** Whether the interaction draws anything at all (placed items without visuals are skipped). */
        fun hasVisuals(inter: Interaction): Boolean =
            inter.particles.isNotEmpty() || inter.holograms.isNotEmpty() || inter.displays.isNotEmpty()
    }
}
