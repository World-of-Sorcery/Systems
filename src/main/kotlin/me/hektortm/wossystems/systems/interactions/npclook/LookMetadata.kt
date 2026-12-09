package me.hektortm.wossystems.systems.interactions.npclook

import com.github.retrooper.packetevents.protocol.entity.data.EntityData
import com.github.retrooper.packetevents.protocol.entity.data.EntityDataTypes
import com.github.retrooper.packetevents.protocol.entity.pose.EntityPose
import com.github.retrooper.packetevents.protocol.entity.villager.VillagerData
import com.github.retrooper.packetevents.protocol.entity.villager.profession.VillagerProfessions
import com.github.retrooper.packetevents.protocol.entity.villager.type.VillagerTypes
import net.kyori.adventure.text.Component
import java.util.Optional

/**
 * The entity data a player sees for a looked-at NPC. Indexes were read from Paper 1.21.8's and
 * 1.21.10's own entity classes (pinned in LookMetadataTest); they are the same in both except the
 * player's skin parts, which [playerSkinParts] picks by the server's version.
 */
object LookMetadata {

    /** Entity (0–7) and LivingEntity (8–14): what every living type has at the same index. */
    const val SHARED_MAX_INDEX = 14

    const val FLAGS = 0
    const val NAME = 2
    const val NAME_VISIBLE = 3
    const val POSE = 6
    const val VILLAGER_DATA = 18
    const val SHEEP_WOOL = 17
    const val HORSE_VARIANT = 18

    /**
     * Where a player keeps its skin parts: 17 up to 1.21.8; from 1.21.9 the new Avatar class holds
     * main hand (15) and skin parts (16), and 17 is the absorption float — a byte there makes the
     * client drop the connection ("Network Protocol Error"). Unknown or newer versions: 16.
     */
    fun playerSkinParts(minecraftVersion: String): Int {
        val parts = minecraftVersion.trim().split('.').map { it.toIntOrNull() ?: return 16 }
        val (major, minor, patch) = List(3) { parts.getOrElse(it) { 0 } }
        val before1219 = major == 1 && (minor < 21 || (minor == 21 && patch < 9))
        return if (before1219) 17 else 16
    }

    private const val FIRE = 0x01
    private const val CROUCH = 0x02
    private const val INVISIBLE = 0x20
    private const val GLOW = 0x40

    /** Every outer layer of a player skin (cape, jacket, sleeves, trousers, hat). */
    private const val ALL_SKIN_PARTS: Byte = 0x7F

    /** What kind of type-specific data a type takes. */
    enum class Kind { VILLAGER, SHEEP, HORSE, PLAYER, OTHER }

    /**
     * The type-specific facts of the shown type: where its baby flag is (null: none), its kind, and
     * for a player where its skin parts are (depends on the server's version, see [playerSkinParts]).
     */
    data class Extras(val babyIndex: Int?, val kind: Kind, val skinPartsIndex: Int? = null)

    private val DYE_COLORS = listOf(
        "white", "orange", "magenta", "light_blue", "yellow", "lime", "pink", "gray",
        "light_gray", "cyan", "purple", "blue", "brown", "green", "red", "black",
    )
    private val HORSE_COLORS = listOf("white", "creamy", "chestnut", "brown", "black", "gray", "dark_brown")

    private val POSES = mapOf(
        "standing" to EntityPose.STANDING,
        "crouching" to EntityPose.CROUCHING,
        "sleeping" to EntityPose.SLEEPING,
        "swimming" to EntityPose.SWIMMING,
    )

