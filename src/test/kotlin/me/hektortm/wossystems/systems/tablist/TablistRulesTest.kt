package me.hektortm.wossystems.systems.tablist

import me.hektortm.wosCore.presence.NetworkPlayer
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import java.util.UUID

/** Which fake tab list entries to add, rename and remove for the players on the other servers. */
class TablistRulesTest {

    /** An entry told apart by its text only (no skin). */
    private fun e(name: String, text: String): TablistRules.Entry = TablistRules.Entry(name, text)

    private fun p(id: UUID, name: String, server: String): NetworkPlayer = NetworkPlayer(id, name, server)

    @Test
    fun entryIsThePrefixAndNameWithHubOnlyForHubPlayers() {
        assertThat(TablistRules.displayName("&6[King]", "Alex", false)).isEqualTo("&6[King] Alex")
        assertThat(TablistRules.displayName("&6[King]", "Alex", true)).isEqualTo("&6[King] Alex &7· Hub")
        assertThat(TablistRules.displayName("", "Alex", true)).isEqualTo("Alex &7· Hub")
        assertThat(TablistRules.displayName("", "Alex", false)).isEqualTo("Alex")
    }

    @Test
    fun aNameWithoutPrefixHasNoLeadingSpace() {
        assertThat(TablistRules.listName("", "Alex")).isEqualTo("Alex")
        assertThat(TablistRules.listName(null, "Alex")).isEqualTo("Alex")
        assertThat(TablistRules.listName("&c[Mod]", "Alex")).isEqualTo("&c[Mod] Alex")
    }

    @Test
    fun leavesOutPlayersOnThisServer() {
        val wanted = TablistRules.wanted(listOf(p(ALEX, "Alex", "live"), p(BOB, "Bob", "hub")), "live", setOf())
        assertThat(wanted).containsOnlyKeys(BOB)
        assertThat(wanted[BOB]!!.name).isEqualTo("Bob")
    }

    @Test
    fun wantedCarriesPrefixHubLabelWeightAndSkin() {
        val wanted = TablistRules.wanted(
            listOf(
                NetworkPlayer(ALEX, "Alex", "hub-1", "hub", "&6[King]", 100, "tex", "sig"),
                NetworkPlayer(BOB, "Bob", "staging", "staging", "", 0, "", null),
            ),
            "live", setOf(),
        )
        assertThat(wanted[ALEX]).isEqualTo(TablistRules.Entry("Alex", "&6[King] Alex &7· Hub", 100, "tex", "sig"))
        // An empty skin counts as none.
        assertThat(wanted[BOB]).isEqualTo(TablistRules.Entry("Bob", "Bob", 0, null, null))
    }

    @Test
    fun aNewWeightMovesTheEntryWithoutAddingItAgain() {
        val before = TablistRules.Entry("Bob", "&7[Guest] Bob", 10, null, null)
        val after = TablistRules.Entry("Bob", "&a[Member] Bob", 20, null, null)
        val d = TablistRules.diff(mapOf(BOB to before), mapOf(BOB to after), setOf())
        assertThat(d.rename).containsEntry(BOB, after)
        assertThat(d.add).isEmpty()
        assertThat(d.remove).isEmpty()
    }

    @Test
    fun aChangedSkinIsRemovedAndAddedAgain() {
        val before = TablistRules.Entry("Bob", "Bob", 0, null, null)
        val after = TablistRules.Entry("Bob", "Bob", 0, "tex", "sig")
        val d = TablistRules.diff(mapOf(BOB to before), mapOf(BOB to after), setOf())
        assertThat(d.remove).containsExactly(BOB)
        assertThat(d.add).containsEntry(BOB, after)
        assertThat(d.rename).isEmpty()
    }

    @Test
    fun leavesOutPlayersWhoAreRealHere() {
        // Bob just arrived: the list may still say hub, but the server lists him for real.
        val wanted = TablistRules.wanted(listOf(p(BOB, "Bob", "hub"), p(CARA, "Cara", "hub")), "live", setOf(BOB))
        assertThat(wanted).containsOnlyKeys(CARA)
    }

    @Test
    fun serverIdIsComparedExactly() {
        assertThat(TablistRules.wanted(listOf(p(ALEX, "Alex", "Live")), "live", setOf())).containsOnlyKeys(ALEX)
    }

    @Test
    fun firstListAddsEveryone() {
        val wanted = LinkedHashMap<UUID, TablistRules.Entry>()
        wanted[BOB] = e("Bob", "hub")
        val d = TablistRules.diff(mapOf(), wanted, setOf())
        assertThat(d.add).isEqualTo(wanted)
        assertThat(d.rename).isEmpty()
        assertThat(d.remove).isEmpty()
        assertThat(d.isEmpty()).isFalse()
    }

    @Test
    fun nothingChangedSendsNothing() {
        val shown = mapOf(BOB to e("Bob", "hub"))
        assertThat(TablistRules.diff(shown, shown, setOf()).isEmpty()).isTrue()
    }

    @Test
    fun aPlayerWhoSwitchedServerIsRenamedNotAddedAgain() {
        val d = TablistRules.diff(mapOf(BOB to e("Bob", "hub")), mapOf(BOB to e("Bob", "backend")), setOf())
        assertThat(d.add).isEmpty()
        assertThat(d.rename).containsEntry(BOB, e("Bob", "backend"))
        assertThat(d.remove).isEmpty()
    }

    @Test
    fun aPlayerWhoLeftTheNetworkIsRemoved() {
        val d = TablistRules.diff(mapOf(BOB to e("Bob", "hub"), CARA to e("Cara", "hub")), mapOf(CARA to e("Cara", "hub")), setOf())
        assertThat(d.remove).containsExactly(BOB)
        assertThat(d.add).isEmpty()
    }

    @Test
    fun aPlayerWhoArrivedHereIsDroppedWithoutARemovePacket() {
        // A remove would take the real entry the server just added for the same uuid out of the list.
        val d = TablistRules.diff(mapOf(BOB to e("Bob", "hub")), mapOf(), setOf(BOB))
        assertThat(d.remove).isEmpty()
        assertThat(d.isEmpty()).isTrue()
    }

    @Test
    fun emptyDesiredRemovesAllThatAreNotLocal() {
        val d = TablistRules.diff(mapOf(BOB to e("Bob", "x"), CARA to e("Cara", "y")), mapOf(), setOf(CARA))
        assertThat(d.remove).containsExactly(BOB)
    }

    @Test
    fun keepsEntriesThroughShortOutagesThenClears() {
        assertThat(TablistRules.clearAfterFailures(1)).isFalse()
        assertThat(TablistRules.clearAfterFailures(TablistRules.MAX_FAILURES - 1)).isFalse()
        assertThat(TablistRules.clearAfterFailures(TablistRules.MAX_FAILURES)).isTrue()
    }

    private companion object {
        val ALEX: UUID = UUID.fromString("069a79f4-44e9-4726-a5be-fca90e38aaf5")
        val BOB: UUID = UUID.fromString("853c80ef-3c37-49fd-aa49-938b674adae6")
        val CARA: UUID = UUID.fromString("61699b2e-d327-4a01-9f1e-0ea8c3f06bc6")
    }
}
