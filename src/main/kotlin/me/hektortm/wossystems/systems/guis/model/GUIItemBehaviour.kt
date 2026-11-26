package me.hektortm.wossystems.systems.guis.model

/**
 * What a GUI item does besides its commands, as set in the AdminPortal: how it
 * looks (player-head texture or a custom item), its cost, cooldown, extra
 * click types, trade, whether it can be clicked, and what happens after a
 * successful click.
 *
 * @param headTexture      a player head's skin: a texture URL, the base64 value or a player name; may hold placeholders like {player_name} (null: none)
 * @param citemId          show this custom item instead of the material (null: none)
 * @param citemName        with a custom item: keep its name (else the config's display name)
 * @param citemLore        with a custom item: "citem" (its lore), "config" (the config's) or "both" (its, then the config's)
 * @param costCurrency     currency charged on a successful click (null: free)
 * @param costAmount       how much of it (0: free)
 * @param showCost         add the cost to the item's lore
 * @param cooldownId       a cooldown started by a successful click (null: none)
 * @param cooldownActions  run instead of the click while the cooldown runs (empty: the GUI's)
 * @param postUse          "default" (the GUI's), "stay", "close", "next", "previous", "page" or "gui"
 * @param postUseTarget    the page number ("page") or GUI id ("gui")
 */
@JvmRecord
data class GUIItemBehaviour(
    val headTexture: String?,
    val citemId: String?,
    val citemName: Boolean,
    val citemLore: String?,
    val costCurrency: String?,
    val costAmount: Int,
    val showCost: Boolean,
    val cooldownId: String?,
    val cooldownActions: List<String>,
    val shiftLeftActions: List<String>,
    val shiftRightActions: List<String>,
    val dropActions: List<String>,
    val trade: Trade,
    val clickable: Boolean,
    val postUse: String?,
    val postUseTarget: String?,
) {

    /**
     * Taken from the player, then given: all at once, only if they have everything
     * taken. `show`: the price (what's taken) is shown in the item's lore;
     * `showGive`: what the player gets is shown there too.
     */
    @JvmRecord
    data class Trade(val take: List<Entry>, val give: List<Entry>, val show: Boolean, val showGive: Boolean) {
        /** A trade that doesn't show what it gives. */
        constructor(take: List<Entry>, give: List<Entry>, show: Boolean) : this(take, give, show, false)

        fun isEmpty(): Boolean = take.isEmpty() && give.isEmpty()

        companion object {
            @JvmField
            val NONE = Trade(listOf(), listOf(), false)
        }
    }

    /** One item or currency in a trade. `type` is "citem" or "currency". */
    @JvmRecord
    data class Entry(val type: String, val id: String, val amount: Int) {
        fun isCitem(): Boolean = "citem" == type
    }

    fun hasCost(): Boolean = costAmount > 0 && costCurrency != null && costCurrency.isNotBlank()

    companion object {
        /** An item with none of the features: the behaviour of configs saved before them. */
        @JvmField
        val PLAIN = GUIItemBehaviour(null, null, true, "citem", null, 0, false, null,
            listOf(), listOf(), listOf(), listOf(), Trade.NONE, true, "default", null)
    }
}
