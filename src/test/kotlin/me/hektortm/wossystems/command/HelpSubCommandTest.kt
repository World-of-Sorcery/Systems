package me.hektortm.wossystems.command

import me.hektortm.wossystems.permission.Permissions
import org.assertj.core.api.Assertions.assertThat
import org.bukkit.command.CommandSender
import org.junit.jupiter.api.Test

/** Unit tests for [HelpSubCommand]: which sub-commands a help message lists. */
class HelpSubCommandTest {

    private fun sub(subName: String, subPermission: Permissions?): SubCommand =
        object : SubCommand() {
            override val name = subName
            override val permission = subPermission
            override fun execute(sender: CommandSender, args: Array<String>) {}
        }

    @Test
    fun subCommandsSharingAPermissionAreBothListed() {
        val subs = listOf(
            sub("bind", Permissions.INTER_BIND),
            sub("npcbind", Permissions.INTER_BIND),
        )

        assertThat(HelpSubCommand.visibleNames(subs) { true }).containsExactly("bind", "npcbind")
    }

    @Test
    fun onlyWhatTheSenderMayUseIsListed() {
        val subs = listOf(
            sub("open", null),
            sub("playerview", Permissions.GUI_PLAYERVIEW),
        )

        assertThat(HelpSubCommand.visibleNames(subs) { false }).containsExactly("open")
    }

    @Test
    fun anAliasAndTheHelpCommandAreNotListedTwice() {
        val view = sub("playerview", Permissions.GUI_PLAYERVIEW)
        val subs = listOf(view, view, sub("help", null))

        assertThat(HelpSubCommand.visibleNames(subs) { true }).containsExactly("playerview")
    }
}
