package me.hektortm.wossystems.systems.mail

import me.hektortm.wossystems.systems.mail.model.MailAttachment
import net.kyori.adventure.text.Component
import org.assertj.core.api.Assertions.assertThat
import org.bukkit.Material
import org.bukkit.entity.Player
import org.bukkit.inventory.ItemStack
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.mockito.Mockito.mock
import org.mockito.Mockito.verify
import org.mockito.Mockito.`when`
import java.util.Locale
import java.util.UUID
import java.util.concurrent.CompletableFuture

/** Unit tests for [SendBox]: a package is sent once, or every item goes back to the sender. */
class SendBoxTest {
    private val sent = ArrayList<List<MailAttachment>>()
    private val givenBack = ArrayList<ItemStack>()
    private val notices = ArrayList<String>()
    private var answer: String? = null // the API's error code, null = sent
    private var now = 1_000_000L
    private var muted: Component? = null
    private lateinit var box: SendBox
    private lateinit var player: Player

    @BeforeEach
    fun setUp() {
        box = SendBox(
            { _, _, _, _, items ->
                sent.add(items)
                CompletableFuture.completedFuture(answer)
            },
            { stack -> MailAttachment.stack("DATA", MailAttachment.Summary(stack.type.name.lowercase(Locale.ROOT), stack.amount, "", "")) },
            { stack -> stack.type == Material.BARRIER }, // the test's "unstashable" flag
            { _, items -> givenBack.addAll(items) },
            { it.run() },
            { _, key, _ -> notices.add(key) },
            { now },
            { muted },
        )
        player = mock(Player::class.java)
        `when`(player.uniqueId).thenReturn(SENDER)
        `when`(player.name).thenReturn("Alex")
        `when`(player.isOnline).thenReturn(true)
    }

    @Test
    fun sendsOnceAndStartsTheCooldown() {
        box.hold(player, RECIPIENT, "Steve", listOf(stack(Material.DIAMOND, 3)))
        box.submit(player, "Gift", "for you")
        assertThat(sent).hasSize(1)
        assertThat(sent[0]).hasSize(1)
        assertThat(notices).containsExactly("send.done")
        assertThat(givenBack).isEmpty()

        box.submit(player, "Again", "") // nothing held any more
        assertThat(sent).hasSize(1)

        box.hold(player, RECIPIENT, "Steve", listOf(stack(Material.DIAMOND, 1)))
        now += 10_000
        box.submit(player, "Too soon", "")
        assertThat(notices).endsWith("send.cooldown")
        assertThat(givenBack).hasSize(1)
    }

    @Test
    fun returnsItemsOnCancel() {
        val a = stack(Material.DIAMOND, 3)
        box.hold(player, RECIPIENT, "Steve", listOf(a))
        box.cancel(player)
        assertThat(givenBack).containsExactly(a)
        assertThat(sent).isEmpty()
        box.cancel(player) // twice gives nothing twice
        assertThat(givenBack).hasSize(1)
    }

    /** Another screen takes over: the chest is closed first, then everything goes back. */
    @Test
    fun putAwayReturnsAnOpenChestToo() {
        val a = stack(Material.DIAMOND, 3)
        val top = mock(org.bukkit.inventory.Inventory::class.java)
        val view = mock(org.bukkit.inventory.InventoryView::class.java)
        `when`(player.openInventory).thenReturn(view)
        `when`(view.topInventory).thenReturn(top)
        `when`(top.holder).thenReturn(SendBox.Holder(RECIPIENT, "Steve"))
        `when`(player.closeInventory()).then { box.hold(player, RECIPIENT, "Steve", listOf(a)) } // as onClose does
        box.putAway(player)
        assertThat(givenBack).containsExactly(a)
        `when`(top.holder).thenReturn(null)
        box.putAway(player)
        assertThat(givenBack).hasSize(1)
    }

    @Test
    fun returnsItemsOnFull() {
        answer = "mailbox_full"
        val a = stack(Material.DIAMOND, 3)
        box.hold(player, RECIPIENT, "Steve", listOf(a))
        box.submit(player, "Gift", "")
        assertThat(givenBack).containsExactly(a)
        assertThat(notices).containsExactly("send.full")
    }

    /** Muted after the send box was opened: nothing is sent, nothing is lost. */
    @Test
    fun mutedSenderGetsTheItemsBack() {
        val a = stack(Material.DIAMOND, 3)
        box.hold(player, RECIPIENT, "Steve", listOf(a))
        muted = Component.text("muted")
        box.submit(player, "Gift", "")
        assertThat(sent).isEmpty()
        assertThat(givenBack).containsExactly(a)
        verify(player).sendMessage(Component.text("muted"))

        muted = null // no cooldown was started
        box.hold(player, RECIPIENT, "Steve", listOf(a))
        box.submit(player, "Gift", "")
        assertThat(sent).hasSize(1)
    }

    @Test
    fun refusesUnstashableAtSend() {
        val bad = stack(Material.BARRIER, 1)
        val ok = stack(Material.DIAMOND, 1)
        box.hold(player, RECIPIENT, "Steve", listOf(ok, bad))
        box.submit(player, "Gift", "")
        assertThat(sent).isEmpty()
        assertThat(givenBack).containsExactly(ok, bad)
        assertThat(notices).containsExactly("send.unstashable")
    }

    @Test
    fun undroppableIsSent() {
        // Undroppable items may be sent (the owner's choice): only the unstashable flag refuses.
        box.hold(player, RECIPIENT, "Steve", listOf(stack(Material.NETHERITE_SWORD, 1)))
        box.submit(player, "Gift", "")
        assertThat(sent).hasSize(1)
    }

    @Test
    fun returnAllGivesBackEveryHeldPackage() {
        // The server stops while a package waits for its dialog: nothing may stay in memory.
        val a = stack(Material.DIAMOND, 3)
        box.hold(player, RECIPIENT, "Steve", listOf(a))
        box.returnAll { if (it == SENDER) player else null }
        assertThat(givenBack).containsExactly(a)
        box.returnAll { player }
        assertThat(givenBack).hasSize(1)
    }

    @Test
    fun emptyPackageSendsNothing() {
        box.hold(player, RECIPIENT, "Steve", listOf())
        box.submit(player, "Gift", "")
        assertThat(sent).isEmpty()
        assertThat(notices).containsExactly("send.empty")
    }

    private companion object {
        val SENDER: UUID = UUID.fromString("11111111-2222-3333-4444-555555555555")
        val RECIPIENT: UUID = UUID.fromString("22222222-3333-4444-5555-666666666666")

        fun stack(m: Material, amount: Int): ItemStack {
            val s = mock(ItemStack::class.java)
            `when`(s.type).thenReturn(m)
            `when`(s.amount).thenReturn(amount)
            return s
        }
    }
}
