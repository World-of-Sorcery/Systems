package me.hektortm.wossystems.systems.interactions.npclook

import com.github.retrooper.packetevents.PacketEvents
import com.github.retrooper.packetevents.event.PacketListener
import com.github.retrooper.packetevents.event.PacketListenerPriority
import com.github.retrooper.packetevents.event.PacketSendEvent
import com.github.retrooper.packetevents.protocol.attribute.Attributes
import com.github.retrooper.packetevents.protocol.entity.data.EntityData
import com.github.retrooper.packetevents.protocol.packettype.PacketType
import com.github.retrooper.packetevents.protocol.player.Equipment
import com.github.retrooper.packetevents.protocol.player.EquipmentSlot
import com.github.retrooper.packetevents.protocol.player.TextureProperty
import com.github.retrooper.packetevents.protocol.player.User
import com.github.retrooper.packetevents.protocol.player.UserProfile
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerEntityEquipment
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerEntityMetadata
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerPlayerInfoRemove
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerSpawnEntity
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerTeams.NameTagVisibility
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerUpdateAttributes
import io.github.retrooper.packetevents.util.SpigotConversionUtil
import me.hektortm.wossystems.WoSSystems
import me.hektortm.wossystems.condition.ConditionType
import me.hektortm.wossystems.database.DAOHub
import me.hektortm.wossystems.systems.interactions.model.Interaction
import me.hektortm.wossystems.systems.interactions.model.InteractionKey
import me.hektortm.wossystems.systems.interactions.model.InteractionNpcLook
import me.hektortm.wossystems.text.ColorText
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer
import org.bukkit.Bukkit
import org.bukkit.Material
import org.bukkit.attribute.Attribute
import org.bukkit.entity.EntityType
import org.bukkit.entity.LivingEntity
import org.bukkit.entity.Player
import org.bukkit.event.EventHandler
import org.bukkit.event.Listener
import org.bukkit.event.player.PlayerChangedWorldEvent
import org.bukkit.event.player.PlayerQuitEvent
import org.bukkit.event.player.PlayerRespawnEvent
import org.bukkit.inventory.ItemStack
import org.bukkit.util.BoundingBox
import java.util.Optional
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import org.bukkit.inventory.EquipmentSlot as BukkitSlot

/**
 * Shows bound Citizens NPCs as another entity, per player: the real NPC stays, and the packets
 * about its entity id are rewritten for each player whose NPC look rows pass ("disguise", the
 * way LibsDisguises works). Driven by the interaction pass like the displays: [beginPass],
 * [handle] per player and NPC, [endPass] puts back what is no longer shown.
 *
 * @param resolve fills in a text's placeholders for a player at a binding (as holograms do)
 */