    /**
     * The entries to send for [server] under [look].
     *
     * [server] is either a metadata packet the server sends (`full = false`: only what it
     * carries is changed, nothing is added) or the NPC's whole current data (`full = true`:
     * what the look sets is added where missing). Entries past [SHARED_MAX_INDEX] belong to
     * the real type and are dropped unless [sameType]. [name] is the look's name, filled in.
     */
    fun compose(
        server: List<EntityData<*>>,
        look: NpcLookSettings,
        name: Component?,
        extras: Extras,
        sameType: Boolean,
        full: Boolean,
    ): List<EntityData<*>> {
        val out = LinkedHashMap<Int, EntityData<*>>()
        for (e in server) if (sameType || e.index <= SHARED_MAX_INDEX) out[e.index] = e

        fun set(index: Int, entry: () -> EntityData<*>?) {
            if (!full && index !in out) return
            entry()?.let { out[index] = it }
        }

        if (look.onFire != null || look.invisible != null || look.glow != null || look.pose != null) {
            set(FLAGS) { EntityData(FLAGS, EntityDataTypes.BYTE, flags(byteOf(out[FLAGS]), look).toByte()) }
        }
        if (name != null) set(NAME) { EntityData(NAME, EntityDataTypes.OPTIONAL_ADV_COMPONENT, Optional.of(name)) }
        look.nameVisible?.let { v -> set(NAME_VISIBLE) { EntityData(NAME_VISIBLE, EntityDataTypes.BOOLEAN, v) } }
        POSES[look.pose]?.let { p -> set(POSE) { EntityData(POSE, EntityDataTypes.ENTITY_POSE, p) } }

        val baby = extras.babyIndex
        if (baby != null && look.baby != null) set(baby) { EntityData(baby, EntityDataTypes.BOOLEAN, look.baby) }

        when (extras.kind) {
            Kind.VILLAGER -> set(VILLAGER_DATA) { villager(out[VILLAGER_DATA], look.variant) }
            Kind.SHEEP -> look.variant["sheep_color"]?.let { c ->
                val color = DYE_COLORS.indexOf(c)
                if (color >= 0) set(SHEEP_WOOL) {
                    val sheared = byteOf(out[SHEEP_WOOL]) and 0x10
                    EntityData(SHEEP_WOOL, EntityDataTypes.BYTE, (sheared or color).toByte())
                }
            }
            Kind.HORSE -> look.variant["horse_color"]?.let { c ->
                val color = HORSE_COLORS.indexOf(c)
                if (color >= 0) set(HORSE_VARIANT) {
                    val markings = ((out[HORSE_VARIANT]?.value as? Int) ?: 0) and 0xFF00
                    EntityData(HORSE_VARIANT, EntityDataTypes.INT, markings or color)
                }
            }
            Kind.PLAYER -> extras.skinPartsIndex?.let { i -> set(i) { EntityData(i, EntityDataTypes.BYTE, ALL_SKIN_PARTS) } }
            Kind.OTHER -> Unit
        }
        return out.values.toList()
    }

    private fun byteOf(e: EntityData<*>?): Int = ((e?.value as? Byte)?.toInt() ?: 0) and 0xFF

    /** The flag byte [base] with the bits the look sets. */
    private fun flags(base: Int, look: NpcLookSettings): Int {
        var f = base
        fun bit(mask: Int, on: Boolean?) {
            if (on != null) f = if (on) f or mask else f and mask.inv()
        }
        bit(FIRE, look.onFire)
        bit(INVISIBLE, look.invisible)
        bit(GLOW, look.glow)
        if (look.pose in POSES) bit(CROUCH, look.pose == "crouching")
        return f
    }

    /** Villager data with the look's type and profession over [current]; null when the look names neither (validly). */
    private fun villager(current: EntityData<*>?, variant: Map<String, String>): EntityData<*>? {
        val type = variant["villager_type"]?.let { VillagerTypes.getByName(it) }
        val profession = variant["profession"]?.let { VillagerProfessions.getByName(it) }
        if (type == null && profession == null) return null
        val old = current?.value as? VillagerData
        val data = VillagerData(
            type ?: old?.type ?: VillagerTypes.PLAINS,
            profession ?: old?.profession ?: VillagerProfessions.NONE,
            old?.level ?: 1,
        )
        return EntityData(VILLAGER_DATA, EntityDataTypes.VILLAGER_DATA, data)
    }
}
