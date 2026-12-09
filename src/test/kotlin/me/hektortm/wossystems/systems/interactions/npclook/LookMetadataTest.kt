package me.hektortm.wossystems.systems.interactions.npclook

import com.github.retrooper.packetevents.protocol.entity.data.EntityData
import com.github.retrooper.packetevents.protocol.entity.data.EntityDataTypes
import com.github.retrooper.packetevents.protocol.entity.pose.EntityPose
import com.github.retrooper.packetevents.protocol.entity.villager.VillagerData
import me.hektortm.wossystems.util.PacketEventsTestApi
import net.kyori.adventure.text.Component
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.Test
import java.util.Optional

/** The entity data sent for a look (indexes of 1.21.8, pinned here). */
class LookMetadataTest {

    companion object {
        @JvmStatic
        @BeforeAll
        fun api() = PacketEventsTestApi.install()
    }

    private fun flags(v: Int) = EntityData(0, EntityDataTypes.BYTE, v.toByte())
    private fun byIndex(list: List<EntityData<*>>) = list.associateBy { it.index }
    private val plain = LookMetadata.Extras(null, LookMetadata.Kind.OTHER)

    @Test
    fun indexesOf1218() {
        assertThat(LookMetadata.SHARED_MAX_INDEX).isEqualTo(14)
        assertThat(LookMetadata.NAME).isEqualTo(2)
        assertThat(LookMetadata.NAME_VISIBLE).isEqualTo(3)
        assertThat(LookMetadata.POSE).isEqualTo(6)
        assertThat(LookMetadata.VILLAGER_DATA).isEqualTo(18)
        assertThat(LookMetadata.SHEEP_WOOL).isEqualTo(17)
        assertThat(LookMetadata.HORSE_VARIANT).isEqualTo(18)
    }

    /** 1.21.9 moved the player's skin parts into Avatar (15 main hand, 16 skin parts); 17 became absorption (a float). */
    @Test
    fun skinPartsIndexFollowsTheServerVersion() {
        assertThat(LookMetadata.playerSkinParts("1.21.8")).isEqualTo(17)
        assertThat(LookMetadata.playerSkinParts("1.21.7")).isEqualTo(17)
        assertThat(LookMetadata.playerSkinParts("1.21.9")).isEqualTo(16)
        assertThat(LookMetadata.playerSkinParts("1.21.10")).isEqualTo(16)
        assertThat(LookMetadata.playerSkinParts("1.21.11")).isEqualTo(16)
        assertThat(LookMetadata.playerSkinParts("26.1")).isEqualTo(16)
        assertThat(LookMetadata.playerSkinParts("not a version")).isEqualTo(16)
    }

    @Test
    fun glowSetsBit6KeepsFire() {
        val out = LookMetadata.compose(listOf(flags(0x01)), NpcLookSettings(glow = true), null, plain, sameType = true, full = false)
        assertThat(byIndex(out)[0]!!.value).isEqualTo(0x41.toByte())
    }

    @Test
    fun glowFalseClearsServerGlow() {
        val out = LookMetadata.compose(listOf(flags(0x41)), NpcLookSettings(glow = false), null, plain, sameType = true, full = false)
        assertThat(byIndex(out)[0]!!.value).isEqualTo(0x01.toByte())
    }

    @Test
    fun flagsWithoutServerEntryOnlyWhenFull() {
        val look = NpcLookSettings(onFire = true, invisible = true)
        assertThat(LookMetadata.compose(emptyList(), look, null, plain, sameType = true, full = false)).isEmpty()
        val full = LookMetadata.compose(emptyList(), look, null, plain, sameType = true, full = true)
        assertThat(byIndex(full)[0]!!.value).isEqualTo(0x21.toByte())
    }

    @Test
    fun nameOverridesBase() {
        val server = listOf(EntityData(2, EntityDataTypes.OPTIONAL_ADV_COMPONENT, Optional.of(Component.text("Bob"))))
        val out = LookMetadata.compose(server, NpcLookSettings(nameVisible = true), Component.text("Guard"), plain, sameType = true, full = true)
        val map = byIndex(out)
        assertThat(map[2]!!.value).isEqualTo(Optional.of(Component.text("Guard")))
        assertThat(map[3]!!.value).isEqualTo(true)
        assertThat(out.count { it.index == 2 }).isEqualTo(1)
    }

