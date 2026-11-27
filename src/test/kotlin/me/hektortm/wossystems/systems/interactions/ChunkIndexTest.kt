package me.hektortm.wossystems.systems.interactions

import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test

/** The pass's index of bindings by chunk: a player only gets what stands in the chunks around them. */
class ChunkIndexTest {

    @Test
    fun aBindingIsFoundFromTheChunksAroundIt() {
        val index = ChunkIndex<String>()
        index.put("altar", "world", 8.5, 8.5, "altar")
        index.put("far", "world", 200.0, 200.0, "far")
        index.put("nether", "world_nether", 8.5, 8.5, "nether")

        assertThat(index.near("world", 20.0, 0.0, 16.0)).containsExactly("altar") // next chunk over
        assertThat(index.near("world", 60.0, 0.0, 16.0)).isEmpty()
        assertThat(index.near("world_nether", 0.0, 0.0, 16.0)).containsExactly("nether")
        assertThat(index.size).isEqualTo(3)
    }

    @Test
    fun negativeCoordinatesLandInTheirOwnChunk() {
        val index = ChunkIndex<String>()
        index.put("a", "world", -0.5, -0.5, "a") // chunk -1, -1
        assertThat(index.near("world", -20.0, -20.0, 4.0)).containsExactly("a")
        assertThat(index.near("world", 20.0, 20.0, 4.0)).isEmpty()
    }

    @Test
    fun puttingAnIdAgainMovesIt() {
        val index = ChunkIndex<String>()
        index.put("npc|guide", "world", 0.0, 0.0, "guide at spawn")
        index.put("npc|guide", "world", 100.0, 100.0, "guide at the gate")

        assertThat(index.near("world", 0.0, 0.0, 8.0)).isEmpty()
        assertThat(index.near("world", 100.0, 100.0, 8.0)).containsExactly("guide at the gate")
        assertThat(index.size).isEqualTo(1)
    }

    @Test
    fun aRemovedBindingIsGone() {
        val index = ChunkIndex<String>()
        index.put("altar", "world", 8.5, 8.5, "altar")
        index.put("shrine", "world", 9.5, 9.5, "shrine")
        index.remove("altar")
        index.remove("never there")

        assertThat(index.near("world", 8.0, 8.0, 16.0)).containsExactly("shrine")
        assertThat(index.size).isEqualTo(1)
    }
}
