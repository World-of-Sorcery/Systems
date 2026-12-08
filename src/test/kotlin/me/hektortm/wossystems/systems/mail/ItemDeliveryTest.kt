package me.hektortm.wossystems.systems.mail

import me.hektortm.wossystems.systems.mail.model.MailAttachment
import org.assertj.core.api.Assertions.assertThat
import org.bukkit.Location
import org.bukkit.Material
import org.bukkit.World
import org.bukkit.entity.Player
import org.bukkit.inventory.ItemStack
import org.bukkit.inventory.PlayerInventory
import org.bukkit.inventory.meta.ItemMeta
import org.junit.jupiter.api.Test
import org.mockito.ArgumentMatchers.any
import org.mockito.Mockito.RETURNS_DEFAULTS
import org.mockito.Mockito.mock
import org.mockito.Mockito.never
import org.mockito.Mockito.verify
import org.mockito.Mockito.`when`
import java.util.UUID
import java.util.concurrent.CompletableFuture
import java.util.logging.Logger

/** Unit tests for [ItemDelivery] and [Stacks.summary]: what doesn't fit goes to the mail. */
class ItemDeliveryTest {
    private data class Sent(val player: UUID, val reason: String, val items: List<MailAttachment>)

    private val sent = ArrayList<Sent>()
    private val notices = ArrayList<String>()
    private var apiUp = true
    private var addItemCalls = 0

    /** An inventory whose addItem (a vararg Kotlin cannot match) answers `leftover` and is counted. */
    private fun inventory(leftover: HashMap<Int, ItemStack>): PlayerInventory =
        mock(PlayerInventory::class.java) { invocation ->
            if (invocation.method.name == "addItem") {
                addItemCalls++
                leftover
            } else {
                RETURNS_DEFAULTS.answer(invocation)
            }
        }

    private fun delivery(): ItemDelivery =
        ItemDelivery(
            { uuid, reason, items ->
                sent.add(Sent(uuid, reason, items))
                CompletableFuture.completedFuture(apiUp)
            },
            { stack -> MailAttachment.stack("DATA", MailAttachment.Summary("dirt", stack.amount, "", "")) },
            { null },
            { it.run() },
            { _, key, count -> notices.add("$key:$count") },
            Logger.getAnonymousLogger(),
        )

    @Test
    fun restGoesToMail() {
        val inv = inventory(hashMapOf(0 to stack(5)))
        val world = mock(World::class.java)

        delivery().give(player(inv, world), listOf(stack(10)), "Loot table: chest")

        assertThat(sent).hasSize(1)
        assertThat(sent[0].reason).isEqualTo("Loot table: chest")
        assertThat(sent[0].items).hasSize(1)
        assertThat(sent[0].items[0].amount).isEqualTo(5)
        assertThat(notices).containsExactly("overflow.notice:1")
        verify(world, never()).dropItemNaturally(any(Location::class.java), any(ItemStack::class.java))
    }

    @Test
    fun obtainedCountsWhatWentIn() {
        // Bukkit hands back the same stack with its amount lowered to what was left, so
        // the amounts must be the ones from before addItem.
        val whole = stack(10)
        val part = stack(4)
        val none = stack(3)
        val plain = stack(1)
        val leftover = hashMapOf(1 to part, 2 to none) // 6 of 10 fitted; 0 of 3 fitted
        val stacks = listOf(whole, part, none, plain)
        assertThat(
            ItemDelivery.obtained(stacks, intArrayOf(10, 10, 3, 1), leftover) { s ->
                when {
                    s === whole -> "ruby"
                    s === part -> "opal"
                    s === none -> "jade"
                    else -> null
                }
            },
        ).containsExactly("ruby", "opal")
    }

    @Test
    fun nothingToMailWhenEverythingFits() {
        val inv = inventory(HashMap())
        delivery().give(player(inv, mock(World::class.java)), listOf(stack(10)), "x")
        assertThat(sent).isEmpty()
        assertThat(notices).isEmpty()
    }

    @Test
    fun anOfflinePlayerGetsEverythingByMail() {
        // A player who left (a claim answered after they quit, a package given back): their
        // inventory object is no longer saved, so everything goes to the mailbox.
        val inv = inventory(HashMap())
        val p = player(inv, mock(World::class.java))
        `when`(p.isOnline).thenReturn(false)
        delivery().give(p, listOf(stack(10), stack(3)), "Mail: Gift")
        assertThat(addItemCalls).isZero()
        assertThat(sent).hasSize(1)
        assertThat(sent[0].items).hasSize(2)
    }

    @Test
    fun dropsWhenApiDown() {
        apiUp = false
        val inv = inventory(hashMapOf(0 to stack(5)))
        val world = mock(World::class.java)

        delivery().give(player(inv, world), listOf(stack(10)), "x")

        verify(world).dropItemNaturally(any(Location::class.java), any(ItemStack::class.java))
        assertThat(notices).containsExactly("overflow.dropped:1")
    }

    @Test
    fun summaryStripsColours() {
        val s = mock(ItemStack::class.java)
        val meta = mock(ItemMeta::class.java)
        `when`(s.type).thenReturn(Material.DIAMOND_SWORD)
        `when`(s.amount).thenReturn(1)
        `when`(s.hasItemMeta()).thenReturn(true)
        `when`(s.itemMeta).thenReturn(meta)
        `when`(meta.hasDisplayName()).thenReturn(true)
        @Suppress("DEPRECATION")
        `when`(meta.displayName).thenReturn("§6Excali§lbur")
        val sum = Stacks.summary(s, "excalibur")
        assertThat(sum.material).isEqualTo("diamond_sword")
        assertThat(sum.name).isEqualTo("Excalibur")
        assertThat(sum.citem).isEqualTo("excalibur")
        assertThat(sum.amount).isEqualTo(1)
    }

    private companion object {
        fun stack(amount: Int): ItemStack {
            val s = mock(ItemStack::class.java)
            `when`(s.amount).thenReturn(amount)
            `when`(s.type).thenReturn(Material.DIRT)
            return s
        }

        fun player(inv: PlayerInventory, world: World): Player {
            val p = mock(Player::class.java)
            `when`(p.uniqueId).thenReturn(UUID.fromString("11111111-2222-3333-4444-555555555555"))
            `when`(p.inventory).thenReturn(inv)
            `when`(p.isOnline).thenReturn(true)
            `when`(p.world).thenReturn(world)
            `when`(p.location).thenReturn(Location(world, 0.0, 64.0, 0.0))
            return p
        }
    }
}
