package me.hektortm.wossystems.systems.citems.cmd

import me.hektortm.wosCore.Utils
import me.hektortm.wossystems.systems.citems.CitemManager
import me.hektortm.wossystems.systems.citems.cmd.sub.CitemArgs
import org.assertj.core.api.Assertions.assertThat
import org.bukkit.Bukkit
import org.bukkit.command.Command
import org.bukkit.command.ConsoleCommandSender
import org.bukkit.entity.Player
import org.junit.jupiter.api.Test
import org.mockito.Mockito.mock
import org.mockito.Mockito.mockStatic
import org.mockito.Mockito.verify
import org.mockito.Mockito.verifyNoInteractions

/** `/cgive` runs the same give as `/citem give`, with its own usage text. */
class CgiveCommandTest {
    private val manager = mock(CitemManager::class.java)
    private val console = mock(ConsoleCommandSender::class.java)
    private val command = mock(Command::class.java)

    @Test
    fun givesThePlayerTheItemAndAmount() {
        val alex = mock(Player::class.java)
        mockStatic(Bukkit::class.java).use { bukkit ->
            bukkit.`when`<Any> { Bukkit.getPlayer("Alex") }.thenReturn(alex)
            CgiveCommand(manager).onCommand(console, command, "cgive", arrayOf("Alex", "wand", "3"))
        }
        verify(manager).giveCitem(console, alex, "wand", 3)
    }

    @Test
    fun aBadAmountShowsTheCgiveUsage() {
        mockStatic(Utils::class.java).use { utils ->
            CgiveCommand(manager).onCommand(console, command, "cgive", arrayOf("Alex", "wand", "many"))
            utils.verify { Utils.info(console, "citems", "info.usage.cgive") }
        }
        verifyNoInteractions(manager)
    }

    @Test
    fun theArgumentsArePlayerItemAndAnOptionalAmount() {
        assertThat(CitemArgs.amount(arrayOf("Alex", "wand"))).isEqualTo(1)
        assertThat(CitemArgs.amount(arrayOf("Alex", "wand", "12"))).isEqualTo(12)
        assertThat(CitemArgs.amount(arrayOf("Alex", "wand", "+2"))).isEqualTo(2) // as Integer.parseInt read it
        assertThat(CitemArgs.amount(arrayOf("Alex", "wand", "x"))).isNull()
        assertThat(CitemArgs.amount(arrayOf("Alex"))).isNull()
        assertThat(CitemArgs.amount(arrayOf("Alex", "wand", "1", "2"))).isNull()
    }
}