class NpcLookManager(
    private val hub: DAOHub,
    private val skins: NpcSkins,
    private val resolve: (String?, Player?, InteractionKey?) -> String?,
) : Listener {

    private val plugin = WoSSystems.getInstance()
    private val conditions = plugin.conditionHandler
    val disguises = Disguises()

    /** Problems already logged, so the log gets one line and not one per second. */
    private val warned: MutableSet<String> = ConcurrentHashMap.newKeySet()

    fun beginPass() = disguises.beginPass()

    /**
     * Works out how [npc] looks to [player] from the NPC look rows of every interaction bound
     * to it ([inters], in a fixed order; their looks stack like rows) and sends what changed.
     * No passing row: nothing here, and the end of the pass shows the real NPC again.
     */
    fun handle(player: Player, npc: LivingEntity, npcId: Int, key: InteractionKey, inters: List<Interaction>) {
        var look: NpcLookSettings? = null
        for (inter in inters) {
            val selected = NpcLookRules.select(inter.npcLooks) { passes(player, inter, it, key) } ?: continue
            look = look?.let { NpcLookRules.merge(it, selected) } ?: selected
        }
        if (look == null) {
            drop(player, npc.entityId)
            return
        }

        val realType = npc.type
        var type = realType
        if (look.type != null) {
            val resolved = LookTypes.resolve(look.type)
            if (resolved == null) {
                // The spec: an unknown or unsupported type skips the look (the player sees the real NPC).
                warn("npc $npcId", "has a look with type '${look.type}', which an NPC can't be shown as; the look is skipped")
                drop(player, npc.entityId)
                return
            }
            type = resolved
        }
        val nameText = look.name?.let { resolve(it, player, key) }
        val name = nameText?.let { ColorText.component(it) }
        val skin = if (type == EntityType.PLAYER) look.skin?.let { skins.get(it) } else null
        val fingerprint = NpcLookRules.fingerprint(look, "${type.name}<${realType.name}", nameText, skin?.key)

        val current = disguises.get(player.uniqueId, npc.entityId)
        if (current != null && current.fingerprint == fingerprint && current.entityUuid == npc.uniqueId) {
            disguises.touch(player.uniqueId, npc.entityId)
            return
        }

        // A player shape gets its own profile (skin, name) unless it only restyles a player NPC.
        val ownProfile = type == EntityType.PLAYER && (realType != EntityType.PLAYER || look.skin != null || look.name != null)
        val profile = if (ownProfile) {
            val lookName = name?.let { PlainTextComponentSerializer.plainText().serialize(it) }
            LookPackets.profile(npcId, NpcLookRules.profileName(lookName, ownName(npc), npcId), skin, ownTextures(npc))
        } else {
            null
        }
        val extras = LookTypes.extras(type)
        val sameType = type == realType && profile == null
        val (width, height) = if (type == realType && look.baby == null && look.scale == null) {
            npc.width to npc.height
        } else {
            LookTypes.size(npc.world, type, look.baby == true, look.scale ?: 1.0)
        }
        val d = Disguise(
            npcId = npcId, entityUuid = npc.uniqueId, realType = realType, type = type, look = look, name = name,
            fingerprint = fingerprint, extras = extras,
            metadata = LookMetadata.compose(LookTypes.currentData(npc), look, name, extras, sameType, full = true),
            equipment = equipment(npc, look, npcId), profile = profile,
            // A player shape's nameplate follows its own profile's name, so it always needs a team for the name rule.
            team = if (look.glowColor != null || profile != null) LookTeams.name(npc.entityId) else null,
            width = width, height = height,
        )

        val user = PacketEvents.getAPI().playerManager.getUser(player) ?: return
        val shownSpawn = current?.let { spawnKey(it) } ?: spawnKeyOf(realType, null)
        current?.team?.let { removeTeam(player, user, it, current, npc) }
        disguises.put(player.uniqueId, npc.entityId, d)
        if (spawnKey(d) != shownSpawn) {
            // The client must see a different entity: the listener rewrites the spawn that follows.
            for (p in LookPackets.infoBeforeRespawn(current?.profile, profile)) user.sendPacketSilently(p)
            player.hideEntity(plugin, npc)
            player.showEntity(plugin, npc)
            val old = current?.profile
            if (old != null && profile == null) user.sendPacketSilently(WrapperPlayServerPlayerInfoRemove(old.uuid))
        } else {
            sendLook(user, npc.entityId, d, current, npc)
        }
    }

    /** Ends a pass: every look no longer shown goes, and the player sees the real NPC again. */
    fun endPass() {
        for ((viewer, entityId, d) in disguises.endPass()) {
            val player = Bukkit.getPlayer(viewer) ?: continue
            safeUndo(player, entityId, d)
        }
    }

    /** The player's look at this NPC stopped passing: show the real NPC now. */
    private fun drop(player: Player, entityId: Int) {
        disguises.remove(player.uniqueId, entityId)?.let { safeUndo(player, entityId, it) }
    }

    private fun safeUndo(player: Player, entityId: Int, d: Disguise) {
        try {
            undo(player, entityId, d)
        } catch (e: RuntimeException) {
            warn("npc ${d.npcId}", "could not be shown as itself again: $e")
        }
    }

    /** The disguised height of the NPC for this player (holograms and labels sit on top of it), or null. */
    fun height(player: Player, entityId: Int): Double? = disguises.get(player.uniqueId, entityId)?.height

    /** The NPC's box as this player sees it: the look's width and height at its feet, else its own. */
    fun box(player: Player, npc: LivingEntity): BoundingBox {
        val d = disguises.get(player.uniqueId, npc.entityId) ?: return npc.boundingBox
        val at = npc.location
        val half = d.width / 2
        return BoundingBox(at.x - half, at.y, at.z - half, at.x + half, at.y + d.height, at.z + half)
    }

    /** A skin arrived: the next pass sends every look again (the fingerprints hold the skin). */
    fun skinReady() {
        for ((viewer, entityId, d) in disguises.all()) {
            if (d.type == EntityType.PLAYER) disguises.put(viewer, entityId, d.copy(fingerprint = ""))
        }
    }

    // ── what the client sees ──────────────────────────────────────────────────────────────

    private fun passes(player: Player, inter: Interaction, row: InteractionNpcLook, bindingKey: InteractionKey): Boolean {
        val key = bindingKey.forInteraction(inter.interactionId)
        val list = hub.conditionDAO.getConditions(ConditionType.NPCLOOK, inter.interactionId + ":" + row.npcLookId)
        if (list.isEmpty()) return true
        return if ("one".equals(row.matchType, ignoreCase = true)) {
            list.any { conditions.evaluate(player, it, key) }
        } else {
            conditions.checkConditions(player, list, key)
        }
    }

    /** The NPC's own name as its nameplate shows it: a player NPC's profile name, a mob's custom name. */
    private fun ownName(npc: LivingEntity): String? =
        if (npc is Player) npc.name else npc.customName()?.let { PlainTextComponentSerializer.plainText().serialize(it) }

    /** A player NPC's own skin (kept while the look's skin is not ready); null for anything else. */
    private fun ownTextures(npc: LivingEntity): TextureProperty? =
        (npc as? Player)?.playerProfile?.properties?.firstOrNull { it.name == "textures" }
            ?.let { TextureProperty("textures", it.value, it.signature) }

    /** What the spawn packet carries: a different key means destroy and spawn again. */
    private fun spawnKey(d: Disguise) = spawnKeyOf(d.type, d.profile)

    private fun spawnKeyOf(type: EntityType, profile: UserProfile?) =
        type.name + "|" + (profile?.let { p -> p.name + "|" + p.textureProperties.joinToString { it.value } } ?: "")

    /** The NPC's equipment in every slot, with the look's items over it. */
    private fun equipment(npc: LivingEntity, look: NpcLookSettings, npcId: Int): List<Equipment> {
        if (look.equipment.isEmpty()) return emptyList()
        val out = ArrayList<Equipment>()
        for ((slot, peSlot) in SLOTS) {
            val value = look.equipment[slot] ?: continue
            val item = if (value.startsWith("citem:")) {
                hub.citemDAO.getCitem(value.removePrefix("citem:"))
            } else {
                Material.matchMaterial(value)?.takeIf { it.isItem }?.let { ItemStack(it) }
            }
            if (item == null) {
                warn("npc $npcId", "has a look with the unknown item '$value' ($slot)")
                continue
            }
            out.add(Equipment(peSlot, SpigotConversionUtil.fromBukkitItemStack(item)))
        }
        return out
    }

    /** The NPC's own equipment in every slot (sent when a look stops showing other items). */
    private fun realEquipment(npc: LivingEntity): List<Equipment> {
        val eq = npc.equipment ?: return emptyList()
        return SLOTS.values.map { pe ->
            val bukkit = when (pe) {
                EquipmentSlot.MAIN_HAND -> BukkitSlot.HAND
                EquipmentSlot.OFF_HAND -> BukkitSlot.OFF_HAND
                EquipmentSlot.HELMET -> BukkitSlot.HEAD
                EquipmentSlot.CHEST_PLATE -> BukkitSlot.CHEST
                EquipmentSlot.LEGGINGS -> BukkitSlot.LEGS
                else -> BukkitSlot.FEET
            }
            Equipment(pe, SpigotConversionUtil.fromBukkitItemStack(eq.getItem(bukkit)))
        }
    }

    private fun realScale(npc: LivingEntity): Double = npc.getAttribute(Attribute.SCALE)?.value ?: 1.0

    /** The look's data, items, size and team over what the client already has (same entity). */
    private fun sendLook(user: User, entityId: Int, d: Disguise, old: Disguise?, npc: LivingEntity) {
        user.sendPacketSilently(WrapperPlayServerEntityMetadata(entityId, d.metadata))
        // Items and size also when the last look had some, so the NPC's own come back.
        if (d.equipment.isNotEmpty() || old?.equipment?.isNotEmpty() == true) {
            val items = LookPackets.mergeEquipment(realEquipment(npc), d.equipment)
            if (items.isNotEmpty()) user.sendPacketSilently(WrapperPlayServerEntityEquipment(entityId, items))
        }
        if (d.look.scale != null || old?.look?.scale != null) user.sendPacketSilently(LookPackets.scale(entityId, d.look.scale ?: realScale(npc)))
        d.team?.let { user.sendPacketSilently(LookTeams.create(it, d.look.glowColor, nameTag(user, d, npc), teamEntry(d, npc))) }
    }

    /** Who the team holds: a player entity by its profile name, anything else by its UUID. */
    private fun teamEntry(d: Disguise, npc: LivingEntity): String = when {
        d.profile != null -> d.profile.name
        d.type == EntityType.PLAYER -> npc.name
        else -> npc.uniqueId.toString()
    }

    private fun nameTag(user: User, d: Disguise, npc: LivingEntity): NameTagVisibility {
        val viewer = Bukkit.getPlayer(user.uuid)
        if (d.profile != null) {
            // The real NPC's own rule: a player NPC's team (Citizens hides names that way), a mob's name visibility.
            val realShown = if (d.realType == EntityType.PLAYER) {
                viewer == null || LookTeams.nameTag(viewer, npc.name) != NameTagVisibility.NEVER
            } else {
                npc.isCustomNameVisible
            }
            val shown = NpcLookRules.nameTagShown(d.look.nameVisible, d.name != null, realShown)
            return if (shown) NameTagVisibility.ALWAYS else NameTagVisibility.NEVER
        }
        return viewer?.let { LookTeams.nameTag(it, teamEntry(d, npc)) } ?: NameTagVisibility.ALWAYS
    }

    private fun removeTeam(player: Player, user: User, team: String, d: Disguise, npc: LivingEntity?) {
        user.sendPacketSilently(LookTeams.remove(team))
        if (npc != null) LookTeams.restore(player, teamEntry(d, npc))?.let { user.sendPacketSilently(it) }
    }

    /** Shows the real NPC to the player again. */
    private fun undo(player: Player, entityId: Int, d: Disguise) {
        val user = PacketEvents.getAPI().playerManager.getUser(player) ?: return
        // Null when the NPC is gone or was spawned again under a new id (Citizens keeps its UUID):
        // then its team entry is not put back here (a new spawn joins its teams again).
        val npc = (Bukkit.getEntity(d.entityUuid) as? LivingEntity)?.takeIf { it.isValid && it.entityId == entityId }
        d.team?.let { removeTeam(player, user, it, d, npc) }
        if (npc == null) {
            removeInfo(player, user, d, entityId)
            return
        }
        if (!d.sameType) {
            player.hideEntity(plugin, npc)
            player.showEntity(plugin, npc)
            removeInfo(player, user, d, entityId)
            return
        }
        user.sendPacketSilently(WrapperPlayServerEntityMetadata(entityId, LookTypes.currentData(npc)))
        if (d.equipment.isNotEmpty()) user.sendPacketSilently(WrapperPlayServerEntityEquipment(entityId, realEquipment(npc)))
        if (d.look.scale != null) user.sendPacketSilently(LookPackets.scale(entityId, realScale(npc)))
    }

    /** Drops the look's player-info entry, unless the NPC's next entity (after a respawn) still uses it. */
    private fun removeInfo(player: Player, user: User, d: Disguise, entityId: Int) {
        val profile = d.profile ?: return
        if (disguises.profileInUse(player.uniqueId, profile.uuid, entityId)) return
        user.sendPacketSilently(WrapperPlayServerPlayerInfoRemove(profile.uuid))
    }

    /** Drops a player's looks without sending anything but the team and profile clean-up. */
    private fun forget(player: Player) {
        val user = PacketEvents.getAPI().playerManager.getUser(player)
        for ((_, d) in disguises.forget(player.uniqueId)) {
            if (user == null) continue
            d.team?.let { removeTeam(player, user, it, d, Bukkit.getEntity(d.entityUuid) as? LivingEntity) }
            d.profile?.let { user.sendPacketSilently(WrapperPlayServerPlayerInfoRemove(it.uuid)) }
        }
    }

    @EventHandler
    fun onQuit(event: PlayerQuitEvent) {
        disguises.forget(event.player.uniqueId)
    }

    @EventHandler
    fun onRespawn(event: PlayerRespawnEvent) = forget(event.player)

    @EventHandler
    fun onWorldChange(event: PlayerChangedWorldEvent) = forget(event.player)

    // ── the packet listener (netty threads) ─────────────────────────────────────────────

    /** Rewrites the packets about disguised NPCs for each player who sees them disguised. */
    fun listen() {
        PacketEvents.getAPI().eventManager.registerListener(object : PacketListener {
            override fun onPacketSend(event: PacketSendEvent) {
                val type = event.packetType
                if (type != PacketType.Play.Server.SPAWN_ENTITY && type != PacketType.Play.Server.ENTITY_METADATA &&
                    type != PacketType.Play.Server.ENTITY_EQUIPMENT && type != PacketType.Play.Server.UPDATE_ATTRIBUTES
                ) return
                val viewer = event.user?.uuid ?: return
                try {
                    rewrite(event, viewer)
                } catch (e: RuntimeException) {
                    warn("packets", "could not be rewritten: $e")
                }
            }
        }, PacketListenerPriority.NORMAL)
    }

    private fun rewrite(event: PacketSendEvent, viewer: UUID) {
        when (event.packetType) {
            PacketType.Play.Server.SPAWN_ENTITY -> {
                val w = WrapperPlayServerSpawnEntity(event)
                val d = disguises.get(viewer, w.entityId) ?: return
                val user = event.user
                val id = w.entityId
                if (d.sameType) {
                    // The spawn itself is right; the server's own data and items after it lack the look
                    // (only non-default data is sent, the look's slots are filtered): send the look again.
                    event.tasksAfterSend.add(Runnable { resendLater(user, id, d) })
                    return
                }
                w.entityType = LookTypes.packetType(d.type)
                d.profile?.let { w.uuid = Optional.of(it.uuid) }
                w.data = 0
                event.markForReEncode(true)
                // After the spawn is out: the look's data, items, size and team.
                event.tasksAfterSend.add(Runnable {
                    for (p in LookPackets.afterSpawn(id, d, d.metadata, emptyList())) user.sendPacketSilently(p)
                    d.team?.let { sendTeamLater(user, d) }
                })
            }
            PacketType.Play.Server.ENTITY_METADATA -> {
                val w = WrapperPlayServerEntityMetadata(event)
                val d = disguises.get(viewer, w.entityId) ?: return
                val out: List<EntityData<*>> = LookMetadata.compose(w.entityMetadata, d.look, d.name, d.extras, d.sameType, full = false)
                if (out.isEmpty()) {
                    event.isCancelled = true
                } else {
                    w.entityMetadata = out
                    event.markForReEncode(true)
                }
            }
            PacketType.Play.Server.ENTITY_EQUIPMENT -> {
                val w = WrapperPlayServerEntityEquipment(event)
                val d = disguises.get(viewer, w.entityId) ?: return
                if (d.equipment.isEmpty()) return
                val taken = d.equipment.map { it.slot }.toSet()
                val left = w.equipment.filter { it.slot !in taken }
                if (left.isEmpty()) {
                    event.isCancelled = true
                } else {
                    w.equipment = left
                    event.markForReEncode(true)
                }
            }
            PacketType.Play.Server.UPDATE_ATTRIBUTES -> {
                val w = WrapperPlayServerUpdateAttributes(event)
                val d = disguises.get(viewer, w.entityId) ?: return
                if (!d.sameType) {
                    // The real type's attributes may not exist on the shown one.
                    event.isCancelled = true
                    return
                }
                val scale = d.look.scale ?: return
                w.properties = w.properties.map {
                    if (it.attribute.name.key == "scale") WrapperPlayServerUpdateAttributes.Property(Attributes.SCALE, scale, emptyList()) else it
                }
                event.markForReEncode(true)
            }
            else -> Unit
        }
    }

    /**
     * A same-type look after a spawn: built on the main thread from the NPC's data now (not the
     * snapshot taken when the look was made), with its items over the NPC's own, its size and team.
     */
    private fun resendLater(user: User, entityId: Int, d: Disguise) {
        Bukkit.getScheduler().runTask(plugin, Runnable {
            val npc = Bukkit.getEntity(d.entityUuid) as? LivingEntity ?: return@Runnable
            if (npc.entityId != entityId || disguises.get(user.uuid, entityId) != d) return@Runnable
            val data = LookMetadata.compose(LookTypes.currentData(npc), d.look, d.name, d.extras, sameType = true, full = true)
            for (p in LookPackets.afterSpawn(entityId, d, data, realEquipment(npc))) user.sendPacketSilently(p)
            d.team?.let { user.sendPacketSilently(LookTeams.create(it, d.look.glowColor, nameTag(user, d, npc), teamEntry(d, npc))) }
        })
    }

    /** The team packet needs the server's scoreboard: built on the main thread, sent from there. */
    private fun sendTeamLater(user: User, d: Disguise) {
        Bukkit.getScheduler().runTask(plugin, Runnable {
            val npc = Bukkit.getEntity(d.entityUuid) as? LivingEntity ?: return@Runnable
            if (disguises.get(user.uuid, npc.entityId) != d) return@Runnable
            user.sendPacketSilently(LookTeams.create(d.team!!, d.look.glowColor, nameTag(user, d, npc), teamEntry(d, npc)))
        })
    }

    private fun warn(what: String, problem: String) {
        if (warned.add("$what $problem")) plugin.logger.warning("[NPC looks] $what $problem")
    }

    companion object {
        /** A look's slot names → the packet's slots. */
        private val SLOTS = linkedMapOf(
            "mainhand" to EquipmentSlot.MAIN_HAND,
            "offhand" to EquipmentSlot.OFF_HAND,
            "head" to EquipmentSlot.HELMET,
            "chest" to EquipmentSlot.CHEST_PLATE,
            "legs" to EquipmentSlot.LEGGINGS,
            "feet" to EquipmentSlot.BOOTS,
        )

    }
}
