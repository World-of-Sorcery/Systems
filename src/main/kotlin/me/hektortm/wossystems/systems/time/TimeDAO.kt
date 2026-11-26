package me.hektortm.wossystems.systems.time

import com.google.gson.JsonObject
import me.hektortm.wosCore.api.ApiException
import me.hektortm.wosCore.api.WosApi
import me.hektortm.wossystems.content.ApiSource
import me.hektortm.wossystems.content.ContentRegistry
import me.hektortm.wossystems.content.ContentStore
import me.hektortm.wossystems.content.Json
import me.hektortm.wossystems.systems.time.model.Activity
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.util.EnumSet
import java.util.Optional
import java.util.logging.Logger

/**
 * Scheduled time events ("activities"), served from `/v1/content/timeevents`, and the
 * one time zone their start times are written in (`/v1/content/timeevent-settings`).
 */
class TimeDAO(registry: ContentRegistry, private val api: WosApi, private val log: Logger) {

    private val store: ContentStore<Activity>

    @Volatile
    private var zone: ZoneId = DEFAULT_ZONE

    init {
        val rows = ApiSource.flat(api, "/v1/content/timeevents", "id", { j -> read(j, log) }, log)
        // The zone is loaded with every full load of the events (start, full reload), off the main thread like them.
        store = registry.register(
            ContentStore(
                "timeevents", "Time Event",
                object : ContentStore.Source<Activity> {
                    @Throws(ApiException::class)
                    override fun loadAll(): Map<String, Activity> {
                        loadZone()
                        return rows.loadAll()
                    }

                    @Throws(ApiException::class)
                    override fun loadOne(id: String): Optional<Activity> = rows.loadOne(id)
                },
            ),
        )
    }

    /** Every time-event definition. */
    fun getAllActivities(): List<Activity> = ArrayList(store.all())

    /** The store, for those that follow reloads ([ContentStore.onChange]). */
    fun store(): ContentStore<Activity> = store

    /** The schedule time zone: every [Activity.startsAt] is a wall clock time in it. */
    fun zone(): ZoneId = zone

    /** Keeps the zone it has when the API can't be asked or answers something unusable. */
    private fun loadZone() {
        try {
            val answer = api.getJson("/v1/content/timeevent-settings")
            zone = ZoneId.of(Json.str(answer.asJsonObject, "timezone"))
        } catch (e: ApiException) {
            log.warning("[Time Events] The schedule time zone could not be loaded (" + e.message + "); using " + zone + ".")
        } catch (e: RuntimeException) {
            log.warning("[Time Events] The schedule time zone could not be loaded (" + e.message + "); using " + zone + ".")
        }
    }

    companion object {
        /** Used until the API has answered, and when it can't be asked. */
        @JvmField
        val DEFAULT_ZONE: ZoneId = ZoneId.of("Europe/Berlin")

        /** A row as the scheduler uses it; a row that can't be read is logged and never happens. */
        private fun read(j: JsonObject, log: Logger): Activity =
            try {
                fromJson(j)
            } catch (e: RuntimeException) {
                val id = Json.str(j, "id")
                log.warning("[Time Events] '" + id + "' has a schedule that can't be read (" + e.message + "); it is treated as switched off.")
                Activity(id, false, Json.str(j, "name"), null, null, 0, Activity.Repeat.NONE, 1, setOf(), null, null, null)
            }

        /**
         * The API's row: `starts_at` "2026-11-14T20:00:00" (no offset), `repeat` one of
         * none / daily / weekly / monthly / yearly, `repeat_weekdays` 1 = Monday … 7 = Sunday,
         * `repeat_until` "2026-12-31" or null.
         *
         * @throws RuntimeException when a value can't be read
         */
        @JvmStatic
        fun fromJson(j: JsonObject): Activity {
            val weekdays = EnumSet.noneOf(DayOfWeek::class.java)
            for (day in Json.array(j, "repeat_weekdays")) weekdays.add(DayOfWeek.of(day.asInt))
            val until = Json.str(j, "repeat_until")
            return Activity(
                Json.str(j, "id"),
                Json.bool(j, "is_enabled", false),
                Json.str(j, "name"),
                Json.str(j, "message"),
                LocalDateTime.parse(Json.str(j, "starts_at")),
                Json.integer(j, "duration_minutes", 0),
                Activity.Repeat.of(Json.str(j, "repeat")),
                Json.integer(j, "repeat_interval", 1),
                weekdays,
                if (until.isNullOrEmpty()) null else LocalDate.parse(until),
                Json.str(j, "start_interaction"),
                Json.str(j, "end_interaction"),
            )
        }
    }
}
