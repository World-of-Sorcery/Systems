package me.hektortm.wossystems.systems.economy

import me.hektortm.wossystems.WoSSystems
import me.hektortm.wossystems.database.DAOHub
import me.hektortm.wossystems.systems.economy.model.Currency
import me.hektortm.wossystems.util.Operations
import java.util.UUID
import org.bukkit.plugin.java.JavaPlugin

/**
 * Service layer for the economy system.
 *
 * Provides high-level currency operations (give, take, set, reset) by
 * computing the new balance and delegating persistence to [EconomyDAO] via the
 * [DAOHub]. Only online players can have their currency modified;
 * calls for offline players are silently ignored.
 *
 * @param hub the DAO hub used to access economy persistence
 */
class EcoManager(private val hub: DAOHub) {
    private val plugin: WoSSystems = JavaPlugin.getPlugin(WoSSystems::class.java)

    /**
     * Modifies a currency balance for an online player. The operation is
     * computed locally and then persisted via the DAO. [Operations.TAKE]
     * will floor the balance at zero rather than allowing negatives.
     */
    fun modifyCurrency(uuid: UUID, currency: String, amount: Long, operation: Operations): Long =
        modifyCurrency(uuid, currency, amount, operation, "plugin", null)

    /**
     * Modifies a currency balance for an online player and records where the
     * change came from in the economy log (one atomic wos-api transaction).
     * [Operations.TAKE] floors the balance at zero, and nothing takes a
     * balance above the currency's maximum (a reward that doesn't fit is cut
     * to what does).
     *
     * @param sourceType category of the source (e.g. `"command"`, `"interaction"`)
     * @param source     specific source (e.g. the command sender or interaction id); may be null
     * @return by how much the balance really changed (negative when it went down, 0 when nothing changed)
     */
    fun modifyCurrency(uuid: UUID, currency: String, amount: Long, operation: Operations, sourceType: String?, source: String?): Long {
        plugin.server.getPlayer(uuid) ?: return 0 // online players only

        val def = getCurrencies()[currency]
        // One step from the balance read to the balance written: a change made at the same
        // time (another thread, a portal adjustment) is not overwritten.
        return hub.economyDAO.changePlayerCurrency(uuid, currency, sourceType, source) { current ->
            newBalance(def, current, amount, operation)
        }
    }

    /**
     * Moves `amount` of a currency from one online player to another as
     * one atomic transfer (see [EconomyDAO.transfer]).
     *
     * Nothing moves unless all of it can: the sender must afford it, and the
     * receiver must be able to hold it (the currency's maximum).
     */
    fun transfer(from: UUID, to: UUID, currency: String, amount: Long, sourceType: String?, source: String?): Transfer {
        if (amount <= 0 || from == to) return Transfer.FAILED
        if (!hasEnoughCurrency(from, currency, amount)) return Transfer.NO_FUNDS
        val def = getCurrencies()[currency]
        val receiving = getCurrencyBalance(to, currency) + amount
        if (def != null && def.clamp(receiving) != receiving) return Transfer.RECEIVER_FULL
        return if (hub.economyDAO.transfer(from, to, currency, amount, sourceType, source)) Transfer.DONE else Transfer.FAILED
    }

    /** How a [transfer] went. */
    enum class Transfer { DONE, NO_FUNDS, RECEIVER_FULL, FAILED }

    /**
     * The currency a player means: by id, else by name, in any case ("gold",
     * "Gold", "Gold_Coins" for "Gold Coins"). Null if there is none.
     */
    fun findCurrency(typed: String?): Currency? = findCurrency(getCurrencies(), typed)

    /** The uuid of a player by name, online or not; null if unknown. Blocking — call off the main thread. */
    fun findPlayerUuid(name: String): UUID? = hub.economyDAO.findPlayerUuid(name)

    /** All currency definitions keyed by currency ID. */
    fun getCurrencies(): Map<String, Currency> = hub.economyDAO.getCurrencies()

    /**
     * The current balance for a player and currency: served from the session for online
     * players, loaded from wos-api for offline ones; `0` if the player has no entry.
     */
    fun getCurrencyBalance(uuid: UUID, currency: String): Long = hub.economyDAO.getPlayerCurrency(uuid, currency)

    /** `true` if a currency with the given ID is defined. */
    fun currencyExists(id: String?): Boolean = hub.economyDAO.currencyExists(id)

    /** `true` if the player's balance in the given currency is at least `amount`. */
    fun hasEnoughCurrency(uuid: UUID, currency: String, amount: Long): Boolean = getCurrencyBalance(uuid, currency) >= amount

    companion object {
        /** The balance after an operation, within the currency's limits (an unknown currency has none). */
        @JvmStatic
        fun newBalance(currency: Currency?, current: Long, amount: Long, operation: Operations): Long {
            val wanted = when (operation) {
                Operations.GIVE -> current + amount
                Operations.TAKE -> current - amount
                Operations.SET -> amount
                Operations.RESET -> 0
            }
            return currency?.clamp(wanted) ?: maxOf(0, wanted)
        }

        @JvmStatic
        fun findCurrency(currencies: Map<String, Currency>, typed: String?): Currency? {
            if (typed.isNullOrBlank()) return null
            val wanted = typed.trim { it <= ' ' }
            currencies[wanted]?.let { return it }
            for ((key, value) in currencies) {
                if (key.equals(wanted, ignoreCase = true)) return value
            }
            val spaced = wanted.replace('_', ' ')
            return currencies.values.firstOrNull { spaced.equals(it.name, ignoreCase = true) }
        }
    }
}
