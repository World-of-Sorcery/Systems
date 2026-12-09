package me.hektortm.wossystems.systems.interactions.npclook

import com.github.retrooper.packetevents.protocol.attribute.Attributes
import com.github.retrooper.packetevents.protocol.entity.data.EntityData
import com.github.retrooper.packetevents.protocol.player.Equipment
import com.github.retrooper.packetevents.protocol.player.EquipmentSlot
import com.github.retrooper.packetevents.protocol.player.GameMode
import com.github.retrooper.packetevents.protocol.player.TextureProperty
import com.github.retrooper.packetevents.protocol.player.UserProfile
import com.github.retrooper.packetevents.wrapper.PacketWrapper
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerEntityEquipment
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerEntityMetadata
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerPlayerInfoRemove
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerPlayerInfoUpdate
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerUpdateAttributes
import java.util.EnumSet
import java.util.UUID

/** The packets a disguise is made of, built without a server (so they can be tested). */
internal object LookPackets {

    /**
     * What follows the spawn of a disguised NPC, same type or not: the look's [metadata], its
     * items over the NPC's [real] ones, and its size. The team goes separately (main thread).
     */
    fun afterSpawn(entityId: Int, d: Disguise, metadata: List<EntityData<*>>, real: List<Equipment>): List<PacketWrapper<*>> {
        val out = ArrayList<PacketWrapper<*>>()
        out.add(WrapperPlayServerEntityMetadata(entityId, metadata))
        if (d.equipment.isNotEmpty()) out.add(WrapperPlayServerEntityEquipment(entityId, mergeEquipment(real, d.equipment)))
        d.look.scale?.let { out.add(scale(entityId, it)) }
        return out
    }

    /**
     * The player-info packets to send before a player shape is spawned again. The client keeps
     * the first entry of a UUID and ignores a second ADD, so a changed name or skin must remove
     * the old entry first; otherwise the old one would show until a relog.
     */
    fun infoBeforeRespawn(old: UserProfile?, new: UserProfile?): List<PacketWrapper<*>> {
        if (new == null) return emptyList()
        val out = ArrayList<PacketWrapper<*>>()
        if (old != null && !sameProfile(old, new)) out.add(WrapperPlayServerPlayerInfoRemove(old.uuid))
        out.add(addInfo(new))
        return out
    }

    fun addInfo(profile: UserProfile) = WrapperPlayServerPlayerInfoUpdate(
        EnumSet.of(WrapperPlayServerPlayerInfoUpdate.Action.ADD_PLAYER, WrapperPlayServerPlayerInfoUpdate.Action.UPDATE_LISTED),
        WrapperPlayServerPlayerInfoUpdate.PlayerInfo(profile, false, 0, GameMode.SURVIVAL, null, null),
    )

    private fun sameProfile(a: UserProfile, b: UserProfile) =
        a.uuid == b.uuid && a.name == b.name &&
            a.textureProperties.map { it.value to it.signature } == b.textureProperties.map { it.value to it.signature }

    /**
     * The made-up profile of a player-shaped look: a version-2 UUID like Citizens' NPCs (never a
     * real account, one per NPC), [name], and the look's [skin] — or, while that is not ready,
     * the NPC's [own] textures (a player NPC keeps its skin; anything else gets the default).
     */
    fun profile(npcId: Int, name: String, skin: SignedSkin?, own: TextureProperty?): UserProfile {
        val bytes = UUID.nameUUIDFromBytes("wos-npc-look:$npcId".toByteArray())
        val uuid = UUID(bytes.mostSignificantBits and 0xF000L.inv() or 0x2000L, bytes.leastSignificantBits)
        val textures = skin?.let { TextureProperty("textures", it.value, it.signature) } ?: own
        return UserProfile(uuid, name, listOfNotNull(textures))
    }

    fun mergeEquipment(real: List<Equipment>, look: List<Equipment>): List<Equipment> {
        val bySlot = LinkedHashMap<EquipmentSlot, Equipment>()
        for (e in real) bySlot[e.slot] = e
        for (e in look) bySlot[e.slot] = e
        return bySlot.values.toList()
    }

    fun scale(entityId: Int, value: Double) = WrapperPlayServerUpdateAttributes(
        entityId, listOf(WrapperPlayServerUpdateAttributes.Property(Attributes.SCALE, value, emptyList())),
    )
}
