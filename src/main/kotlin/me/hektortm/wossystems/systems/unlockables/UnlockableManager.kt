package me.hektortm.wossystems.systems.unlockables

import me.hektortm.wossystems.database.DAOHub
import me.hektortm.wossystems.util.Operations
import org.bukkit.OfflinePlayer
import java.util.UUID

/**
 * Service layer for player unlockable content.
 *
 * Delegates all persistence to [UnlockableDAO] via the [DAOHub]. Unlockables are flags
 * that can be permanently or temporarily granted to players and are checked by the
 * condition system.
 */
class UnlockableManager(private val hub: DAOHub) {

    /** Grants ([Operations.GIVE]) or revokes ([Operations.TAKE]) an unlockable for a player. */
    fun modifyUnlockable(uuid: UUID, id: String, action: Operations) {
        hub.unlockableDAO.modifyUnlockable(uuid, id, action)
    }

    /** `true` if the player holds the given unlockable as a *permanent* (non-temp) entry. */
    fun hasPlayerUnlockable(p: OfflinePlayer, id: String?): Boolean = hub.unlockableDAO.getPlayerUnlockable(p, id)

    /** `true` if the player holds the given unlockable as a *temporary* entry. */
    fun getPlayerTempUnlockable(p: OfflinePlayer, id: String?): Boolean = hub.unlockableDAO.getPlayerTempUnlockable(p, id)
}
