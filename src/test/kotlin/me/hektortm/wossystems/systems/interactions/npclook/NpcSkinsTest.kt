package me.hektortm.wossystems.systems.interactions.npclook

import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test

/** The look skin cache: one fetch per skin, misses kept briefly, names an hour, library skins until forgotten. */
class NpcSkinsTest {

    private var now = 0L
    private val libraryCalls = ArrayList<Long>()
    private val nameCalls = ArrayList<String>()
    private var libraryAnswer: SignedSkin? = SignedSkin("v", "s", "sha")
    private var nameAnswer: SignedSkin? = SignedSkin("nv", "ns", "player:notch")
    private val queued = ArrayList<Runnable>()
    private var ready = 0

    /** Fetches run when [runQueued] is called (like the scheduler would, later). */
    private fun skins(runAtOnce: Boolean = true) = NpcSkins(
        library = { libraryCalls.add(it); libraryAnswer },
        byName = { nameCalls.add(it); nameAnswer },
        async = { if (runAtOnce) it.run() else queued.add(it) },
        clock = { now },
        onReady = { ready++ },
    )

    private fun runQueued() {
        val q = ArrayList(queued)
        queued.clear()
        q.forEach { it.run() }
    }

    @Test
    fun firstGetIsNullThenCached() {
        val s = skins(runAtOnce = false)
        assertThat(s.get(SkinRef.Library(3))).isNull()
        runQueued()
        assertThat(s.get(SkinRef.Library(3))).isEqualTo(SignedSkin("v", "s", "sha"))
        assertThat(libraryCalls).containsExactly(3L)
    }

    @Test
    fun readyCallbackFires() {
        val s = skins(runAtOnce = false)
        s.get(SkinRef.PlayerName("Notch"))
        assertThat(ready).isZero()
        runQueued()
        assertThat(ready).isEqualTo(1)
    }

    @Test
    fun oneFetchPerRef() {
        val s = skins(runAtOnce = false)
        s.get(SkinRef.Library(3))
        s.get(SkinRef.Library(3))
        runQueued()
        assertThat(libraryCalls).containsExactly(3L)
    }

    @Test
    fun failureIsCachedShortly() {
        libraryAnswer = null
        val s = skins()
        assertThat(s.get(SkinRef.Library(3))).isNull()
        now += 4 * 60_000L
        assertThat(s.get(SkinRef.Library(3))).isNull()
        assertThat(libraryCalls).hasSize(1)
        assertThat(ready).isZero()
        libraryAnswer = SignedSkin("v", "s", "sha")
        now += 61_000L
        s.get(SkinRef.Library(3))
        assertThat(libraryCalls).hasSize(2)
        assertThat(s.get(SkinRef.Library(3))).isNotNull()
    }

    @Test
    fun throwingFetchCountsAsMiss() {
        val s = NpcSkins({ error("api down") }, { null }, { it.run() }, { now }, { ready++ })
        assertThat(s.get(SkinRef.Library(3))).isNull()
        assertThat(s.get(SkinRef.Library(3))).isNull()
    }

    @Test
    fun namesExpireAfterAnHour() {
        val s = skins()
        s.get(SkinRef.PlayerName("Notch"))
        now += 59 * 60_000L
        assertThat(s.get(SkinRef.PlayerName("notch"))).isNotNull()
        assertThat(nameCalls).hasSize(1)
        now += 2 * 60_000L
        s.get(SkinRef.PlayerName("Notch"))
        assertThat(nameCalls).hasSize(2)
    }

    @Test
    fun libraryKeptUntilForgotten() {
        val s = skins()
        s.get(SkinRef.Library(3))
        now += 24 * 3_600_000L
        assertThat(s.get(SkinRef.Library(3))).isNotNull()
        assertThat(libraryCalls).hasSize(1)
        s.forgetLibrary(3)
        s.get(SkinRef.Library(3))
        assertThat(libraryCalls).hasSize(2)
    }
}
