package me.hektortm.wossystems.systems.interactions

import com.github.retrooper.packetevents.PacketEvents
import com.github.retrooper.packetevents.event.PacketListener
import com.github.retrooper.packetevents.event.PacketListenerPriority
import com.github.retrooper.packetevents.event.PacketReceiveEvent
import com.github.retrooper.packetevents.protocol.entity.type.EntityTypes
import com.github.retrooper.packetevents.protocol.packettype.PacketType
import com.github.retrooper.packetevents.protocol.player.InteractionHand
import com.github.retrooper.packetevents.protocol.player.User
import com.github.retrooper.packetevents.util.Vector3d
import com.github.retrooper.packetevents.wrapper.PacketWrapper
import com.github.retrooper.packetevents.wrapper.play.client.WrapperPlayClientInteractEntity
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerDestroyEntities
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerEntityMetadata
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerEntityTeleport
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerSpawnEntity
import me.hektortm.wossystems.WoSSystems
import me.hektortm.wossystems.condition.ConditionHandler
import me.hektortm.wossystems.condition.ConditionType
import me.hektortm.wossystems.database.DAOHub
import me.hektortm.wossystems.systems.interactions.DisplayRules.Box
import me.hektortm.wossystems.systems.interactions.DisplaySettings.Kind
import me.hektortm.wossystems.systems.interactions.model.Interaction
import me.hektortm.wossystems.systems.interactions.model.InteractionDisplay
import me.hektortm.wossystems.systems.interactions.model.InteractionKey
import org.bukkit.Bukkit
import org.bukkit.Location
import org.bukkit.entity.Player
import org.bukkit.event.EventHandler
import org.bukkit.event.Listener
import org.bukkit.event.player.PlayerChangedWorldEvent
import org.bukkit.event.player.PlayerRespawnEvent
import java.util.Optional
import java.util.UUID
import java.util.concurrent.atomic.AtomicInteger

/**
 * The display entities of interactions: block, item and custom item displays
 * shown at every block and NPC an interaction is bound to. They exist only as
 * packets, per player, like the holograms.
 *
 * [handleDisplays] runs once a second from the interaction task and
 * decides what a player sees; [tick] runs every second tick and sends
 * animation keyframes and checks who walked into a display. A display that can
 * be clicked gets an invisible "interaction" entity as its hitbox (a display
 * entity has none); the click arrives as a packet. Everything else runs on
 * the main thread. The maths is in [DisplayRules], what a display shows in [DisplayLooks].
 */
class DisplayManager(private val hub: DAOHub, private val interactions: InteractionManager) : Listener {

    /** One display entity a player currently sees; `hitboxId` is its click hitbox, 0 without one. */
    private data class Shown(val entityId: Int, val hitboxId: Int, val settings: DisplaySettings, val interval: Int, val touchKey: String)

    /** What a player sees at one binding (a block or an NPC) of one interaction. */
    private class Binding(
        val interactionId: String?,
        val key: InteractionKey?,
        val fingerprint: String,
        val shown: List<Shown>,
        anchor: Location,
    ) {
        var x: Double = anchor.x
        var y: Double = anchor.y
        var z: Double = anchor.z
    }

    private val conditionHandler: ConditionHandler = WoSSystems.getInstance().conditionHandler
    private val looks = DisplayLooks(hub) { display, problem -> warnOnce(display, problem) }

    /** player → (binding key → what is shown there). */
    private val active = HashMap<UUID, MutableMap<String, Binding>>()

    /** player → the touch boxes they are standing in. */
    private val inside = HashMap<UUID, MutableSet<String>>()

    /** The bindings seen in the current pass of the interaction task; the rest is stale. */
    private val visited = HashSet<String>()

    /** Displays already reported as unreadable, so the log gets one line and not one per second. */
    private val warned = HashSet<String>()

    // Holograms count up from 1,000,000; displays stay clear of them.
    private val entityIdCounter = AtomicInteger(FIRST_ENTITY_ID)

    /** player → when they last clicked a display. */
    private val lastClick = HashMap<UUID, Long>()

    /** The animation clock, shared by all players so everyone sees the same phase. */
    private var clock: Long = 0

    // ── once a second: what does the player see ────────────────────────────────

    /** Starts a pass of the interaction task. */
    fun beginPass() {
        visited.clear()
    }