    @Test
    fun partialUpdateKeepsOnlyWhatItCarried() {
        // A server update of the health only: no name, pose or flags are added to it.
        val server = listOf(EntityData(9, EntityDataTypes.FLOAT, 20f))
        val look = NpcLookSettings(glow = true, pose = "sleeping")
        val out = LookMetadata.compose(server, look, Component.text("x"), plain, sameType = true, full = false)
        assertThat(out.map { it.index }).containsExactly(9)
    }

    @Test
    fun poseReplaced() {
        val server = listOf(EntityData(6, EntityDataTypes.ENTITY_POSE, EntityPose.STANDING))
        val out = LookMetadata.compose(server, NpcLookSettings(pose = "crouching"), null, plain, sameType = true, full = false)
        assertThat(byIndex(out)[6]!!.value).isEqualTo(EntityPose.CROUCHING)
    }

    @Test
    fun typeSpecificDroppedOnTypeChange() {
        val server = listOf(flags(0), EntityData(15, EntityDataTypes.BYTE, 1.toByte()), EntityData(17, EntityDataTypes.INT, 3))
        val changed = LookMetadata.compose(server, NpcLookSettings(), null, plain, sameType = false, full = false)
        assertThat(changed.map { it.index }).containsExactly(0)
        val same = LookMetadata.compose(server, NpcLookSettings(), null, plain, sameType = true, full = false)
        assertThat(same.map { it.index }).containsExactly(0, 15, 17)
    }

    @Test
    fun villagerDataBuilt() {
        val look = NpcLookSettings(variant = mapOf("villager_type" to "desert", "profession" to "farmer"))
        val out = LookMetadata.compose(emptyList(), look, null, LookMetadata.Extras(16, LookMetadata.Kind.VILLAGER), sameType = false, full = true)
        val data = byIndex(out)[18]!!.value as VillagerData
        assertThat(data.type.name.toString()).isEqualTo("minecraft:desert")
        assertThat(data.profession.name.toString()).isEqualTo("minecraft:farmer")
    }

    @Test
    fun unknownVillagerWordsLeaveNoEntry() {
        val look = NpcLookSettings(variant = mapOf("villager_type" to "moon"))
        val out = LookMetadata.compose(emptyList(), look, null, LookMetadata.Extras(16, LookMetadata.Kind.VILLAGER), sameType = false, full = true)
        assertThat(byIndex(out)).doesNotContainKey(18)
    }

    @Test
    fun sheepColour() {
        val look = NpcLookSettings(variant = mapOf("sheep_color" to "red"))
        val out = LookMetadata.compose(emptyList(), look, null, LookMetadata.Extras(16, LookMetadata.Kind.SHEEP), sameType = false, full = true)
        assertThat(byIndex(out)[17]!!.value).isEqualTo(14.toByte())
    }

    @Test
    fun horseColour() {
        val look = NpcLookSettings(variant = mapOf("horse_color" to "black"))
        val out = LookMetadata.compose(emptyList(), look, null, LookMetadata.Extras(16, LookMetadata.Kind.HORSE), sameType = false, full = true)
        assertThat(byIndex(out)[18]!!.value).isEqualTo(4)
    }

    @Test
    fun babyAtTheTypesIndex() {
        val look = NpcLookSettings(baby = true)
        val piglin = LookMetadata.compose(emptyList(), look, null, LookMetadata.Extras(17, LookMetadata.Kind.OTHER), sameType = false, full = true)
        assertThat(byIndex(piglin)[17]!!.value).isEqualTo(true)
        val none = LookMetadata.compose(emptyList(), look, null, plain, sameType = false, full = true)
        assertThat(none).isEmpty()
    }

    @Test
    fun playerSkinParts() {
        val old = LookMetadata.compose(emptyList(), NpcLookSettings(), null, LookMetadata.Extras(null, LookMetadata.Kind.PLAYER, 17), sameType = false, full = true)
        assertThat(byIndex(old)[17]!!.value).isEqualTo(0x7F.toByte())
        // 1.21.10: index 17 is the absorption float; a byte there disconnects the client.
        val new = LookMetadata.compose(emptyList(), NpcLookSettings(), null, LookMetadata.Extras(null, LookMetadata.Kind.PLAYER, 16), sameType = false, full = true)
        assertThat(byIndex(new)[16]!!.value).isEqualTo(0x7F.toByte())
        assertThat(byIndex(new)).doesNotContainKey(17)
    }
}
