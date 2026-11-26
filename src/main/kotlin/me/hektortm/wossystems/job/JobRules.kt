package me.hektortm.wossystems.job

import me.hektortm.wosCore.WoSCore
import me.hektortm.wosCore.server.ServerIdentity

/**
 * Which server runs the scheduled, server-wide work (time-event interactions, the daily reset).
 * Player progress is kept per realm in the API (live: hub + live; test: backend + staging), so
 * each realm needs exactly one runner: `live` for the live realm, `staging` for the
 * test realm. Hub and backend never run it. A server without a tag is today's single legacy
 * server and keeps running everything.
 */
object JobRules {

    @JvmStatic
    fun runsScheduled(id: ServerIdentity): Boolean {
        if (!id.configured()) return true
        return "live" == id.tag() || "staging" == id.tag()
    }

    /** [runsScheduled] for this server (Core's identity). */
    @JvmStatic
    fun runsScheduled(): Boolean = runsScheduled(WoSCore.identity())
}
