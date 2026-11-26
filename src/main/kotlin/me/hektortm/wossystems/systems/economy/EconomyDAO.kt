package me.hektortm.wossystems.systems.economy

import me.hektortm.wosCore.api.ApiException
import me.hektortm.wosCore.api.WosApi
import me.hektortm.wossystems.content.ApiSource
import me.hektortm.wossystems.content.ContentStore
import me.hektortm.wossystems.content.Json
import me.hektortm.wossystems.player.ApiServices
import me.hektortm.wossystems.player.ApiWriter
import me.hektortm.wossystems.player.ApiWriter.Companion.body
import me.hektortm.wossystems.player.PlayerSession
import me.hektortm.wossystems.player.PlayerSessions
import me.hektortm.wossystems.systems.economy.model.Currency
import me.hektortm.wossystems.systems.quests.QuestHooks
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.logging.Logger

/**
 * Currencies and balances. Definitions come from `/v1/content/currencies`;
 * balances live in each player's [PlayerSession]. Every balance change is
 * persisted as one wos-api transaction, which updates the balance and writes the
 * economy log atomically (the legacy code wrote the two separately).
 */
class EconomyDAO(s: ApiServices) {
    private val sessions: PlayerSessions = s.sessions
    private val writer: ApiWriter = s.writer
    private val api: WosApi = s.api
    private val log: Logger = s.log
    private val currencies: ContentStore<Currency> = s.content.register(
        ContentStore(
            "currencies", "Currency",
            ApiSource.flat(
                s.api, "/v1/content/currencies", "id",
                { j ->
                    Currency(
                        Json.str(j, "id"), Json.str(j, "name"),
                        Json.str(j, "icon"), Json.str(j, "color"), Json.bool(j, "hidden_if_zero", false),
                        Json.bool(j, "payable", true), Json.lng(j, "max_balance", 0),
                    )
                },
                log,
            ),
        ),
    )

    /** Portal changes already applied (by log id), so a redelivered message isn't applied twice. */
    private val appliedExternal: MutableSet<Long> = ConcurrentHashMap.newKeySet()

    fun getPlayerCurrency(uuid: UUID, currency: String?): Long {
        if (currency == null) return 0
        return sessions.getOrFetch(uuid)?.balances?.getOrDefault(currency, 0L) ?: 0
    }

    /**
     * Sets a balance to `newAmount`, recording where the change came from
     * (e.g. `"command"`/sender, `"interaction"`/id) in the economy log.
     */
    fun updatePlayerCurrency(uuid: UUID, currency: String, newAmount: Long, sourceType: String?, source: String?) {
        changePlayerCurrency(uuid, currency, sourceType, source) { newAmount }
    }

    /**
     * Changes a balance in one step: `newBalance` gets the current balance and answers the new
     * one, and nothing else can change that balance in between (two gives at once both count).
     * The real change is recorded like [updatePlayerCurrency]. Answers it (delta 0 when nothing
     * changed or the player is unknown).
     */
    fun changePlayerCurrency(uuid: UUID, currency: String, sourceType: String?, source: String?, newBalance: (Long) -> Long): Long {
        val s = sessions.getOrFetch(uuid)
        if (s == null) {
            log.warning("[Economy] cannot change $currency for unknown player $uuid")
            return 0
        }
        val change = changeBalance(s.balances, currency, newBalance)
        val delta = change.delta
        if (delta == 0L) return 0
        QuestHooks.report(uuid, "currency", "balance_reached", mapOf("currency" to currency, "amount" to change.current.toString()))
        if (delta > 0) QuestHooks.report(uuid, "currency", "earned", mapOf("currency" to currency, "amount" to delta.toString()))
        writer.postOnce(
            "/v1/economy/transactions",
            body(
                "uuid", uuid.toString(), "currency", currency, "delta", delta,
                "source_type", sourceType, "source", source ?: "",
            ),
        )
        return delta
    }

    /** One balance change: before, after, and by how much. */
    data class BalanceChange(val previous: Long, val current: Long) {
        val delta: Long
            get() = current - previous
    }

