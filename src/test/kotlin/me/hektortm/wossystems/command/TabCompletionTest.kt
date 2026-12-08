package me.hektortm.wossystems.command

import me.hektortm.wossystems.permission.Permissions
import org.assertj.core.api.Assertions.assertThat
import org.bukkit.command.CommandSender
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Test
import org.mockito.ArgumentMatchers.anyString
import org.mockito.Mockito.mock
import org.mockito.Mockito.`when`

/** Unit tests for [TabCompletion]: what is suggested while a command is typed. */
class TabCompletionTest {

    private fun sub(subName: String, subPermission: Permissions?, vararg arguments: TabArg): SubCommand =
        object : SubCommand() {
            override val name = subName
            override val permission = subPermission
            override fun execute(sender: CommandSender, args: Array<String>) {}
            override fun arguments(): List<TabArg> = listOf(*arguments)
        }

    private fun senderWith(vararg permissions: String): CommandSender {
        val sender = mock(CommandSender::class.java)
        `when`(sender.hasPermission(anyString())).thenAnswer { call -> permissions.contains(call.getArgument<String>(0)) }
        return sender
    }

    private fun interaction(): Map<String, SubCommand> {
        val subs = LinkedHashMap<String, SubCommand>()
        subs["trigger"] = sub("trigger", Permissions.INTER_TRIGGER, TabArg.of("Alex", "Steve"), TabArg.content("interactions"))
        subs["bind"] = sub("bind", Permissions.INTER_BIND, TabArg.content("interactions"))
        subs["info"] = sub("info", Permissions.INTER_INFO, TabArg.of("npc", "block"))
        subs["help"] = sub("help", null)
        return subs
    }

    @AfterEach
    fun forgetTheContent() {
        TabCompletion.contentSource { listOf() }
    }

    @Test
    fun theFirstWordIsASubCommandTheSenderMayUse() {
        val sender = senderWith("interaction.bind", "interaction.info")

        assertThat(TabCompletion.complete(interaction(), sender, arrayOf("")))
            .containsExactly("bind", "help", "info")
        assertThat(TabCompletion.complete(interaction(), sender, arrayOf("B"))).containsExactly("bind")
    }

    @Test
    fun laterWordsComeFromTheSubCommandsArguments() {
        TabCompletion.contentSource { type -> if (type == "interactions") listOf("shop_keeper", "bank", "shop_door") else listOf() }
        val sender = senderWith("interaction.trigger", "interaction.info")

        assertThat(TabCompletion.complete(interaction(), sender, arrayOf("trigger", "st"))).containsExactly("Steve")
        assertThat(TabCompletion.complete(interaction(), sender, arrayOf("trigger", "Steve", "shop")))
            .containsExactly("shop_door", "shop_keeper")
        assertThat(TabCompletion.complete(interaction(), sender, arrayOf("INFO", ""))).containsExactly("block", "npc")
    }

    @Test
    fun nothingIsSuggestedPastTheLastArgumentOrForAnUnknownSubCommand() {
        val sender = senderWith("interaction.info")

        assertThat(TabCompletion.complete(interaction(), sender, arrayOf("info", "npc", ""))).isEmpty()
        assertThat(TabCompletion.complete(interaction(), sender, arrayOf("nope", ""))).isEmpty()
    }

    @Test
    fun aSubCommandWithoutPermissionSuggestsNothing() {
        TabCompletion.contentSource { listOf("bank") }

        assertThat(TabCompletion.complete(interaction(), senderWith(), arrayOf("bind", ""))).isEmpty()
    }

    @Test
    fun aCommandWithoutSubCommandsCompletesItsOwnArguments() {
        TabCompletion.contentSource { type -> if (type == "citems") listOf("wand", "wizard_hat") else listOf() }
        val cgive = listOf(TabArg.of("Alex"), TabArg.content("citems"), TabArg.NONE)

        assertThat(TabCompletion.complete(cgive, senderWith(), arrayOf("Alex", "wa"))).containsExactly("wand")
        assertThat(TabCompletion.complete(cgive, senderWith(), arrayOf("Alex", "wand", ""))).isEmpty()
    }

    @Test
    fun aLongListIsCut() {
        val many = ArrayList<String>()
        for (i in 0 until TabCompletion.MAX_SUGGESTIONS + 20) many.add("item_$i")

        assertThat(TabCompletion.matching(many, "item")).hasSize(TabCompletion.MAX_SUGGESTIONS)
    }
}
