package me.hektortm.wossystems.systems.resourcepack

import java.util.UUID

/** What the server knows about a player's client, from ViaVersion and Floodgate when they are installed. */
interface ClientInfo {

    /** The client's protocol version, or -1 when unknown (ViaVersion absent or any error). */
    fun protocol(player: UUID): Int

    /** True for a Bedrock player (Floodgate); false when Floodgate is absent. */
    fun bedrock(player: UUID): Boolean

    companion object {
        /** Both plugins are reached by reflection so neither is a build dependency. */
        @JvmStatic
        fun reflective(): ClientInfo = object : ClientInfo {
            override fun protocol(player: UUID): Int =
                try {
                    val via = Class.forName("com.viaversion.viaversion.api.Via")
                    val api = via.getMethod("getAPI").invoke(null)
                    val m = api.javaClass.getMethod("getPlayerProtocolVersion", UUID::class.java)
                    m.isAccessible = true
                    val version = m.invoke(api, player)
                    val get = version.javaClass.getMethod("getVersion")
                    get.isAccessible = true
                    get.invoke(version) as Int
                } catch (t: Throwable) {
                    -1
                }

            override fun bedrock(player: UUID): Boolean =
                try {
                    val api = Class.forName("org.geysermc.floodgate.api.FloodgateApi")
                    val instance = api.getMethod("getInstance").invoke(null)
                    api.getMethod("isFloodgatePlayer", UUID::class.java).invoke(instance, player) as Boolean
                } catch (t: Throwable) {
                    false
                }
        }
    }
}
