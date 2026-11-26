package me.hektortm.wossystems.systems.dialogs.cmd.sub;

import me.hektortm.wossystems.WoSSystems;
import me.hektortm.wossystems.database.DAOHub;
import me.hektortm.wossystems.permission.Permissions;
import me.hektortm.wossystems.command.SubCommand;
import me.hektortm.wosCore.Utils;
import me.hektortm.wossystems.command.TabArg;
import org.bukkit.Bukkit;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import java.util.List;

public class Trigger extends SubCommand {

    private final DAOHub hub;

    public Trigger(DAOHub hub) {
        this.hub = hub;
    }


    @Override
    public String getName() {
        return "trigger";
    }

    @Override
    public Permissions getPermission() {
        return Permissions.DIALOG_TRIGGER;
    }

    @Override
    public List<TabArg> arguments() {
        return List.of(TabArg.PLAYER, TabArg.content("dialogs"));
    }

    @Override
    public void execute(CommandSender sender, String[] args) {
        if (args.length == 2) {
            String playerName = args[0];
            String dialogId = args[1].toLowerCase();

            Player targetPlayer = Bukkit.getPlayer(playerName);
            if (targetPlayer == null) {
                sender.sendMessage("Player not found: " + playerName);
                return;
            }


            if (!WoSSystems.getInstance().getDialogueApi().isInDialogue(targetPlayer)) {
                hub.getDialogDAO().showDialog(dialogId, sender, targetPlayer);
            } else {
                if (sender instanceof Player) Utils.info(sender, "dialogs", "info.isindialog");
            }
        } else {
            Utils.info(sender, "dialogs", "info.usage.trigger");
        }



    }
}
