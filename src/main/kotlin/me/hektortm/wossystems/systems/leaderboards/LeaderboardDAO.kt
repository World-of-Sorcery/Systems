package me.hektortm.wossystems.systems.leaderboards

import me.hektortm.wosCore.api.ApiException
import me.hektortm.wosCore.api.WosApi
import me.hektortm.wossystems.content.ApiSource
import me.hektortm.wossystems.content.ContentStore
import me.hektortm.wossystems.content.Json
import me.hektortm.wossystems.player.ApiServices
import me.hektortm.wossystems.player.ApiWriter.Companion.seg
import me.hektortm.wossystems.player.PlayerSessions
import me.hektortm.wossystems.systems.leaderboards.model.Leaderboard
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executor
import java.util.logging.Logger

/**
 * Leaderboards: definitions from `/v1/content/leaderboards`, and each
 * board as this server's realm sees it (`/v1/server/leaderboards/<id>`)
 * plus the own rank of each player online here (`…/ranks`), kept in
 * memory. Placeholders read only that copy, so a hologram never waits on the
 * API; the copy is refreshed off the main thread every 30 seconds and after
 * every change made on this server or announced by another.
 */
class LeaderboardDAO(s: ApiServices) {
    private val api: WosApi = s.api
    private val sessions: PlayerSessions = s.sessions
    private val log: Logger = s.log
    private val store: ContentStore<Leaderboard> = s.content.register(
        ContentStore(
            "leaderboards", "Leaderboard",
            ApiSource.flat(
                s.api, "/v1/content/leaderboards", "id",
                { j ->
                    Leaderboard(
                        Json.str(j, "id"), Json.str(j, "source_type"), Json.str(j, "source_id"),
                        Json.integer(j, "size", 10), Json.str(j, "line_format"), Json.str(j, "empty_line"),
                    )
                },
                s.log,
            ),
        ),
    )
    private val boards: MutableMap<String, Board> = ConcurrentHashMap()

    /** Board id → online player → own rank (also below the shown ranks). */
    private val ranks: MutableMap<String, Map<UUID, Int>> = ConcurrentHashMap()

    /** Runs a blocking read off the main thread (set at enable; direct in tests). */
    @Volatile
    private var async: Executor = Executor { it.run() }

    /** Where refreshes run: an async scheduler task at enable. */
    fun useExecutor(async: Executor) {
        this.async = async
    }

    fun get(id: String): Leaderboard? = store.get(id)

    fun getAll(): Map<String, Leaderboard> = store.asMap()

    /** The board as last read; [Board.EMPTY] before the first answer. Never blocks. */
    fun board(id: String): Board = boards.getOrDefault(id, Board.EMPTY)

    /**
     * The player's own rank, also below the ranks the board shows (read for the
     * players online here); null when they have none or it was not read yet.
     */
    fun rankOf(id: String, uuid: UUID): Int? {
        val own = ranks.getOrDefault(id, mapOf())[uuid]
        if (own != null) return own
        return board(id).entries.firstOrNull { it.uuid == uuid }?.rank
    }

    fun apply(id: String, board: Board) {
        boards[id] = board
    }

    /** A board this server just changed (lock, reset, end …): show its answer, forget the old ranks, read them again. */
    fun applyChange(id: String, board: Board) {
        boards[id] = board
        ranks.remove(id)
        refresh(id)
    }

    /** Reads every defined board again. Blocking: call off the main thread. */
    fun refreshAll() {
        val defined = store.asMap().keys
        boards.keys.retainAll(defined)
        ranks.keys.retainAll(defined)
        for (id in defined) read(id)
    }

    /** Reads one board again, off the main thread. */
    fun refresh(id: String) {
        async.execute { read(id) }
    }

    /** Reads again every board that ranks this source (after a new best time here). */
    fun refreshSource(sourceType: String, sourceId: String) {
        for (def in store.asMap().values) {
            if (sourceType == def.sourceType && sourceId == def.sourceId) refresh(def.id!!)
        }
    }

    private fun read(id: String) {
        val path = "/v1/server/leaderboards/" + seg(id)
        try {
            boards[id] = Board.parse(api.getJson(path))
            val online = sessions.onlineIds().map { it.toString() }
            if (online.isEmpty()) {
                ranks.remove(id)
            } else {
                ranks[id] = Board.parseRanks(api.send("POST", "$path/ranks", mapOf("uuids" to online)))
            }
        } catch (e: ApiException) {
            log.fine("[Leaderboards] could not read " + id + ": " + e.message)
        } catch (e: IllegalStateException) {
            log.fine("[Leaderboards] could not read " + id + ": " + e.message)
        }
    }
}
