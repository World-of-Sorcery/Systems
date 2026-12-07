package me.hektortm.wossystems.systems.magic.cmd

import me.hektortm.wosCore.Utils
import me.hektortm.wossystems.systems.magic.MagicSystem
import me.hektortm.wossystems.systems.magic.MagicText
import org.bukkit.command.CommandExecutor
import org.bukkit.entity.Player
import org.bukkit.plugin.Plugin

/**
 * The magic commands (spec §10): `/spell` ([SpellCommands]), `/mana` ([ManaCommands]),
 * `/wand` ([WandCommands]) and `/spells` (the spellbook). Content runs them as the console
 * (`spell learn @p ember` …), so they answer only a player who typed them, except for errors.
 */
object MagicCommands {

    @JvmStatic
    fun spell(plugin: Plugin, magic: MagicSystem): CommandExecutor = SpellCommands(plugin, magic).command()

    @JvmStatic
    fun mana(magic: MagicSystem): CommandExecutor = ManaCommands(magic).command()

    @JvmStatic
    fun wand(magic: MagicSystem): CommandExecutor = WandCommands(magic).command()

    @JvmStatic
    fun spells(magic: MagicSystem): CommandExecutor = CommandExecutor { sender, _, _, _ ->
        if (sender is Player) magic.spellbook.open(sender) else Utils.error(sender, MagicText.FILE, "error.players_only")
        true
    }
}
