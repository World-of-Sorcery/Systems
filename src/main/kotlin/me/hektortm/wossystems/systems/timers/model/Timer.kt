package me.hektortm.wossystems.systems.timers.model

import com.google.gson.JsonObject
import me.hektortm.wossystems.content.Json
import me.hektortm.wossystems.database.BaseEntity

/**
 * A timer definition: it counts up from its start until stopped, or until it is
 * older than [maxDuration] seconds, when it is dropped. It runs a
 * command list (like a GUI item's) at its start, finish and new best.
 */
class Timer(
    id: String?,
    val maxDuration: Long,
    startCommands: List<String>,
    finishCommands: List<String>,
    newBestCommands: List<String>,
) : BaseEntity(id) {
    val startCommands: List<String> = java.util.List.copyOf(startCommands)
    val finishCommands: List<String> = java.util.List.copyOf(finishCommands)
    val newBestCommands: List<String> = java.util.List.copyOf(newBestCommands)

    companion object {
        /** A timer as `/v1/content/timers` sends it; a missing list is empty, a missing duration an hour. */
        @JvmStatic
        fun fromJson(j: JsonObject): Timer =
            Timer(
                Json.str(j, "id"), Json.lng(j, "max_duration", 3600), Json.strings(j, "start_commands"),
                Json.strings(j, "finish_commands"), Json.strings(j, "new_best_commands"),
            )
    }
}