    /**
     * Shows, updates or removes the displays of one interaction at one binding
     * for one player. `location` is the bound block or the NPC's position.
     */
    fun handleDisplays(player: Player, inter: Interaction, location: Location, npc: Boolean, key: InteractionKey) {
        val bindingKey = inter.interactionId + "|" + key.key
        visited.add(player.uniqueId.toString() + "|" + bindingKey)

        var current = binding(player, bindingKey)
        val displays = inter.displays
        val near = displays.isNotEmpty() &&
            player.world == location.world &&
            player.location.distanceSquared(location) <= RENDER_DISTANCE_SQUARED
        if (!near) {
            if (current != null) remove(player, bindingKey)
            return
        }

        val anchor = DisplayRules.anchor(npc, location.x, location.y, location.z)
            .let { Location(location.world, it.x, it.y, it.z) }
        val visible = visibleDisplays(player, inter, key)
        val fingerprint = fingerprint(visible)

        if (current != null && current.fingerprint != fingerprint) {
            remove(player, bindingKey)
            current = null
        }
        if (current == null) {
            spawn(player, inter.interactionId, key, bindingKey, visible, fingerprint, anchor)
        } else if (current.x != anchor.x || current.y != anchor.y || current.z != anchor.z) {
            move(player, current, anchor)
        }
    }

    /** Ends a pass: whatever was not visited (unbound, deleted, player gone) is removed. */
    fun endPass() {
        for ((uuid, bindings) in active) {
            val player = Bukkit.getPlayer(uuid)
            val inside = inside[uuid]
            val it = bindings.entries.iterator()
            while (it.hasNext()) {
                val e = it.next()
                if (visited.contains(uuid.toString() + "|" + e.key)) continue
                if (player != null) destroy(player, e.value)
                forget(inside, e.value)
                it.remove()
            }
        }
    }

    /** The displays whose conditions pass, in order; "break" stops after the first one shown. */
    private fun visibleDisplays(player: Player, inter: Interaction, bindingKey: InteractionKey): List<InteractionDisplay> {
        val key = bindingKey.forInteraction(inter.interactionId)
        val result = ArrayList<InteractionDisplay>()
        for (display in inter.displays) {
            val conditions = hub.conditionDAO.getConditions(ConditionType.DISPLAY, inter.interactionId + ":" + display.displayID)
            if (conditions.isNotEmpty()) {
                val passes = if ("one".equals(display.matchType, ignoreCase = true)) {
                    conditions.any { conditionHandler.evaluate(player, it, key) }
                } else {
                    conditionHandler.checkConditions(player, conditions, key)
                }
                if (!passes) continue
            }
            result.add(display)
            if ("break".equals(display.behaviour, ignoreCase = true)) break
        }
        return result
    }

    /** Which displays are shown and with which settings; a change means removing and drawing again. */
    private fun fingerprint(displays: List<InteractionDisplay>): String {
        val sb = StringBuilder()
        for (d in displays) sb.append(d.displayID).append('#').append(d.rawSettings).append(';')
        return sb.toString()
    }

    private fun spawn(
        player: Player,
        interactionId: String?,
        key: InteractionKey,
        bindingKey: String,
        displays: List<InteractionDisplay>,
        fingerprint: String,
        anchor: Location,
    ) {
        val user = user(player) ?: return

        val shown = ArrayList<Shown>()
        for (display in displays) {
            val s = display.settings
            val name = interactionId + ":" + display.displayID
            val content = looks.content(player, s, name) ?: continue

            val entityId = entityIdCounter.incrementAndGet()
            val o = s.offset
            try {
                user.sendPacket(WrapperPlayServerSpawnEntity(
                    entityId, Optional.of(UUID.randomUUID()),
                    if (s.kind == Kind.BLOCK) EntityTypes.BLOCK_DISPLAY else EntityTypes.ITEM_DISPLAY,
                    Vector3d(anchor.x + o.x, anchor.y + o.y, anchor.z + o.z),
                    s.pitch, s.yaw, 0f, 0, Optional.empty()))
                send(user, WrapperPlayServerEntityMetadata(entityId, looks.metadata(s, content, clock)))
            } catch (e: RuntimeException) {
                warnOnce(name, "could not be sent: $e")
                continue
            }
            val hitboxId = if (s.touch.click) spawnHitbox(user, s, anchor.x + o.x, anchor.y + o.y, anchor.z + o.z) else 0
            shown.add(Shown(entityId, hitboxId, s, DisplayRules.keyframeInterval(s), bindingKey + "|" + display.displayID))
        }
        active.computeIfAbsent(player.uniqueId) { HashMap() }[bindingKey] = Binding(interactionId, key, fingerprint, shown, anchor)
    }