    /**
     * Moves `amount` from one player to the other: both cached balances
     * change together, and the move is persisted as ONE wos-api transfer
     * (debit, credit and both log rows in a single database transaction), so
     * money is never created or lost in between. The caller checks the funds.
     *
     * @return false when either player's data isn't available
     */
    fun transfer(from: UUID, to: UUID, currency: String, amount: Long, sourceType: String?, source: String?): Boolean {
        val sender = sessions.getOrFetch(from)
        val receiver = sessions.getOrFetch(to)
        if (sender == null || receiver == null) {
            log.warning("[Economy] cannot move $currency between $from and $to: player data missing")
            return false
        }
        sender.balances.merge(currency, -amount, Long::plus)
        receiver.balances.merge(currency, amount, Long::plus)
        writer.postOnce(
            "/v1/economy/transfers",
            body(
                "from", from.toString(), "to", to.toString(), "currency", currency, "amount", amount,
                "source_type", sourceType, "source", source ?: "",
            ),
        )
        return true
    }

    /** A balance change made outside the game: whose, which currency, by how much, and its log id. */
    @JvmRecord
    data class ExternalChange(val uuid: UUID, val currency: String, val delta: Long, val logId: Long) {
        companion object {
            /** Parses "uuid|currency|delta|logId" (what wos-api sends); null if it isn't that. */
            @JvmStatic
            fun parse(message: String?): ExternalChange? {
                val parts = message?.split("|")?.dropLastWhile { it.isEmpty() } ?: listOf()
                if (parts.size != 4 || parts[1].isBlank()) return null
                return try {
                    ExternalChange(UUID.fromString(parts[0]), parts[1], parts[2].toLong(), parts[3].toLong())
                } catch (e: IllegalArgumentException) {
                    null
                }
            }
        }
    }

    /**
     * Applies a balance change wos-api made itself (a portal adjustment) to the
     * online player's cached balance. It is NOT sent back to wos-api — it
     * already happened there. An offline player needs nothing: their balances
     * load fresh at the next login. Call on the main thread.
     */
    fun applyExternalChange(message: String?) {
        val change = ExternalChange.parse(message)
        if (change == null) {
            log.warning("[Economy] ignoring a malformed balance change: $message")
            return
        }
        if (appliedExternal.size > 10_000) appliedExternal.clear()
        if (!appliedExternal.add(change.logId)) return // already applied
        val s = sessions.get(change.uuid) ?: return
        s.balances.merge(change.currency, change.delta) { a, b -> maxOf(0, a + b) }
    }

    /**
     * The uuid of a player who has been on the server, by name (any case), or
     * null if there is none. Blocking — call off the main thread.
     */
    fun findPlayerUuid(name: String): UUID? =
        try {
            val player = api.getJson("/v1/players/by-name/" + ApiWriter.seg(name)).asJsonObject
            UUID.fromString(Json.str(player, "uuid"))
        } catch (e: ApiException) {
            if (!e.isNotFound) log.warning("[Economy] looking up player " + name + " failed: " + e.message)
            null
        } catch (malformed: IllegalArgumentException) {
            log.warning("[Economy] looking up player " + name + ": unexpected answer (" + malformed.message + ")")
            null
        } catch (malformed: IllegalStateException) {
            log.warning("[Economy] looking up player " + name + ": unexpected answer (" + malformed.message + ")")
            null
        }

    // ─── Currency definitions ───────────────────────────────────────────────────

    /** Every currency definition, keyed by id (read-only view). */
    fun getCurrencies(): Map<String, Currency> = currencies.asMap()

    fun currencyExists(id: String?): Boolean = currencies.exists(id)

    /** Force-refreshes the currency definitions from the API. Blocking — call off the main thread. */
    fun reloadCurrencies() {
        try {
            currencies.preload()
        } catch (e: ApiException) {
            log.severe("[Economy] reloading currencies failed: " + e.message)
        }
    }

    companion object {
        /**
         * Applies `newBalance` to one balance of a session's concurrent map atomically
         * (`compute`): the read and the write are one step, so changes made at the same time
         * from two threads are both kept. A missing balance is 0.
         */
        @JvmStatic
        fun changeBalance(balances: MutableMap<String, Long>, currency: String, newBalance: (Long) -> Long): BalanceChange {
            var previous = 0L
            val current = balances.compute(currency) { _, old ->
                previous = old ?: 0L
                newBalance(previous)
            }!!
            return BalanceChange(previous, current)
        }
    }
}
