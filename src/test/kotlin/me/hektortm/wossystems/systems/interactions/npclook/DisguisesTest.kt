package me.hektortm.wossystems.systems.interactions.npclook

import org.assertj.core.api.Assertions.assertThat
import org.bukkit.entity.EntityType
import org.junit.jupiter.api.Test
import java.util.UUID
import java.util.concurrent.atomic.AtomicReference

/** Per-viewer disguise state: separate per player, kept while touched, safe to read from netty threads. */
class DisguisesTest {

    private val a = UUID.randomUUID()
    private val b = UUID.randomUUID()

    private fun d(fingerprint: String = "f") = Disguise(
        npcId = 1, entityUuid = UUID.randomUUID(), realType = EntityType.VILLAGER, type = EntityType.ZOMBIE,
        look = NpcLookSettings(type = "zombie"), name = null, fingerprint = fingerprint,
        extras = LookMetadata.Extras(16, LookMetadata.Kind.OTHER), metadata = emptyList(), equipment = emptyList(),
        profile = null, team = null, width = 0.6, height = 1.95,
    )

    @Test
    fun viewersAreSeparate() {
        val s = Disguises()
        s.put(a, 7, d())
        assertThat(s.get(a, 7)).isNotNull()
        assertThat(s.get(b, 7)).isNull()
    }

    @Test
    fun stateSurvivesWhileTouched() {
        val s = Disguises()
        s.beginPass()
        s.put(a, 7, d())
        assertThat(s.endPass()).isEmpty()
        s.beginPass()
        s.touch(a, 7)
        assertThat(s.endPass()).isEmpty()
        assertThat(s.get(a, 7)).isNotNull()
    }

    @Test
    fun endPassReturnsUntouched() {
        val s = Disguises()
        s.beginPass()
        s.put(a, 7, d("x"))
        s.endPass()
        s.beginPass()
        val gone = s.endPass()
        assertThat(gone).hasSize(1)
        assertThat(gone[0].first).isEqualTo(a)
        assertThat(gone[0].second).isEqualTo(7)
        assertThat(gone[0].third.fingerprint).isEqualTo("x")
        assertThat(s.get(a, 7)).isNull()
    }

    @Test
    fun forgetReturnsViewerEntries() {
        val s = Disguises()
        s.put(a, 7, d())
        s.put(a, 8, d())
        s.put(b, 7, d())
        assertThat(s.forget(a).map { it.first }).containsExactlyInAnyOrder(7, 8)
        assertThat(s.get(a, 7)).isNull()
        assertThat(s.get(b, 7)).isNotNull()
    }

    @Test
    fun concurrentReadsSafe() {
        val s = Disguises()
        val failure = AtomicReference<Throwable?>()
        val reader = Thread {
            try {
                repeat(200_000) { s.get(a, it % 50) }
            } catch (t: Throwable) {
                failure.set(t)
            }
        }
        reader.start()
        repeat(20_000) {
            s.beginPass()
            s.put(a, it % 50, d())
            s.endPass()
        }
        reader.join()
        assertThat(failure.get()).isNull()
    }

    /** I1: a look that stops passing goes at once, and the end of the pass does not undo it twice. */
    @Test
    fun removeTakesItOutOfThePass() {
        val s = Disguises()
        s.beginPass()
        s.put(a, 7, d("x"))
        assertThat(s.remove(a, 7)?.fingerprint).isEqualTo("x")
        assertThat(s.get(a, 7)).isNull()
        assertThat(s.remove(a, 7)).isNull()
        s.beginPass()
        assertThat(s.endPass()).isEmpty()
    }

    /** I5: after an NPC respawns (new entity id, same profile) the old entry's undo must keep the info entry. */
    @Test
    fun profileInUseSeesTheViewersOtherEntities() {
        val s = Disguises()
        val p = com.github.retrooper.packetevents.protocol.player.UserProfile(UUID(1, 2), "npc")
        s.put(a, 7, d().copy(profile = p))
        s.put(a, 8, d().copy(profile = p))
        s.put(b, 9, d().copy(profile = com.github.retrooper.packetevents.protocol.player.UserProfile(UUID(3, 4), "x")))
        assertThat(s.profileInUse(a, UUID(1, 2), exceptEntityId = 7)).isTrue()
        s.remove(a, 8)
        assertThat(s.profileInUse(a, UUID(1, 2), exceptEntityId = 7)).isFalse()
        assertThat(s.profileInUse(b, UUID(1, 2), exceptEntityId = 0)).isFalse()
    }
}