    /** The invisible entity a player clicks: as big as the touch box, standing where it is. Returns its id. */
    private fun spawnHitbox(user: User, s: DisplaySettings, x: Double, y: Double, z: Double): Int {
        val id = entityIdCounter.incrementAndGet()
        send(user, WrapperPlayServerSpawnEntity(id, Optional.of(UUID.randomUUID()), EntityTypes.INTERACTION,
            hitboxPosition(s, x, y, z), 0f, 0f, 0f, 0, Optional.empty()))
        send(user, WrapperPlayServerEntityMetadata(id, looks.hitbox(s)))
        return id
    }

    /** The NPC walked: slide its displays after it. */
    private fun move(player: Player, binding: Binding, anchor: Location) {
        binding.x = anchor.x
        binding.y = anchor.y
        binding.z = anchor.z
        val user = user(player) ?: return
        for (shown in binding.shown) {
            val o = shown.settings.offset
            send(user, WrapperPlayServerEntityTeleport(shown.entityId,
                Vector3d(binding.x + o.x, binding.y + o.y, binding.z + o.z),
                shown.settings.yaw, shown.settings.pitch, false))
            if (shown.hitboxId != 0) {
                send(user, WrapperPlayServerEntityTeleport(shown.hitboxId,
                    hitboxPosition(shown.settings, binding.x + o.x, binding.y + o.y, binding.z + o.z), 0f, 0f, false))
            }
        }
    }

    // ── every second tick: animation and touch ─────────────────────────────────

    /** Sends the animation keyframes that are due and runs interactions for players who walked into a display. */
    fun tick() {
        clock += TICK_STEP
        for ((uuid, bindings) in active) {
            val player = Bukkit.getPlayer(uuid) ?: continue
            val user = user(player)
            val bb = player.boundingBox
            val playerBox = Box(bb.minX, bb.minY, bb.minZ, bb.maxX, bb.maxY, bb.maxZ)
            val inside = inside.computeIfAbsent(uuid) { HashSet() }

            // A copy: a triggered interaction may change what the player sees.
            for (binding in ArrayList(bindings.values)) {
                for (shown in binding.shown) {
                    if (user != null && shown.interval > 0 && clock % shown.interval == 0L) keyframe(user, shown)
                    if (shown.settings.touch.walk) touch(player, inside, binding, shown, playerBox)
                }
            }
        }
    }

    /** Tells the client where the display should be one interval from now; it moves there smoothly. */
    private fun keyframe(user: User, shown: Shown) {
        send(user, WrapperPlayServerEntityMetadata(shown.entityId, looks.keyframe(shown.settings, clock, shown.interval)))
    }

    private fun touch(player: Player, inside: MutableSet<String>, binding: Binding, shown: Shown, playerBox: Box) {
        val o = shown.settings.offset
        val box = DisplayRules.touchBox(shown.settings, binding.x + o.x, binding.y + o.y, binding.z + o.z)
        if (DisplayRules.entered(inside, shown.touchKey, box.overlaps(playerBox))) {
            interactions.triggerInteraction(binding.interactionId, player, binding.key)
        }
    }

    // ── clicking ───────────────────────────────────────────────────────────────

    /** Starts listening for clicks on display hitboxes. */
    fun listenForClicks() {
        val api = PacketEvents.getAPI() ?: return
        api.eventManager.registerListener(object : PacketListener {
            override fun onPacketReceive(event: PacketReceiveEvent) {
                if (event.packetType !== PacketType.Play.Client.INTERACT_ENTITY) return
                val packet = WrapperPlayClientInteractEntity(event)
                val entityId = packet.entityId
                if (entityId <= FIRST_ENTITY_ID) return
                // A right-click arrives as "interact at" and "interact", once per hand: count one of them.
                val counts = packet.action == WrapperPlayClientInteractEntity.InteractAction.ATTACK ||
                    (packet.action == WrapperPlayClientInteractEntity.InteractAction.INTERACT && packet.hand == InteractionHand.MAIN_HAND)
                val uuid = event.user.uuid
                if (!counts || uuid == null) return
                // Packets arrive off the main thread; everything here is main-thread state.
                Bukkit.getScheduler().runTask(WoSSystems.getInstance(), Runnable { clicked(uuid, entityId) })
            }
        }, PacketListenerPriority.NORMAL)
    }

