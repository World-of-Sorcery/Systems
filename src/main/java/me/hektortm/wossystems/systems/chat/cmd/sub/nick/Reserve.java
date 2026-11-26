package me.hektortm.wossystems.systems.chat.cmd.sub.nick;

import me.hektortm.wossystems.WoSSystems;
import me.hektortm.wossystems.systems.chat.NicknameManager;
import me.hektortm.wossystems.permission.Permissions;
import me.hektortm.wossystems.command.SubCommand;
import me.hektortm.wosCore.Utils;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

import java.util.UUID;

public class Reserve extends SubCommand {
    private final WoSSystems plugin = WoSSystems.getPlugin(WoSSystems.class);
    private final NicknameManager manager = plugin.getNickManager();

    @Override
    public String getName() {
        return "reserve";
    }

    @Override
    public Permissions getPermission() {
        return Permissions.NICK_RESERVE;
    }

    @Override
    public void execute(CommandSender sender, String[] args) {
        Player p = (Player) sender;
        UUID uuid = p.getUniqueId();
        if (args.length == 0) {
            String reserved = manager.getPlayersReservedNick(uuid);
            if (reserved != null) Utils.successMsg1Value(p, "nicknames", "nick.reserved-currently", "%nick%", reserved);
            else Utils.error(p, "nicknames", "error.no-reserved");
        }
        else if (args.length == 1) {
            String nick = args[0];
            if (manager.getPlayersReservedNick(uuid) != null) {
                Utils.error(p, "nicknames", "error.reserved-limit");
                return;
            }
            manager.reserveNickname(uuid, nick);
            Utils.successMsg1Value(p, "nicknames", "nick.reserved", "%nick%", nick);
        }
    }
}
