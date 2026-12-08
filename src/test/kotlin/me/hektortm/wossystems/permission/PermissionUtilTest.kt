package me.hektortm.wossystems.permission

import org.assertj.core.api.Assertions.assertThat
import org.bukkit.command.CommandSender
import org.junit.jupiter.api.Test
import org.mockito.ArgumentMatchers.anyString
import org.mockito.Mockito.mock
import org.mockito.Mockito.`when`

class PermissionUtilTest {

    private fun senderWith(vararg nodes: String): CommandSender {
        val sender = mock(CommandSender::class.java)
        `when`(sender.hasPermission(anyString())).thenAnswer { call -> nodes.contains(call.getArgument<String>(0)) }
        return sender
    }

    @Test
    fun silentCheckTreatsNoPermissionAsNoRestriction() {
        assertThat(PermissionUtil.hasPermissionNoMsg(senderWith(), null)).isTrue()
    }

    @Test
    fun silentCheckAsksTheSender() {
        val sender = senderWith("citem.give")
        assertThat(PermissionUtil.hasPermissionNoMsg(sender, Permissions.CITEM_GIVE)).isTrue()
        assertThat(PermissionUtil.hasPermissionNoMsg(sender, Permissions.CITEM_REMOVE)).isFalse()
    }

    @Test
    fun anyPermissionPassesWhenOneIsHeld() {
        val sender = senderWith("citem.info")
        assertThat(PermissionUtil.hasAnyPermission(sender, Permissions.CITEM_GIVE, Permissions.CITEM_INFO)).isTrue()
        assertThat(PermissionUtil.hasAnyPermission(sender, Permissions.CITEM_GIVE)).isFalse()
        assertThat(PermissionUtil.hasAnyPermission(sender)).isFalse()
    }
}
