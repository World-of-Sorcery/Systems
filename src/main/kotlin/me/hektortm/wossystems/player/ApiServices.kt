package me.hektortm.wossystems.player

import me.hektortm.wosCore.api.WosApi
import me.hektortm.wossystems.content.ContentRegistry
import java.util.logging.Logger

/**
 * What a DAO needs to work against wos-api, passed as one value:
 * the client (blocking reads), the content registry (definitions), the player
 * sessions (online state) and the writer (background persistence).
 */
@JvmRecord
data class ApiServices(val api: WosApi, val content: ContentRegistry, val sessions: PlayerSessions, val writer: ApiWriter, val log: Logger)
