package me.hektortm.wossystems.player;

import me.hektortm.wossystems.database.DAOHub;
import me.hektortm.wossystems.WoSSystems;
import me.hektortm.wossystems.systems.economy.cmd.Coinflip;
import me.hektortm.wossystems.systems.unlockables.UnlockableManager;
import me.hektortm.wosCore.WoSCore;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerQuitEvent;

import java.util.UUID;

public class QuitListener implements Listener {

    private final UnlockableManager manager;
    private final DAOHub hub;
    private final WoSCore core;
    private final Coinflip coinflip;
    private final WoSSystems plugin;

    public QuitListener(WoSCore core, UnlockableManager manager, DAOHub hub, Coinflip coinflip, WoSSystems plugin) {
        this.core = core;
        this.manager = manager;
        this.hub = hub;
        this.coinflip = coinflip;
        this.plugin = plugin;
    }


    @EventHandler
    public void leaveEvent(PlayerQuitEvent event) {
        Player p = event.getPlayer();
        UUID uuid = p.getUniqueId();

        event.setQuitMessage(null);

        if (coinflip.challengeQueue.containsKey(uuid)) {
            coinflip.challengeQueue.remove(uuid);
        }

        plugin.getBossBarManager().removeBossBar(p);
        // Queued write, non-blocking. Skipped when it already ran for a hand-off to another server.
        if (!hub.getSessions().wasLeavingSaved(uuid)) hub.getUnlockableDAO().removeAllTemps(uuid);
        plugin.getInteractionManager().getHologramManager().removeAllHolograms(p);
        plugin.getInteractionManager().getDisplayManager().removeAllDisplays(p);
        plugin.getInteractionManager().removeClickCooldowns(p);
        plugin.getPlayerRegions().remove(uuid);




    }


}