    /** A player clicked the entity with this id: if it is the hitbox of a display they see, run its interaction. */
    private fun clicked(uuid: UUID, entityId: Int) {
        val player = Bukkit.getPlayer(uuid)
        val bindings = active[uuid]
        if (player == null || bindings == null) return
        for (binding in bindings.values) {
            for (shown in binding.shown) {
                if (shown.hitboxId != entityId) continue
                val now = System.currentTimeMillis()
                val last = lastClick.put(uuid, now)
                if (last == null || now - last >= CLICK_COOLDOWN_MS) {
                    interactions.triggerInteraction(binding.interactionId, player, binding.key)
                }
                return
            }
        }
    }

    // ── removing ───────────────────────────────────────────────────────────────

    // The client forgets every entity when it respawns or changes world; forget
    // them here too, so the next pass draws them again.
    @EventHandler
    fun onRespawn(event: PlayerRespawnEvent) {
        removeAllDisplays(event.player)
    }

    @EventHandler
    fun onWorldChange(event: PlayerChangedWorldEvent) {
        removeAllDisplays(event.player)
    }

    /** Removes everything a player sees (on quit and when the plugin stops). */
    fun removeAllDisplays(player: Player) {
        val bindings = active.remove(player.uniqueId)
        inside.remove(player.uniqueId)
        lastClick.remove(player.uniqueId)
        if (bindings == null) return
        for (binding in bindings.values) destroy(player, binding)
    }

    private fun remove(player: Player, bindingKey: String) {
        val binding = active[player.uniqueId]?.remove(bindingKey) ?: return
        destroy(player, binding)
        forget(inside[player.uniqueId], binding)
    }

    /** A display that is gone can be walked into again once it is back. */
    private fun forget(inside: MutableSet<String>?, binding: Binding) {
        if (inside == null) return
        for (shown in binding.shown) inside.remove(shown.touchKey)
    }

    private fun destroy(player: Player, binding: Binding) {
        val user = user(player)
        if (user == null || binding.shown.isEmpty()) return
        val ids = binding.shown.flatMap { s -> if (s.hitboxId == 0) listOf(s.entityId) else listOf(s.entityId, s.hitboxId) }.toIntArray()
        send(user, WrapperPlayServerDestroyEntities(*ids))
    }

    // ── helpers ────────────────────────────────────────────────────────────────

    private fun binding(player: Player, bindingKey: String): Binding? = active[player.uniqueId]?.get(bindingKey)

    private fun user(player: Player): User? = Packets.user(player)

    private fun send(user: User, packet: PacketWrapper<*>) {
        try {
            user.sendPacket(packet)
        } catch (e: RuntimeException) {
            WoSSystems.getInstance().logger.warning("[Displays] A packet could not be sent: $e")
        }
    }

    private fun warnOnce(display: String, problem: String) {
        if (warned.add("$display $problem")) {
            WoSSystems.getInstance().logger.warning("[Displays] Display $display $problem")
        }
    }

    companion object {
        const val RENDER_DISTANCE_SQUARED = 16.0 * 16.0

        /** How often [tick] runs, in ticks. */
        const val TICK_STEP = 2

        /** Two clicks of one player closer together than this count as one (a right-click arrives several times). */
        private const val CLICK_COOLDOWN_MS = 250L
        private const val FIRST_ENTITY_ID = 2_000_000

        /** An interaction entity stands on the middle of its box's floor. */
        private fun hitboxPosition(s: DisplaySettings, x: Double, y: Double, z: Double): Vector3d {
            val box = DisplayRules.touchBox(s, x, y, z)
            return Vector3d((box.minX + box.maxX) / 2, box.minY, (box.minZ + box.maxZ) / 2)
        }
    }
}
