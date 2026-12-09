package me.hektortm.wossystems.systems.interactions.npclook

import me.hektortm.wossystems.systems.interactions.model.InteractionNpcLook

/** Which NPC look rows apply to a player and how they stack. No server types. */
object NpcLookRules {

    private val LEGACY_CODES = Regex("[§&][0-9a-fk-orA-FK-ORxX]")

    /**
     * The profile name of a player shape (what its nameplate shows): the look's name, else the
     * NPC's own, else "npc<id>"; colour codes stripped, 16 letters at most (the protocol's limit).
     */
    fun profileName(lookName: String?, ownName: String?, npcId: Int): String {
        fun clean(s: String?) = s?.replace(LEGACY_CODES, "")?.trim()?.take(16)?.trim()?.ifEmpty { null }
        return clean(lookName) ?: clean(ownName) ?: "npc$npcId"
    }

    /** Whether a player shape's nameplate shows: name_visible wins, a look name shows, else the real NPC's own rule. */
    fun nameTagShown(nameVisible: Boolean?, hasLookName: Boolean, realShown: Boolean): Boolean =
        nameVisible ?: (hasLookName || realShown)

    /**
     * The look of the rows that pass, top to bottom: each passing row's set fields
     * override what earlier passing rows set; a passing row with `break` stops there
     * (no behaviour = `continue`). Null when no row passes.
     */
    fun select(rows: List<InteractionNpcLook>, passes: (InteractionNpcLook) -> Boolean): NpcLookSettings? {
        var look: NpcLookSettings? = null
        for (row in rows) {
            if (!passes(row)) continue
            look = if (look == null) row.settings else merge(look, row.settings)
            if ("break".equals(row.behaviour, ignoreCase = true)) break
        }
        return look
    }

    /** [b]'s set fields over [a]; equipment and variants key by key. */
    fun merge(a: NpcLookSettings, b: NpcLookSettings): NpcLookSettings = NpcLookSettings(
        type = b.type ?: a.type,
        skin = b.skin ?: a.skin,
        name = b.name ?: a.name,
        nameVisible = b.nameVisible ?: a.nameVisible,
        glow = b.glow ?: a.glow,
        glowColor = b.glowColor ?: a.glowColor,
        equipment = a.equipment + b.equipment,
        scale = b.scale ?: a.scale,
        pose = b.pose ?: a.pose,
        onFire = b.onFire ?: a.onFire,
        invisible = b.invisible ?: a.invisible,
        baby = b.baby ?: a.baby,
        variant = a.variant + b.variant,
    )

    /**
     * What the player sees, as one string: a change means the look must be sent again.
     * [typeName] is the resolved type, [filledName] the name with placeholders filled,
     * [skinKey] which signed skin is used (null: none yet).
     */
    fun fingerprint(look: NpcLookSettings, typeName: String, filledName: String?, skinKey: String?): String =
        listOf(
            typeName, filledName, skinKey, look.nameVisible, look.glow, look.glowColor,
            look.equipment.toSortedMap(), look.scale, look.pose, look.onFire, look.invisible, look.baby,
            look.variant.toSortedMap(),
        ).joinToString("|")

    /** Whether going from [oldType] to [newType] can be done without spawning the entity again. */
    fun sameTypeNeedsNoRespawn(oldType: String, newType: String): Boolean = oldType.equals(newType, ignoreCase = true)
}
