package me.hektortm.wossystems.systems.interactions.npclook

import com.github.retrooper.packetevents.protocol.entity.data.EntityData
import com.github.retrooper.packetevents.protocol.entity.data.EntityDataTypes
import com.github.retrooper.packetevents.protocol.player.Equipment
import com.github.retrooper.packetevents.protocol.player.EquipmentSlot
import com.github.retrooper.packetevents.protocol.player.TextureProperty
import com.github.retrooper.packetevents.protocol.player.UserProfile
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerEntityEquipment
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerEntityMetadata
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerPlayerInfoRemove
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerPlayerInfoUpdate
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerUpdateAttributes
import me.hektortm.wossystems.util.PacketEventsTestApi
import org.assertj.core.api.Assertions.assertThat
import org.bukkit.entity.EntityType
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.Test
import java.util.UUID

/** The packets a disguise sends around a (re)spawn, and the made-up profile of a player shape. */
class LookPacketsTest {

    companion object {
        @JvmStatic
        @BeforeAll
        fun api() = PacketEventsTestApi.install()
    }

    private fun d(look: NpcLookSettings, equipment: List<Equipment> = emptyList(), type: EntityType = EntityType.VILLAGER) = Disguise(
        npcId = 4, entityUuid = UUID.randomUUID(), realType = EntityType.VILLAGER, type = type,
        look = look, name = null, fingerprint = "f",
        extras = LookMetadata.Extras(16, LookMetadata.Kind.VILLAGER), metadata = emptyList(), equipment = equipment,
        profile = null, team = null, width = 0.6, height = 1.95,
    )

    private val glowData = listOf(EntityData(0, EntityDataTypes.BYTE, 0x40.toByte()))
    // PacketEvents item stacks need a running server (netty buffers); only the slots matter here.
    private val helmet = Equipment(EquipmentSlot.HELMET, null)
    private val sword = Equipment(EquipmentSlot.MAIN_HAND, null)

    /** C2: a same-type look (glow, items, size) must be sent again after every spawn, not only after a type change. */
    @Test
    fun sameTypeSpawnGetsDataItemsAndSize() {
        val disguise = d(NpcLookSettings(glow = true, scale = 2.0), equipment = listOf(helmet))
        assertThat(disguise.sameType).isTrue()
        val out = LookPackets.afterSpawn(77, disguise, glowData, real = listOf(sword))

        val meta = out.filterIsInstance<WrapperPlayServerEntityMetadata>().single()
        assertThat(meta.entityId).isEqualTo(77)
        assertThat(meta.entityMetadata).isEqualTo(glowData)
        val items = out.filterIsInstance<WrapperPlayServerEntityEquipment>().single()
        // The NPC's own sword stays; the look's helmet is added.
        assertThat(items.equipment.map { it.slot }).containsExactlyInAnyOrder(EquipmentSlot.MAIN_HAND, EquipmentSlot.HELMET)
        val scale = out.filterIsInstance<WrapperPlayServerUpdateAttributes>().single()
        assertThat(scale.properties.single().value).isEqualTo(2.0)
    }

    @Test
    fun spawnWithoutItemsOrSizeSendsOnlyData() {
        val out = LookPackets.afterSpawn(77, d(NpcLookSettings(glow = true)), glowData, real = listOf(sword))
        assertThat(out).hasSize(1)
        assertThat(out.single()).isInstanceOf(WrapperPlayServerEntityMetadata::class.java)
    }

    private fun profile(name: String, texture: String?) =
        UserProfile(UUID(1, 2), name, texture?.let { listOf(TextureProperty("textures", it, "sig")) } ?: emptyList())

    /** C1: the client keeps the first info entry of a UUID; a changed profile must drop it first. */
    @Test
    fun changedProfileIsRemovedBeforeItIsAddedAgain() {
        val out = LookPackets.infoBeforeRespawn(profile("npc", null), profile("npc", "skin"))
        assertThat(out).hasSize(2)
        assertThat(out[0]).isInstanceOf(WrapperPlayServerPlayerInfoRemove::class.java)
        assertThat((out[0] as WrapperPlayServerPlayerInfoRemove).profileIds).containsExactly(UUID(1, 2))
        val add = out[1] as WrapperPlayServerPlayerInfoUpdate
        assertThat(add.entries.single().gameProfile.textureProperties.single().value).isEqualTo("skin")
    }

    @Test
    fun renamedProfileIsReplacedToo() {
        val out = LookPackets.infoBeforeRespawn(profile("Old", "skin"), profile("New", "skin"))
        assertThat(out.map { it::class.java }).containsExactly(
            WrapperPlayServerPlayerInfoRemove::class.java, WrapperPlayServerPlayerInfoUpdate::class.java,
        )
    }

    @Test
    fun firstOrSameProfileIsOnlyAdded() {
        assertThat(LookPackets.infoBeforeRespawn(null, profile("npc", "skin")).map { it::class.java })
            .containsExactly(WrapperPlayServerPlayerInfoUpdate::class.java)
        assertThat(LookPackets.infoBeforeRespawn(profile("npc", "skin"), profile("npc", "skin")).map { it::class.java })
            .containsExactly(WrapperPlayServerPlayerInfoUpdate::class.java)
        assertThat(LookPackets.infoBeforeRespawn(profile("npc", "skin"), null)).isEmpty()
    }

    /** I4: while the look's skin is not ready, a player NPC keeps its own skin. */
    @Test
    fun profileFallsBackToTheNpcsOwnSkin() {
        val own = TextureProperty("textures", "own", "ownsig")
        assertThat(LookPackets.profile(4, "Guard", null, own).textureProperties.single().value).isEqualTo("own")
        val skin = SignedSkin("look", "looksig", "k")
        assertThat(LookPackets.profile(4, "Guard", skin, own).textureProperties.single().value).isEqualTo("look")
        assertThat(LookPackets.profile(4, "Guard", null, null).textureProperties).isEmpty()
    }

    @Test
    fun profileUuidIsStablePerNpcAndVersionTwo() {
        val a = LookPackets.profile(4, "A", null, null)
        val b = LookPackets.profile(4, "B", SignedSkin("v", "s", "k"), null)
        assertThat(a.uuid).isEqualTo(b.uuid)
        assertThat(a.uuid.version()).isEqualTo(2)
        assertThat(LookPackets.profile(5, "A", null, null).uuid).isNotEqualTo(a.uuid)
        assertThat(a.name).isEqualTo("A")
    }
}
