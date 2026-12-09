package me.hektortm.wossystems.systems.interactions.npclook

import org.assertj.core.api.Assertions.assertThat
import org.bukkit.entity.EntityType
import org.junit.jupiter.api.Test

/** Which entity types a look may turn an NPC into. */
class LookTypesTest {

    @Test
    fun resolveAcceptsLivingAndPlayer() {
        assertThat(LookTypes.resolve("zombie")).isEqualTo(EntityType.ZOMBIE)
        assertThat(LookTypes.resolve("minecraft:villager")).isEqualTo(EntityType.VILLAGER)
        assertThat(LookTypes.resolve("PLAYER")).isEqualTo(EntityType.PLAYER)
        assertThat(LookTypes.resolve(" Husk ")).isEqualTo(EntityType.HUSK)
    }

    @Test
    fun resolveRefuses() {
        for (name in listOf("armor_stand", "ender_dragon", "oak_boat", "dragonn", "", null, "other:zombie")) {
            assertThat(LookTypes.resolve(name)).describedAs(name ?: "null").isNull()
        }
    }

    @Test
    fun kinds() {
        assertThat(LookTypes.extras(EntityType.VILLAGER)).isEqualTo(LookMetadata.Extras(16, LookMetadata.Kind.VILLAGER))
        assertThat(LookTypes.extras(EntityType.SHEEP)).isEqualTo(LookMetadata.Extras(16, LookMetadata.Kind.SHEEP))
        assertThat(LookTypes.extras(EntityType.HORSE)).isEqualTo(LookMetadata.Extras(16, LookMetadata.Kind.HORSE))
        assertThat(LookTypes.extras(EntityType.PLAYER) { "1.21.10" }).isEqualTo(LookMetadata.Extras(null, LookMetadata.Kind.PLAYER, 16))
        assertThat(LookTypes.extras(EntityType.PLAYER) { "1.21.8" }).isEqualTo(LookMetadata.Extras(null, LookMetadata.Kind.PLAYER, 17))
        assertThat(LookTypes.extras(EntityType.ZOMBIE)).isEqualTo(LookMetadata.Extras(16, LookMetadata.Kind.OTHER))
        assertThat(LookTypes.extras(EntityType.PIGLIN)).isEqualTo(LookMetadata.Extras(17, LookMetadata.Kind.OTHER))
        assertThat(LookTypes.extras(EntityType.PIGLIN_BRUTE)).isEqualTo(LookMetadata.Extras(null, LookMetadata.Kind.OTHER))
        assertThat(LookTypes.extras(EntityType.SKELETON)).isEqualTo(LookMetadata.Extras(null, LookMetadata.Kind.OTHER))
    }
}
